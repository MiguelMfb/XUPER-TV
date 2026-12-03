package com.xupertv.plus.tv

import java.util.Calendar
import java.util.Locale
import org.json.JSONObject

/**
 * Hybrid Estrenos + Personalized Recommendation Engine.
 * Uses at most 2 lightweight 24h-cached TMDB trending/new-release seed lists (1 movie, 1 series)
 * combined with a fast, 100% local multi-signal scoring algorithm (category affinity, genre affinity,
 * recency, rating, and daily rotation) so external APIs are never abused.
 */
internal object HomeRecommendations {
    private val yearOrTagRegex =
        Regex("\\b(19|20)\\d{2}\\b|\\b(4k|uhd|fhd|hd|sd|latino|castellano|subtitulado|sub|dual|multi|espanol|extended|uncut|cam|ts)\\b")
    private val nonWordRegex = Regex("[^\\p{L}\\p{N} ]")
    private val multiSpaceRegex = Regex(" +")

    fun name(text: String): String {
        val base = normalized(text)
        val stripped =
            base
                .replace(yearOrTagRegex, "")
                .replace(nonWordRegex, " ")
                .trim()
                .replace(multiSpaceRegex, " ")
        return stripped.ifEmpty { base.replace(nonWordRegex, " ").trim().replace(multiSpaceRegex, " ") }
    }

    fun match(data: JSONObject, available: List<TvItem>): Map<String, List<TvItem>> {
        val lists = data.optJSONArray("lists").objects()
        if (lists.isEmpty() || available.isEmpty()) return emptyMap()
        val index = available.groupBy { name(it.name) }
        return lists
            .take(5)
            .mapNotNull { row ->
                val titles =
                    row.optJSONArray("items")
                        .objects()
                        .flatMap { index[name(it.optString("title"))].orEmpty().take(1) }
                        .distinctBy { it.key }
                        .take(14)
                if (titles.isEmpty()) null else row.optString("name") to titles
            }
            .toMap()
    }

    data class HomeFeed(
        val hero: List<TvItem>,
        val shelves: Map<String, List<TvItem>>,
    )

    /**
     * Builds Estrenos, Personalized ("Recomendado para ti"), and Top Rated shelves locally using
     * optional 24h-cached TMDB seed lists + local watch history and favorites.
     */
    fun buildFeed(
        movies: List<TvItem>,
        series: List<TvItem>,
        history: List<TvItem>,
        favorites: List<TvItem>,
        tmdbMovieSeed: JSONObject?,
        tmdbSeriesSeed: JSONObject?,
        profileId: String,
    ): HomeFeed {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val daySeed = (System.currentTimeMillis() / 86_400_000L) xor profileId.hashCode().toLong()

        val completedKeys = history.filter { it.completed }.map { it.key }.toSet()
        val activeHistoryKeys = history.map { it.key }.toSet()
        val favKeys = favorites.map { it.key }.toSet()

        // Build user taste weights (favorites weigh 3x, watch history weighs 2x).
        val categoryWeights = HashMap<String, Double>()
        val genreWeights = HashMap<String, Double>()
        fun absorb(items: List<TvItem>, weight: Double) {
            for (item in items) {
                if (item.kind != "movie" && item.kind != "series") continue
                if (item.category.isNotBlank()) {
                    val ck = "${item.kind}:${item.category}"
                    categoryWeights[ck] = (categoryWeights[ck] ?: 0.0) + weight
                }
                if (item.genres.isNotBlank()) {
                    for (rawG in item.genres.split('|', ',', '·')) {
                        val g = rawG.trim().lowercase(Locale.ROOT)
                        if (g.length >= 3) genreWeights[g] = (genreWeights[g] ?: 0.0) + weight
                    }
                }
            }
        }
        absorb(favorites, 3.0)
        absorb(history, 2.0)

        fun tmdbIndex(seed: JSONObject?): Map<String, Pair<Int, Double>> {
            if (seed == null) return emptyMap()
            val out = HashMap<String, Pair<Int, Double>>()
            val lists = seed.optJSONArray("lists").objects()
            var rank = 0
            for (row in lists) {
                for (entry in row.optJSONArray("items").objects()) {
                    val key = name(entry.optString("title"))
                    if (key.isNotEmpty() && !out.containsKey(key)) {
                        val yr = entry.optString("year").take(4).toIntOrNull() ?: 0
                        val rt = entry.optDouble("rating", 0.0)
                        val boost = (36 - rank.coerceAtMost(35)) * 0.35 + if (rt >= 7.0) 3.0 else 0.0
                        out[key] = yr to boost
                        rank++
                    }
                }
            }
            return out
        }

        val movieTrends = tmdbIndex(tmdbMovieSeed)
        val seriesTrends = tmdbIndex(tmdbSeriesSeed)

        fun deterministicNoise(key: String): Double {
            var h = daySeed xor key.hashCode().toLong()
            h = (h xor (h ushr 33)) * -0xae502812aa7333L
            h = (h xor (h ushr 33)) * -0x3b314601e57a13adL
            return ((h xor (h ushr 33)) and 0xFFFFL) / 65535.0
        }

        fun scoreItem(item: TvItem, trends: Map<String, Pair<Int, Double>>, personalized: Boolean): Double {
            var score = deterministicNoise(item.key) * 2.2
            val normTitle = name(item.name)
            val trend = trends[normTitle]
            if (trend != null) score += 12.0 + trend.second
            val yr = item.year.takeIf { it > 1900 } ?: trend?.first ?: 0
            if (yr >= currentYear) score += 9.0
            else if (yr == currentYear - 1) score += 6.5
            else if (yr >= currentYear - 3) score += 3.0
            if (item.rating >= 8.0) score += 6.0
            else if (item.rating >= 7.0) score += 4.0
            else if (item.rating >= 6.0) score += 1.5
            if (item.poster.isNotBlank()) score += 1.5
            if (personalized) {
                val ck = "${item.kind}:${item.category}"
                score += (categoryWeights[ck] ?: 0.0).coerceAtMost(12.0) * 1.6
                if (item.genres.isNotBlank()) {
                    var gBoost = 0.0
                    for (rawG in item.genres.split('|', ',', '·')) {
                        val g = rawG.trim().lowercase(Locale.ROOT)
                        gBoost += genreWeights[g] ?: 0.0
                    }
                    score += gBoost.coerceAtMost(10.0) * 1.4
                }
                if (item.key in completedKeys) score -= 18.0
                else if (item.key in activeHistoryKeys) score -= 4.0
                if (item.key in favKeys) score -= 2.0
            }
            return score
        }

        fun pickDiverse(candidates: List<TvItem>, trends: Map<String, Pair<Int, Double>>, personalized: Boolean, limit: Int, maxPerCategory: Int): List<TvItem> {
            if (candidates.isEmpty()) return emptyList()
            val scored =
                candidates
                    .map { it to scoreItem(it, trends, personalized) }
                    .sortedByDescending { it.second }
            val result = ArrayList<TvItem>(limit)
            val catCount = HashMap<String, Int>()
            val seen = HashSet<String>()
            for ((item, _) in scored) {
                if (result.size >= limit) break
                val ck = "${item.kind}:${item.category}"
                if ((catCount[ck] ?: 0) >= maxPerCategory) continue
                if (seen.add(item.key)) {
                    result.add(item)
                    catCount[ck] = (catCount[ck] ?: 0) + 1
                }
            }
            if (result.size < limit) {
                for ((item, _) in scored) {
                    if (result.size >= limit) break
                    if (seen.add(item.key)) result.add(item)
                }
            }
            return result
        }

        val shelves = LinkedHashMap<String, List<TvItem>>()

        // 1. Estrenos y tendencias (TMDB cached seed + recent catalog releases)
        val movieEstrenos =
            pickDiverse(
                movies.filter { it.year >= currentYear - 2 || movieTrends.containsKey(name(it.name)) }.ifEmpty { movies },
                movieTrends,
                personalized = false,
                limit = 16,
                maxPerCategory = 4,
            )
        if (movieEstrenos.isNotEmpty()) {
            shelves["Estrenos y tendencias · Películas"] = movieEstrenos
        }

        val seriesEstrenos =
            pickDiverse(
                series.filter { it.year >= currentYear - 2 || seriesTrends.containsKey(name(it.name)) }.ifEmpty { series },
                seriesTrends,
                personalized = false,
                limit = 16,
                maxPerCategory = 4,
            )
        if (seriesEstrenos.isNotEmpty()) {
            shelves["Estrenos y tendencias · Series"] = seriesEstrenos
        }

        // 2. Personalized "Recomendado para ti" (mixes movies & series tuned to history + favorites)
        val combined = movies + series
        val combinedTrends = movieTrends + seriesTrends
        val hasTaste = categoryWeights.isNotEmpty() || genreWeights.isNotEmpty()
        val recommended =
            pickDiverse(
                combined,
                combinedTrends,
                personalized = true,
                limit = 18,
                maxPerCategory = 3,
            )
        if (recommended.isNotEmpty()) {
            shelves[if (hasTaste) "Recomendado para ti" else "Selección destacada para hoy"] = recommended
        }

        // 3. Top Rated across catalog
        val topRated =
            combined
                .filter { it.rating >= 7.0 }
                .sortedByDescending { it.rating * 10.0 + (it.year.coerceAtLeast(1990) - 1990) * 0.1 + deterministicNoise(it.key) }
                .distinctBy { it.key }
                .take(16)
        if (topRated.isNotEmpty()) {
            shelves["Mejor valoradas"] = topRated
        }

        // Hero: best 8 visual picks alternating recent movies & series
        val heroPool = (movieEstrenos.take(5) + seriesEstrenos.take(4) + recommended.take(4)).distinctBy { it.key }
        val hero = ArrayList<TvItem>(8)
        val mIt = movieEstrenos.iterator()
        val sIt = seriesEstrenos.iterator()
        val seenHero = HashSet<String>()
        while (hero.size < 8 && (mIt.hasNext() || sIt.hasNext())) {
            if (mIt.hasNext()) {
                val m = mIt.next()
                if (seenHero.add(m.key)) hero.add(m)
            }
            if (hero.size < 8 && sIt.hasNext()) {
                val s = sIt.next()
                if (seenHero.add(s.key)) hero.add(s)
            }
        }
        for (fallback in heroPool) {
            if (hero.size >= 8) break
            if (seenHero.add(fallback.key)) hero.add(fallback)
        }

        return HomeFeed(hero = hero, shelves = shelves)
    }
}
