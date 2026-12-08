package org.syriacplatform.buildtools.audit

enum class AuditSeverity {
    ERROR,
    WARNING,
    INCOMPLETE,
    INFO
}

data class AuditIssue(
    val ruleId: String,
    val severity: AuditSeverity,
    val message: String,
    val location: String? = null,
    val entityType: String? = null,
    val entityId: String? = null
) {
    init {
        require(ruleId.isNotBlank())
        require(message.isNotBlank())
        require(entityId == null || !entityType.isNullOrBlank())
    }
}

data class AuditSummary(
    val errors: Int,
    val warnings: Int,
    val incomplete: Int,
    val information: Int
) {
    val total: Int
        get() = errors + warnings + incomplete + information
}

/**
 * Engineering diagnostics, not a replacement for runtime package validation.
 * Missing content does not by itself constitute an integrity error.
 */
class AuditReport(issues: List<AuditIssue>) {
    val issues: List<AuditIssue> = issues.toList()

    val summary: AuditSummary
        get() = AuditSummary(
            errors = issues.count { it.severity == AuditSeverity.ERROR },
            warnings = issues.count { it.severity == AuditSeverity.WARNING },
            incomplete = issues.count { it.severity == AuditSeverity.INCOMPLETE },
            information = issues.count { it.severity == AuditSeverity.INFO }
        )

    val hasErrors: Boolean
        get() = issues.any { it.severity == AuditSeverity.ERROR }
}
