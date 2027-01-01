package com.zenkit.comics.domain

/** 书架分组筛选：全部、按来源（本地 / 在线）、按阅读状态（在读 / 未读）。 */
enum class ShelfFilter(val label: String) {
    ALL("全部"),
    LOCAL("本地"),
    ONLINE("在线"),
    STARTED("在读"),
    UNREAD("未读"),
}
