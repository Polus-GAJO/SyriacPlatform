package org.syriacplatform.context

import org.syriacplatform.audio.PerformanceTextOccurrencePlaybackController
import org.syriacplatform.audio.contracts.AudioService
import org.syriacplatform.content.contracts.ContentService
import org.syriacplatform.search.service.PlatformSearchService
import org.syriacplatform.kernel.PlatformKernel
import org.syriacplatform.navigation.contracts.NavigationService
import org.syriacplatform.user.contracts.PreferencesService

/**
 * الواجهة الرسمية التي تتعامل معها التطبيقات المستهلكة للمنصة.
 *
 * تخفي تفاصيل النواة وسجل الخدمات، وتعرض خدمات المنصة
 * من خلال خصائص واضحة وعالية المستوى.
 */
class PlatformContext internal constructor(
    internal val kernel: PlatformKernel,
    val content: ContentService,
    val navigation: NavigationService,
    val preferences: PreferencesService,
    val audio: AudioService? = null,
    val performanceTextPlayback: PerformanceTextOccurrencePlaybackController? = null,
    val search: PlatformSearchService? = null
) {
    fun shutdown() {
        kernel.shutdown()
    }
}