package org.syriacplatform.buildtools.audit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class AuditReportTest {
    @Test
    fun emptyReportHasNoErrors() {
        val report = AuditReport(emptyList())
        assertFalse(report.hasErrors)
        assertEquals(AuditSummary(0, 0, 0, 0), report.summary)
        assertEquals(0, report.summary.total)
    }

    @Test
    fun incompleteContentIsNotAnIntegrityError() {
        val report = AuditReport(listOf(issue(AuditSeverity.INCOMPLETE)))
        assertFalse(report.hasErrors)
        assertEquals(1, report.summary.incomplete)
    }

    @Test
    fun countsAllSeveritiesAndPreservesIssueOrder() {
        val issues = AuditSeverity.entries.map { issue(it) }
        val report = AuditReport(issues)
        assertTrue(report.hasErrors)
        assertEquals(AuditSummary(1, 1, 1, 1), report.summary)
        assertEquals(4, report.summary.total)
        assertEquals(issues, report.issues)
    }

    @Test
    fun reportSnapshotsInputList() {
        val issues = mutableListOf(issue(AuditSeverity.WARNING))
        val report = AuditReport(issues)
        issues.clear()
        assertEquals(1, report.summary.warnings)
    }

    @Test
    fun rejectsMissingRuleOrMessage() {
        assertFailsWith<IllegalArgumentException> {
            AuditIssue("", AuditSeverity.ERROR, "Broken reference")
        }
        assertFailsWith<IllegalArgumentException> {
            AuditIssue("REFERENCE", AuditSeverity.ERROR, " ")
        }
    }

    @Test
    fun entityIdentityRequiresEntityType() {
        assertFailsWith<IllegalArgumentException> {
            AuditIssue("REFERENCE", AuditSeverity.ERROR, "Broken reference", entityId = "42")
        }
        val issue = AuditIssue(
            "REFERENCE", AuditSeverity.ERROR, "Broken reference",
            location = "Texts.csv", entityType = "Text", entityId = "42"
        )
        assertEquals("42", issue.entityId)
        assertEquals("Texts.csv", issue.location)
    }

    private fun issue(severity: AuditSeverity) =
        AuditIssue("TEST_RULE", severity, "Test diagnostic")
}
