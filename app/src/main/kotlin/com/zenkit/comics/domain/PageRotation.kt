package com.zenkit.comics.domain

/** 阅读页手动旋转角度（对所有页面生效）。 */
enum class PageRotation(val label: String, val degrees: Int) {
    NONE("不旋转", 0),
    CLOCKWISE_90("顺时针 90°", 90),
    ROTATE_180("旋转 180°", 180),
    COUNTERCLOCKWISE_90("逆时针 90°", 270),
    ;

    /** 旋转后宽高是否互换（90° / 270°）。 */
    val swapsAxes: Boolean get() = degrees % 180 != 0

    /** 顺时针切换到下一个角度。 */
    fun next(): PageRotation = entries[(ordinal + 1) % entries.size]
}
