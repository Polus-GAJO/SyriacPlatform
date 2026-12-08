package org.syriacplatform.packagevalidation

import kotlin.test.*
import org.syriacplatform.common.types.TextId
import org.syriacplatform.content.models.TextContent
import org.syriacplatform.packagevalidation.PackageValidationTestFixture.packageWith

class PackageComparisonTest {
    @Test fun detectsIdentityChange() {
        val old = packageWith()
        val new = old.copy(manifest = old.manifest.copy(packageId = "other"))
        assertEquals(listOf("packageId"),PackageComparison.identityDifferences(old,new))
    }
    @Test fun metadataChangesDoNotChangeIdentity() {
        val old = packageWith()
        val new = old.copy(manifest = old.manifest.copy(packageName = "Renamed", contentVersion = "next",
            application = old.manifest.application.copy(name = "Renamed")))
        assertTrue(PackageComparison.identityDifferences(old,new).isEmpty())
    }
    @Test fun rejectsDifferentApplicationIdentity() {
        val old = packageWith()
        val new = old.copy(manifest = old.manifest.copy(application = old.manifest.application.copy(id = "other")))
        assertEquals(listOf("application.id"),PackageComparison.identityDifferences(old,new))
    }
    @Test fun distinguishesAddedRemovedAndChangedTexts() {
        fun text(id: Long, value: String) = TextContent(TextId(id),value,emptyList())
        val old = packageWith(texts=listOf(text(1,"a"),text(2,"b"),text(3,"c")))
        val new = packageWith(texts=listOf(text(1,"a"),text(2,"B"),text(4,"d")))
        assertTrue("COMPARE_COLLECTION name=texts added=1 removed=1 changed=1 unchanged=1" in PackageComparison.report(old,new,null,null))
        assertTrue(PackageComparison.identityDifferences(old,new).isEmpty())
    }
}
