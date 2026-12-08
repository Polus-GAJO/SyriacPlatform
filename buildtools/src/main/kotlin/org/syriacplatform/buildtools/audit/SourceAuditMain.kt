package org.syriacplatform.buildtools.audit

import java.nio.file.Path
import java.util.Locale
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    require(args.size == 2) { "Usage: SourceAuditMain <SHHIMO|OCCASION> <sourceDir>" }
    val profile = SourceExportProfile.valueOf(args[0].uppercase(Locale.ROOT))
    val directory = Path.of(args[1]).toAbsolutePath().normalize()
    val report = SourceAudit().audit(directory, profile)
    println("SOURCE EXPORT AUDIT")
    println("Profile: $profile")
    println("Directory: $directory")
    for (issue in report.issues) {
        val entity = listOfNotNull(issue.entityType, issue.entityId).joinToString(":")
        println("[${issue.severity}] ${issue.ruleId} | ${issue.location ?: "-"} | $entity | ${issue.message}")
    }
    val summary = report.summary
    println("AUDIT SUMMARY")
    println("ERROR=${summary.errors} WARNING=${summary.warnings} INCOMPLETE=${summary.incomplete} INFO=${summary.information} TOTAL=${summary.total}")
    println("AUDIT RESULT: ${if (report.hasErrors) "FAILED" else "PASSED"}")
    if (report.hasErrors) exitProcess(1)
}
