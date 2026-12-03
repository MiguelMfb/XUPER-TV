package com.xupertv.plus.tv

import org.json.JSONObject

/** Parse on a worker; malformed/repeated provider ids must not become Compose list keys. */
internal object NativeEpisodeCatalog {
    private val digitsRegex = Regex("\\d+")

    fun parse(item: TvItem, data: JSONObject): List<TvItem> {
        val seasons = data.optJSONObject("episodes") ?: return emptyList()
        val seen = hashSetOf<String>()
        val result = mutableListOf<TvItem>()
        seasons.keys().forEach { season ->
            val seasonNum = season.toIntOrNull() ?: digitsRegex.find(season)?.value?.toIntOrNull() ?: 1
            seasons.optJSONArray(season).objects().forEach { episode ->
                val id = episode.optString("id")
                if (id.isNotBlank() && id != "null" && id != "0" && seen.add(id)) {
                    result +=
                        TvItem(
                            "series",
                            id,
                            episode.optString("title").ifBlank { item.name },
                            episode.optJSONObject("info")?.optString("movie_image")?.takeIf {
                                it.isNotBlank()
                            } ?: item.poster,
                            item.category,
                            episode.optString("container_extension").ifBlank { "mp4" },
                            item.seriesId.ifBlank { item.id },
                            true,
                            seasonNum,
                            episode.optInt("episode_num"),
                        )
                }
            }
        }
        return result.sortedWith(compareBy<TvItem> { it.season }.thenBy { it.number })
    }
}
