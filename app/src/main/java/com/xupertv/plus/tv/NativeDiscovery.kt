package com.xupertv.plus.tv

import kotlin.random.Random
import org.json.JSONObject

internal data class DiscoveryFilters(
    val year: Int = 0,
    val minRating: Int = 0,
    val genre: String = "",
    val sort: String = "catalog",
) {
    fun data() = json("year" to year, "minRating" to minRating, "genre" to genre, "sort" to sort)

    fun accepts(item: TvItem): Boolean {
        if (year != 0 && item.year != year) return false
        if (minRating != 0 && item.rating < minRating) return false
        if (genre.isNotEmpty()) {
            val wanted = normalized(genre)
            val hay = normalized(item.genres)
            val matched =
                if ('|' in hay) "|$wanted|" in hay
                else hay.split(',', '/', ';').any { it.trim() == wanted } || wanted in hay
            if (!matched) return false
        }
        return true
    }

    fun order(items: List<TvItem>): List<TvItem> =
        when (sort) {
            "year" -> items.sortedByDescending { it.year }
            "rating" -> items.sortedByDescending { it.rating }
            "name" -> items.sortedBy { it.searchName }
            else -> items
        }
}

internal object RandomEpisodePolicy {
    fun sequential(current: TvItem, episodes: List<TvItem>): TvItem? =
        episodes
            .filter {
                it.seriesId == current.seriesId &&
                    (it.season > current.season ||
                        it.season == current.season && it.number > current.number)
            }
            .minWithOrNull(compareBy<TvItem> { it.season }.thenBy { it.number })

    fun pick(episodes: List<TvItem>, lastKey: String?, random: Random = Random.Default): TvItem? {
        val others = episodes.filter { it.key != lastKey }
        return (others.ifEmpty { episodes }).randomOrNull(random)
    }
}
