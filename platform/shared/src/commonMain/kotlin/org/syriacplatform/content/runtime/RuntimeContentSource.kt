package org.syriacplatform.content.runtime

import org.syriacplatform.common.result.Result

/** Supplies the validated, shared runtime snapshot without copying its content. */
interface RuntimeContentSource {
    suspend fun loadRuntimeContent(): Result<RuntimeContent>
}
