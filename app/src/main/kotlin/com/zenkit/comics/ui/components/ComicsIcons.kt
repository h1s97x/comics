package com.zenkit.comics.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 套件不依赖 material-icons-extended，按统一线性风格自绘所需图标。 */
enum class ComicsIconKind(val vector: ImageVector) {
    Back(
        buildIcon("Back") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19f, 11f)
                lineTo(7.83f, 11f)
                lineTo(13.42f, 5.41f)
                lineTo(12f, 4f)
                lineTo(4f, 12f)
                lineTo(12f, 20f)
                lineTo(13.41f, 18.59f)
                lineTo(7.83f, 13f)
                lineTo(19f, 13f)
                close()
            }
        },
    ),
    Close(
        buildIcon("Close") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19f, 6.41f)
                lineTo(17.59f, 5f)
                lineTo(12f, 10.59f)
                lineTo(6.41f, 5f)
                lineTo(5f, 6.41f)
                lineTo(10.59f, 12f)
                lineTo(5f, 17.59f)
                lineTo(6.41f, 19f)
                lineTo(12f, 13.41f)
                lineTo(17.59f, 19f)
                lineTo(19f, 17.59f)
                lineTo(13.41f, 12f)
                close()
            }
        },
    ),
    Trash(
        buildIcon("Trash") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6f, 19f)
                curveTo(6f, 20.1f, 6.9f, 21f, 8f, 21f)
                lineTo(16f, 21f)
                curveTo(17.1f, 21f, 18f, 20.1f, 18f, 19f)
                lineTo(18f, 7f)
                lineTo(6f, 7f)
                close()
                moveTo(19f, 4f)
                lineTo(15.5f, 4f)
                lineTo(14.5f, 3f)
                lineTo(9.5f, 3f)
                lineTo(8.5f, 4f)
                lineTo(5f, 4f)
                lineTo(5f, 6f)
                lineTo(19f, 6f)
                close()
            }
        },
    ),
    Folder(
        buildIcon("Folder") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(10f, 4f)
                lineTo(4f, 4f)
                curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f)
                lineTo(2f, 18f)
                curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f)
                lineTo(20f, 20f)
                curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f)
                lineTo(22f, 8f)
                curveTo(22f, 6.9f, 21.1f, 6f, 20f, 6f)
                lineTo(12f, 6f)
                close()
            }
        },
    ),
    Archive(
        buildIcon("Archive") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(20.54f, 8.46f)
                lineTo(15.54f, 3.46f)
                curveTo(15.16f, 3.17f, 14.7f, 3f, 14.21f, 3f)
                lineTo(5f, 3f)
                curveTo(3.9f, 3f, 3f, 3.9f, 3f, 5f)
                lineTo(3f, 19f)
                curveTo(3f, 20.1f, 3.9f, 21f, 5f, 21f)
                lineTo(19f, 21f)
                curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f)
                lineTo(21f, 9.79f)
                curveTo(21f, 9.3f, 20.82f, 8.84f, 20.54f, 8.46f)
                close()
                moveTo(13f, 4.5f)
                lineTo(18.5f, 10f)
                lineTo(14f, 10f)
                lineTo(14f, 8.5f)
                lineTo(12.5f, 8.5f)
                lineTo(12.5f, 7f)
                lineTo(13f, 7f)
                close()
                moveTo(10f, 13f)
                lineTo(14f, 13f)
                lineTo(14f, 15f)
                lineTo(10f, 15f)
                close()
            }
        },
    ),
    Sort(
        buildIcon("Sort") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(3f, 18f)
                lineTo(9f, 18f)
                lineTo(9f, 16f)
                lineTo(3f, 16f)
                close()
                moveTo(3f, 6f)
                lineTo(3f, 8f)
                lineTo(21f, 8f)
                lineTo(21f, 6f)
                close()
                moveTo(3f, 13f)
                lineTo(15f, 13f)
                lineTo(15f, 11f)
                lineTo(3f, 11f)
                close()
            }
        },
    ),
    Settings(
        buildIcon("Settings") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19.14f, 12.94f)
                curveTo(19.18f, 12.64f, 19.2f, 12.33f, 19.2f, 12f)
                curveTo(19.2f, 11.68f, 19.18f, 11.36f, 19.14f, 11.06f)
                lineTo(21.16f, 9.48f)
                curveTo(21.34f, 9.34f, 21.39f, 9.08f, 21.28f, 8.87f)
                lineTo(19.36f, 5.55f)
                curveTo(19.24f, 5.33f, 18.99f, 5.26f, 18.77f, 5.33f)
                lineTo(16.38f, 6.29f)
                curveTo(15.88f, 5.9f, 15.35f, 5.59f, 14.76f, 5.35f)
                lineTo(14.4f, 2.81f)
                curveTo(14.36f, 2.57f, 14.16f, 2.4f, 13.92f, 2.4f)
                lineTo(10.08f, 2.4f)
                curveTo(9.84f, 2.4f, 9.65f, 2.57f, 9.61f, 2.81f)
                lineTo(9.25f, 5.35f)
                curveTo(8.66f, 5.59f, 8.12f, 5.91f, 7.63f, 6.29f)
                lineTo(5.24f, 5.33f)
                curveTo(5.02f, 5.25f, 4.77f, 5.33f, 4.65f, 5.55f)
                lineTo(2.74f, 8.87f)
                curveTo(2.62f, 9.08f, 2.68f, 9.34f, 2.86f, 9.48f)
                lineTo(4.88f, 11.06f)
                curveTo(4.84f, 11.36f, 4.8f, 11.68f, 4.8f, 12f)
                curveTo(4.8f, 12.33f, 4.82f, 12.64f, 4.88f, 12.94f)
                lineTo(2.86f, 14.52f)
                curveTo(2.68f, 14.66f, 2.63f, 14.92f, 2.74f, 15.13f)
                lineTo(4.65f, 18.45f)
                curveTo(4.77f, 18.67f, 5.02f, 18.74f, 5.24f, 18.67f)
                lineTo(7.63f, 17.71f)
                curveTo(8.13f, 18.1f, 8.66f, 18.41f, 9.25f, 18.65f)
                lineTo(9.61f, 21.19f)
                curveTo(9.65f, 21.43f, 9.84f, 21.6f, 10.08f, 21.6f)
                lineTo(13.92f, 21.6f)
                curveTo(14.16f, 21.6f, 14.36f, 21.43f, 14.4f, 21.19f)
                lineTo(14.76f, 18.65f)
                curveTo(15.35f, 18.41f, 15.88f, 18.1f, 16.38f, 17.71f)
                lineTo(18.77f, 18.67f)
                curveTo(18.99f, 18.75f, 19.24f, 18.67f, 19.36f, 18.45f)
                lineTo(21.28f, 15.13f)
                curveTo(21.39f, 14.92f, 21.34f, 14.66f, 21.16f, 14.52f)
                close()
                moveTo(12f, 15.6f)
                curveTo(10.02f, 15.6f, 8.4f, 13.98f, 8.4f, 12f)
                curveTo(8.4f, 10.02f, 10.02f, 8.4f, 12f, 8.4f)
                curveTo(13.98f, 8.4f, 15.6f, 10.02f, 15.6f, 12f)
                curveTo(15.6f, 13.98f, 13.98f, 15.6f, 12f, 15.6f)
                close()
            }
        },
    ),
    Bookmark(
        buildIcon("Bookmark") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6f, 4f)
                lineTo(18f, 4f)
                lineTo(18f, 20f)
                lineTo(12f, 16.6f)
                lineTo(6f, 20f)
                close()
            }
        },
    ),
    BookmarkFilled(
        buildIcon("BookmarkFilled") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(17f, 3f)
                lineTo(7f, 3f)
                curveTo(5.9f, 3f, 5f, 3.9f, 5f, 5f)
                lineTo(5f, 21f)
                lineTo(12f, 18f)
                lineTo(19f, 21f)
                lineTo(19f, 5f)
                curveTo(19f, 3.9f, 18.1f, 3f, 17f, 3f)
                close()
            }
        },
    ),
    More(
        buildIcon("More") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 8f)
                curveTo(13.1f, 8f, 14f, 7.1f, 14f, 6f)
                curveTo(14f, 4.9f, 13.1f, 4f, 12f, 4f)
                curveTo(10.9f, 4f, 10f, 4.9f, 10f, 6f)
                curveTo(10f, 7.1f, 10.9f, 8f, 12f, 8f)
                close()
                moveTo(12f, 10f)
                curveTo(10.9f, 10f, 10f, 10.9f, 10f, 12f)
                curveTo(10f, 13.1f, 10.9f, 14f, 12f, 14f)
                curveTo(13.1f, 14f, 14f, 13.1f, 14f, 12f)
                curveTo(14f, 10.9f, 13.1f, 10f, 12f, 10f)
                close()
                moveTo(12f, 16f)
                curveTo(10.9f, 16f, 10f, 16.9f, 10f, 18f)
                curveTo(10f, 19.1f, 10.9f, 20f, 12f, 20f)
                curveTo(13.1f, 20f, 14f, 19.1f, 14f, 18f)
                curveTo(14f, 16.9f, 13.1f, 16f, 12f, 16f)
                close()
            }
        },
    ),
    Search(
        buildIcon("Search") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(15.5f, 14f)
                lineTo(14.71f, 13.73f)
                curveTo(15.41f, 12.59f, 16f, 11.11f, 16f, 9.5f)
                curveTo(16f, 5.91f, 13.09f, 3f, 9.5f, 3f)
                curveTo(5.91f, 3f, 3f, 5.91f, 3f, 9.5f)
                curveTo(3f, 13.09f, 5.91f, 16f, 9.5f, 16f)
                curveTo(11.11f, 16f, 12.59f, 15.41f, 13.73f, 14.71f)
                lineTo(14f, 15.5f)
                lineTo(19f, 20.49f)
                lineTo(20.49f, 19f)
                lineTo(15.5f, 14f)
                close()
                moveTo(9.5f, 14f)
                curveTo(7.01f, 14f, 5f, 11.99f, 5f, 9.5f)
                curveTo(5f, 7.01f, 7.01f, 5f, 9.5f, 5f)
                curveTo(11.99f, 5f, 14f, 7.01f, 14f, 9.5f)
                curveTo(14f, 11.99f, 11.99f, 14f, 9.5f, 14f)
                close()
            }
        },
    ),
    Check(
        buildIcon("Check") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(9f, 16.17f)
                lineTo(4.83f, 12f)
                lineTo(3.41f, 13.41f)
                lineTo(9f, 19f)
                lineTo(21f, 7f)
                lineTo(19.59f, 5.59f)
                close()
            }
        },
    ),
    Download(
        buildIcon("Download") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(5f, 20f)
                lineTo(19f, 20f)
                lineTo(19f, 18f)
                lineTo(5f, 18f)
                close()
                moveTo(19f, 9f)
                lineTo(15f, 9f)
                lineTo(15f, 3f)
                lineTo(9f, 3f)
                lineTo(9f, 9f)
                lineTo(5f, 9f)
                lineTo(12f, 16f)
                close()
            }
        },
    ),
    Chapters(
        buildIcon("Chapters") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(4f, 6f)
                lineTo(20f, 6f)
                lineTo(20f, 8f)
                lineTo(4f, 8f)
                close()
                moveTo(4f, 11f)
                lineTo(20f, 11f)
                lineTo(20f, 13f)
                lineTo(4f, 13f)
                close()
                moveTo(4f, 16f)
                lineTo(14f, 16f)
                lineTo(14f, 18f)
                lineTo(4f, 18f)
                close()
            }
        },
    ),
    Source(
        buildIcon("Source") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 2f)
                curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
                curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f)
                close()
                moveTo(11f, 19.93f)
                curveTo(7.05f, 19.44f, 4f, 16.08f, 4f, 12f)
                curveTo(4f, 11.38f, 4.08f, 10.79f, 4.21f, 10.21f)
                lineTo(9f, 15f)
                lineTo(9f, 16f)
                curveTo(9f, 17.1f, 9.9f, 18f, 11f, 18f)
                close()
                moveTo(17.9f, 17.39f)
                curveTo(17.64f, 16.58f, 16.9f, 16f, 16f, 16f)
                lineTo(15f, 16f)
                lineTo(15f, 13f)
                curveTo(15f, 12.45f, 14.55f, 12f, 14f, 12f)
                lineTo(8f, 12f)
                lineTo(8f, 10f)
                lineTo(10f, 10f)
                curveTo(10.55f, 10f, 11f, 9.55f, 11f, 9f)
                lineTo(11f, 7f)
                lineTo(13f, 7f)
                curveTo(14.1f, 7f, 15f, 6.1f, 15f, 5f)
                lineTo(15f, 4.59f)
                curveTo(17.93f, 5.78f, 20f, 8.65f, 20f, 12f)
                curveTo(20f, 14.08f, 19.2f, 15.97f, 17.9f, 17.39f)
                close()
            }
        },
    ),
    Refresh(
        buildIcon("Refresh") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(17.65f, 6.35f)
                curveTo(16.2f, 4.9f, 14.21f, 4f, 12f, 4f)
                curveTo(7.58f, 4f, 4.01f, 7.58f, 4f, 12f)
                curveTo(3.99f, 16.42f, 7.57f, 20f, 12f, 20f)
                curveTo(15.73f, 20f, 18.84f, 17.45f, 19.73f, 14f)
                horizontalLineToRelative(-2.08f)
                curveToRelative(-0.82f, 2.33f, -3.04f, 4f, -5.65f, 4f)
                curveToRelative(-3.31f, 0f, -6f, -2.69f, -6f, -6f)
                reflectiveCurveToRelative(2.69f, -6f, 6f, -6f)
                curveToRelative(1.66f, 0f, 3.14f, 0.69f, 4.22f, 1.78f)
                lineTo(13f, 11f)
                horizontalLineToRelative(7f)
                verticalLineTo(4f)
                lineToRelative(-2.35f, 2.35f)
                close()
            }
        },
    ),
}

private fun buildIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()

@Composable
fun ComicsIcon(
    kind: ComicsIconKind,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Black,
    size: Dp = 24.dp,
) {
    Icon(
        imageVector = kind.vector,
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        tint = tint,
    )
}
