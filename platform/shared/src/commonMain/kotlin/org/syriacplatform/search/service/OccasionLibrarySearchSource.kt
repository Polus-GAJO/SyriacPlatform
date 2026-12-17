package org.syriacplatform.search.service

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import org.syriacplatform.common.result.Result
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.common.types.PlatformError
import org.syriacplatform.content.library.LocalOccasionLibrary
import org.syriacplatform.content.library.OccasionPackageSession
import org.syriacplatform.content.library.OccasionLibrarySnapshot
import org.syriacplatform.search.models.SearchLiturgicalContext
import org.syriacplatform.search.models.SearchQuery
import org.syriacplatform.search.navigation.SearchNavigationResolver
import org.syriacplatform.search.navigation.SearchOccasionPath
import org.syriacplatform.search.presentation.OccasionSearchScope
import org.syriacplatform.search.presentation.SearchPresentationPage
import org.syriacplatform.search.presentation.SearchPresentationSource
import org.syriacplatform.search.presentation.SearchResultPresentation
import org.syriacplatform.search.presentation.SearchReadingArrival
import org.syriacplatform.navigation.liturgicalReadingDestination
import org.syriacplatform.navigation.AppSessionState

/** Exact route within an admitted package revision, never a global bare item ID. */
data class OccasionSearchRoute(
    val scope: OccasionSearchScope,
    val context: SearchLiturgicalContext,
    val path: SearchOccasionPath
)

/** Shared, validated entry into a reader, with the search highlight/anchor preserved. */
data class OccasionSearchReadingTarget(
    val route: OccasionSearchRoute,
    val session: AppSessionState,
    val arrival: SearchReadingArrival
)

/**
 * Search only a captured ordered list of admitted sessions. No merged index,
 * cross-package canonical deduplication, or implicit package substitution.
 * One lazy repository search service per snapshot; close on owner disposal.
 */
class OccasionLibrarySearchSource private constructor(
    private val library: LocalOccasionLibrary,
    private val snapshot: OccasionLibrarySnapshot,
    dispatcher: CoroutineDispatcher
) : SearchPresentationSource {
    private data class PackageSearch(
        val session: OccasionPackageSession,
        val scope: OccasionSearchScope,
        val service: RepositorySearchService
    )

    private val closed = MutableStateFlow(false)
    private val packages = snapshot.sessions.map { session ->
        val entry = session.entry
        PackageSearch(
            session,
            OccasionSearchScope(entry.packageId, entry.contentVersion,
                entry.occasion.id, entry.occasion.name, snapshot.revision),
            RepositorySearchService(session.repository, dispatcher).also { it.initialize() }
        )
    }

    companion object {
        suspend fun create(
            library: LocalOccasionLibrary,
            dispatcher: CoroutineDispatcher = Dispatchers.Default
        ): OccasionLibrarySearchSource =
            OccasionLibrarySearchSource(library, library.snapshot(), dispatcher)
    }

    private suspend fun isCurrent(): Boolean =
        !closed.value && library.snapshot() == snapshot && !closed.value

    /**
     * Concatenate complete per-package presentation result streams in admission
     * order (not a liturgical calendar order), then apply one global offset.
     * Read at most 200 results per local request and retain only limit + 1 in
     * this aggregator. Re-scan preceding pages for arbitrary offsets rather
     * than falsely treating independently paginated results as a global page.
     */
    override suspend fun search(query: SearchQuery): Result<SearchPresentationPage> {
        currentCoroutineContext().ensureActive()
        if (!isCurrent()) return stale()
        if (query.text.isBlank() || query.fields.isEmpty()) {
            return Result.Success(SearchPresentationPage(emptyList(), null))
        }

        var skip = query.offset
        val results = ArrayList<SearchResultPresentation>(query.limit + 1)
        allPackages@ for (pkg in packages) {
            var offset = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                if (!isCurrent()) return stale()
                val requested = (skip.toLong() + query.limit + 1L - results.size)
                    .coerceIn(1L, 200L).toInt()
                val page = when (val found = pkg.service.searchPresentation(
                    query.copy(offset = offset, limit = requested)
                )) {
                    is Result.Success -> found.data
                    is Result.Failure -> return Result.Failure(PlatformError(
                        found.error.code,
                        "Search failed in ${pkg.scope.packageId}: ${found.error.message.orEmpty()}",
                        found.error.cause
                    ))
                }

                for (result in page.results) {
                    currentCoroutineContext().ensureActive()
                    if (skip > 0) skip--
                    else {
                        results.add(result.withScope(pkg.scope))
                        if (results.size > query.limit) break@allPackages
                    }
                }

                val next = page.nextOffset ?: break
                if (next <= offset || next.toLong() != offset.toLong() + page.results.size) {
                    return failure(ErrorCode.INVALID_STATE, "Package search pagination did not advance.")
                }
                offset = next
            }
        }

        if (!isCurrent()) return stale()
        currentCoroutineContext().ensureActive()
        val more = results.size > query.limit
        val next = query.offset.toLong() + query.limit
        if (more && next > Int.MAX_VALUE) return failure(
            ErrorCode.INVALID_ARGUMENT, "Library search offset exceeds supported range."
        )
        return Result.Success(SearchPresentationPage(
            results.take(query.limit), if (more) next.toInt() else null
        ))
    }

    /**
     * Revalidate the result inside its original session. A canonical result
     * requires selection of a particular scoped canonical use first.
     */
    suspend fun resolve(
        result: SearchResultPresentation,
        selectedPath: SearchOccasionPath? = null
    ): Result<OccasionSearchRoute> {
        currentCoroutineContext().ensureActive()
        if (!isCurrent()) return stale()
        val scope = result.occasionScope ?: return failure(
            ErrorCode.INVALID_ARGUMENT, "Library search result has no package scope."
        )
        val pkg = packages.singleOrNull { it.scope == scope } ?: return failure(
            ErrorCode.INVALID_STATE, "Library search result is not from this package revision."
        )
        val store = when (val loaded = pkg.session.repository.loadRuntimeStore()) {
            is Result.Success -> loaded.data
            is Result.Failure -> return loaded
        }
        val target = SearchNavigationResolver(store.index).resolve(result.hit)
            ?: return failure(ErrorCode.INVALID_ARGUMENT, "Select an exact liturgical use.")
        val paths = target.occasionPaths.filter { it.occasionId == scope.occasionId }
        val path = if (selectedPath == null) paths.singleOrNull() else paths.singleOrNull { it == selectedPath }
        if (path == null) return failure(
            ErrorCode.INVALID_ARGUMENT, "Select a unique path within the owning occasion."
        )
        if (target != result.navigationTarget) return failure(
            ErrorCode.INVALID_PACKAGE_DATA, "Search navigation no longer matches the result."
        )
        if (!isCurrent()) return stale()
        currentCoroutineContext().ensureActive()
        return Result.Success(OccasionSearchRoute(scope, target.context, path))
    }

    /** Prepare reading navigation without creating an audio backend or changing the active reader. */
    suspend fun prepareReading(
        result: SearchResultPresentation,
        query: SearchQuery,
        selectedPath: SearchOccasionPath? = null
    ): Result<OccasionSearchReadingTarget> {
        val route = when (val resolved = resolve(result, selectedPath)) {
            is Result.Success -> resolved.data
            is Result.Failure -> return resolved
        }
        val pkg = packages.single { it.scope == route.scope }
        val item = when (val loaded = pkg.session.repository.loadLiturgicalItem(route.context.itemId)) {
            is Result.Success -> loaded.data
            is Result.Failure -> return loaded
        }
        val arrival = SearchReadingArrival(
            route.context, query, result.hit.match.field,
            result.matchedTexts.firstOrNull { it.language != "syr" }?.language
        )
        if (!isCurrent()) return stale()
        currentCoroutineContext().ensureActive()
        return Result.Success(OccasionSearchReadingTarget(
            route,
            AppSessionState(
                destination = liturgicalReadingDestination(item.target),
                occasionId = route.scope.occasionId,
                prayerSequenceId = route.context.sequenceId,
                liturgicalItemId = route.context.itemId,
                itemPosition = route.context.itemPosition
            ).normalized(),
            arrival
        ))
    }

    /** Cancel current repository searches and release prepared search caches. */
    fun close() {
        if (closed.compareAndSet(false, true)) {
            packages.forEach { it.service.shutdown() }
        }
    }

    private fun SearchResultPresentation.withScope(scope: OccasionSearchScope): SearchResultPresentation =
        copy(occasionScope = scope, canonicalUses = canonicalUses.map { it.withScope(scope) })

    private fun stale(): Result.Failure = failure(
        ErrorCode.INVALID_STATE, "Library membership changed or search snapshot closed. Start a fresh search."
    )

    private fun failure(code: ErrorCode, message: String): Result.Failure =
        Result.Failure(PlatformError(code, message))
}
