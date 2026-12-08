package org.syriacplatform.buildtools.audit

import java.nio.file.Path

/** Runs all source audit layers in deterministic order without modifying exports. */
class SourceAudit {
    fun audit(directory: Path, profile: SourceExportProfile): AuditReport =
        AuditReport(
            SourceExportAudit().audit(directory, profile).issues +
                SourceIdentityAudit().audit(directory, profile).issues +
                SourceReferenceAudit().audit(directory, profile).issues +
                SourceSemanticAudit().audit(directory, profile).issues
        )
}
