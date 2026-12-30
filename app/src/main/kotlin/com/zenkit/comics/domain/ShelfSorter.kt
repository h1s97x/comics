package com.zenkit.comics.domain

/** 书架排序与「继续阅读」入口选择。 */
object ShelfSorter {
    fun sort(items: List<ShelfComic>, sort: ShelfSort): List<ShelfComic> = when (sort) {
        ShelfSort.RECENT_READ -> items.sortedWith(
            compareByDescending<ShelfComic> { it.lastReadAt ?: Long.MIN_VALUE }
                .thenByDescending { it.comic.importedAt }
                .thenBy { it.comic.title.lowercase() },
        )

        ShelfSort.RECENT_IMPORTED -> items.sortedWith(
            compareByDescending<ShelfComic> { it.comic.importedAt }
                .thenBy { it.comic.title.lowercase() },
        )

        ShelfSort.TITLE -> items.sortedWith(
            compareBy<ShelfComic> { it.comic.title.lowercase() }
                .thenBy { it.comic.id },
        )

        ShelfSort.AUTHOR -> items.sortedWith(
            compareBy<ShelfComic> { it.comic.author.isNullOrBlank() }
                .thenBy { it.comic.author?.lowercase() ?: "" }
                .thenBy { it.comic.title.lowercase() }
                .thenBy { it.comic.id },
        )
    }

    /** 最近读过的一本，作为书架顶部「继续阅读」入口；没有阅读记录时返回 null。 */
    fun recentlyRead(items: List<ShelfComic>): ShelfComic? = items
        .filter { it.lastReadAt != null }
        .maxWithOrNull(compareBy<ShelfComic> { it.lastReadAt }.thenBy { it.comic.id })
}
