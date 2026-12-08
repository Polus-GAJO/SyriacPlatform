package org.syriacplatform.packagevalidation

import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertTrue
import org.syriacplatform.common.types.ErrorCode
import org.syriacplatform.packageformat.loading.*
import org.syriacplatform.packageformat.models.PackageProfile
import org.syriacplatform.packagevalidation.compatibility.CoreCompatibilityDefaults

class StandalonePackageAuditTest {
    @Test
    fun auditExistingPackage() = runTest {
        val configured = System.getProperty("syriacplatform.audit.packageDir") ?: return@runTest
        val root = Path.of(configured).toRealPath()
        require(Files.isDirectory(root)) { "Not a package directory: $root" }
        val source = object : PackageSource {
            override suspend fun readBytesOrNull(path: String): ByteArray? {
                val file = root.resolve(path).normalize()
                require(file.startsWith(root)) { "Package path escapes root: $path" }
                if (Files.notExists(file)) return null
                val real = file.toRealPath()
                require(real.startsWith(root) && Files.isRegularFile(real)) { "Invalid package file: $path" }
                return Files.readAllBytes(real)
            }
        }
        println("PACKAGE AUDIT: $root")
        val issues = mutableListOf<ValidationIssue>()
        val result = ApplicationPackageLoader(source).load(CoreCompatibilityDefaults.CURRENT)
        val content = when (result) {
            is PackageLoadResult.Success -> {
                issues.addAll(result.validationReport.issues)
                result.packageData
            }
            is PackageLoadResult.ValidationFailed -> {
                issues.addAll(result.validationReport.issues)
                result.packageData
            }
            is PackageLoadResult.Failure -> {
                issues.add(ValidationIssue(ValidationSeverity.FATAL, result.error.code, result.error.message ?: "Unable to load package."))
                null
            }
        }
        var dailyNavigation: ShhimoDailyNavigation? = null
        if (content != null) {
            println("Package: ${content.manifest.packageId}; profile: ${content.manifest.profile}")
            if (content.manifest.profile == PackageProfile.SHHIMA) {
                try {
                    val navigation = ShhimoDailyNavigationLoader(source).load()
                    dailyNavigation = navigation
                    issues.addAll(ShhimoNavigationContentValidator().validate(navigation, content))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    issues.add(ValidationIssue(ValidationSeverity.FATAL, ErrorCode.INVALID_PACKAGE_DATA,
                        e.message ?: "Cannot load daily navigation.", "book-daily-navigation.json"))
                }
            }
            issues.addAll(PackagedMediaFileAudit().audit(root, content))
        }
        val report = ValidationReport(issues)
        for (issue in report.issues) {
            println("${issue.severity} ${issue.code} ${issue.location.orEmpty()}: ${issue.message}")
        }
        println("PACKAGE AUDIT SUMMARY: fatal=${report.fatalIssues.size}, recoverable=${report.recoverableIssues.size}, warnings=${report.warnings.size}, information=${report.information.size}")
        assertTrue(report.isValid, "Package audit failed.")
        if (content != null) {
            PackageCoverageAudit(content).report(dailyNavigation).forEach { println(it) }
            PackageSizeAudit.report(root, content).forEach { println(it) }
        }
    }
}
