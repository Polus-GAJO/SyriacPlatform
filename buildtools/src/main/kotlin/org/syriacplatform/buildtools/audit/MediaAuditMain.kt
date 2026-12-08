package org.syriacplatform.buildtools.audit

import java.nio.file.Path
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    require(args.size == 2) { "Usage: MediaAuditMain <mediaSourceDir> <mediaLibraryRoot>" }
    val directory = Path.of(args[0]).toAbsolutePath().normalize()
    val library = Path.of(args[1]).toAbsolutePath().normalize()
    val report = MediaAudit().audit(directory, library)
    println("MEDIA EXPORT AUDIT")
    println("Directory: $directory")
    println("Library: $library")
    for (issue in report.issues) {
        val entity = listOfNotNull(issue.entityType, issue.entityId).joinToString(":")
        println("[${issue.severity}] ${issue.ruleId} | ${issue.location ?: "-"} | $entity | ${issue.message}")
    }
    println("AUDIT RULE COUNTS")
    for ((rule, issues) in report.issues.groupBy { it.ruleId }.toSortedMap()) {
        println("$rule: ${issues.size}")
    }
    val summary = report.summary
    println("AUDIT SUMMARY")
    println("ERROR=${summary.errors} WARNING=${summary.warnings} INCOMPLETE=${summary.incomplete} INFO=${summary.information} TOTAL=${summary.total}")
    println("AUDIT RESULT: ${if (report.hasErrors) "FAILED" else "PASSED"}")
    if (report.hasErrors) exitProcess(1)
}
