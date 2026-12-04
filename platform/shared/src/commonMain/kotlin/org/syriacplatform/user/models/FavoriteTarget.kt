package org.syriacplatform.user.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Durable authored context, independent of package version, sequence order,
 * melody and selected weekly qinto. Current apps use separate local stores.
 */
@Serializable
sealed interface FavoriteTarget {
    val liturgicalItemId: Long

    @Serializable
    @SerialName("occasionPrayer")
    data class OccasionPrayer(
        val occasionId: Long,
        val prayerId: Long,
        override val liturgicalItemId: Long
    ) : FavoriteTarget {
        init {
            require(occasionId > 0 && prayerId > 0 && liturgicalItemId > 0)
        }
    }

    @Serializable
    @SerialName("bookPrayer")
    data class BookPrayer(
        val bookId: Long,
        val dayId: Long,
        val prayerId: Long,
        override val liturgicalItemId: Long
    ) : FavoriteTarget {
        init {
            require(bookId > 0 && dayId > 0 && prayerId > 0 && liturgicalItemId > 0)
        }
    }
}
