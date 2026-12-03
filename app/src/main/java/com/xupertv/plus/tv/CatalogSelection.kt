package com.xupertv.plus.tv

/**
 * Results belong to the exact catalog/filter inputs; stale async work cannot announce emptiness.
 */
internal data class CatalogSelection(
    val source: List<TvItem>,
    val preferences: String,
    val query: String,
    val category: String,
    val items: List<TvItem>,
) {
    fun matches(source: List<TvItem>, preferences: String, query: String, category: String) =
        this.source === source &&
            this.preferences == preferences &&
            this.query == query &&
            this.category == category
}

internal data class CatalogPage(val items: List<TvItem>, val nextOffset: Int, val more: Boolean)
