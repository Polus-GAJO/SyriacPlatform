package org.syriacplatform.content.runtime

import org.syriacplatform.common.result.Result

/** Supplies the validated, shared runtime snapshot without copying its content. */
interface RuntimeContentSource {
    suspend fun loadRuntimeContent(): Result<RuntimeContent>

    suspend fun loadRuntimeStore(): Result<RuntimeContentStore> = when (val loaded = loadRuntimeContent()) {
        is Result.Success -> Result.Success(RuntimeContentStore(loaded.data, RuntimeContentIndex.from(loaded.data)))
        is Result.Failure -> loaded
    }
}
