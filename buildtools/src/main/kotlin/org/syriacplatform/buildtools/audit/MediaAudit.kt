package org.syriacplatform.buildtools.audit

import java.nio.file.Path

class MediaAudit {
    fun audit(directory: Path, libraryRoot: Path): AuditReport =
        AuditReport(
            MediaIdentityAudit().audit(directory).issues +
                MediaTimingAudit().audit(directory).issues +
                PhysicalMediaAudit().audit(directory, libraryRoot).issues
        )
}
