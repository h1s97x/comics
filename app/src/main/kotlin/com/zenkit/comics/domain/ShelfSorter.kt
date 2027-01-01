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

    /** 按关键字筛选书名或作者（大小写不敏感，首尾空白忽略）；空关键字返回原列表。 */
    fun search(items: List<ShelfComic>, query: String): List<ShelfComic> {
        val keyword = query.trim()
        if (keyword.isEmpty()) return items
        return items.filter { item ->
            item.comic.title.contains(keyword, ignoreCase = true) ||
                item.comic.author?.contains(keyword, ignoreCase = true) == true
        }
    }

    /** 按分组筛选书架：来源（本地 / 在线）或阅读状态（在读 / 未读）。 */
    fun filter(items: List<ShelfComic>, filter: ShelfFilter): List<ShelfComic> = when (filter) {
        ShelfFilter.ALL -> items
        ShelfFilter.LOCAL -> items.filter { !it.comic.isOnline }
        ShelfFilter.ONLINE -> items.filter { it.comic.isOnline }
        ShelfFilter.STARTED -> items.filter { it.isStarted }
        ShelfFilter.UNREAD -> items.filter { !it.isStarted }
    }

    /** 最近读过的一本，作为书架顶部「继续阅读」入口；没有阅读记录时返回 null。 */
    fun recentlyRead(items: List<ShelfComic>): ShelfComic? = items
        .filter { it.lastReadAt != null }
        .maxWithOrNull(compareBy<ShelfComic> { it.lastReadAt }.thenBy { it.comic.id })
}
