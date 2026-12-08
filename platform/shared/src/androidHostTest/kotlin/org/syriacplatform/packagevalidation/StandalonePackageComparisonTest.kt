package org.syriacplatform.packagevalidation

import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.test.runTest
import kotlin.test.*
import org.syriacplatform.packageformat.loading.*
import org.syriacplatform.packageformat.models.PackageProfile
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibilityDefaults

class StandalonePackageComparisonTest {
    @Test fun compareExistingPackages() = runTest {
        val oldPath = System.getProperty("syriacplatform.compare.old") ?: return@runTest
        val newPath = requireNotNull(System.getProperty("syriacplatform.compare.new"))
        suspend fun load(path: String): Pair<org.syriacplatform.packageformat.parsed.ParsedApplicationPackage, ShhimoDailyNavigation?> {
            val root = Path.of(path).toRealPath()
            require(Files.isDirectory(root))
            val source = object : PackageSource {
                override suspend fun readBytesOrNull(path: String): ByteArray? {
                    val file = root.resolve(path).normalize()
                    require(file.startsWith(root))
                    if (Files.notExists(file)) return null
                    val real = file.toRealPath()
                    require(real.startsWith(root) && Files.isRegularFile(real))
                    return Files.readAllBytes(real)
                }
            }
            val result = ApplicationPackageLoader(source).load(CoreCompatibilityDefaults.CURRENT)
            assertTrue(result is PackageLoadResult.Success, "Invalid or incompatible package: $root; $result")
            val content = result.packageData
            val nav = if (content.manifest.profile == PackageProfile.SHHIMA) ShhimoDailyNavigationLoader(source).load() else null
            val issues = PackagedMediaFileAudit().audit(root,content) +
                (nav?.let { ShhimoNavigationContentValidator().validate(it,content) }.orEmpty())
            assertTrue(ValidationReport(issues).isValid, "Invalid physical package or navigation: $root; $issues")
            return content to nav
        }
        val (old,oldNav) = load(oldPath)
        val (new,newNav) = load(newPath)
        PackageComparison.report(old,new,oldNav,newNav).forEach { println(it) }
        assertTrue(PackageComparison.identityDifferences(old,new).isEmpty(), "Package identity mismatch")
        assertEquals(oldNav?.bookId,newNav?.bookId,"Book identity mismatch")
        if (oldNav != null && newNav != null) FavoriteUpdateAudit.verify(old,new,oldNav,newNav)
    }
}
