package com.zenkit.comics.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zenkit.comics.domain.Comic
import com.zenkit.comics.domain.PageRotation
import com.zenkit.comics.ui.ComicsViewModel
import com.zenkit.comics.ui.theme.LocalComicsPalette

const val COVER_REQ_WIDTH = 360
const val COVER_REQ_HEIGHT = 480

/** 双击缩放的目标倍数。 */
private const val ZOOM_SCALE = 2f

/** 书架封面：按 360×480 降采样解码并走内存缓存，避免大图在列表中 OOM。 */
@Composable
fun ComicCoverImage(
    viewModel: ComicsViewModel,
    comic: Comic,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    cacheVersion: Int = 0,
) {
    val palette = LocalComicsPalette.current
    val bitmap by produceState<Bitmap?>(
        initialValue = null,
        key1 = comic.id,
        key2 = comic.coverKey ?: comic.coverUrl,
        key3 = cacheVersion,
    ) {
        value = viewModel.coverBitmap(comic, COVER_REQ_WIDTH, COVER_REQ_HEIGHT)
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            SkeletonBlock(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(0.dp),
            )
            ComicsIcon(
                kind = if (comic.isOnline) ComicsIconKind.Source else ComicsIconKind.Archive,
                contentDescription = null,
                tint = palette.muted.copy(alpha = 0.6f),
                size = 30.dp,
            )
        }
    }
}

/**
 * 翻页模式单页：异步加载降采样位图，点击左 / 中 / 右区域触发翻页或呼出工具栏，
 * 双击在 1x 与 2x 间切换缩放（放大时以点击位置为锚点，单指拖动平移且不会拖出画面）。
 */
@Composable
fun ZoomablePage(
    viewModel: ComicsViewModel,
    pageIndex: Int,
    reqW: Int,
    reqH: Int,
    background: Color,
    onTapLeft: () -> Unit,
    onTapRight: () -> Unit,
    onTapCenter: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
    retryKey: Int = 0,
    onRetry: () -> Unit = {},
    pageRotation: PageRotation = PageRotation.NONE,
    cropMargins: Boolean = false,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, pageIndex, reqW, reqH, retryKey, cropMargins) {
        value = viewModel.pageBitmap(pageIndex, reqW, reqH)
    }
    val density = LocalDensity.current
    var scale by remember(pageIndex) { mutableFloatStateOf(1f) }
    var offset by remember(pageIndex) { mutableStateOf(Offset.Zero) }
    var viewWidth by remember { mutableStateOf(1) }
    var viewHeight by remember { mutableStateOf(1) }
    val zoomed = scale > 1.01f
    val zoomedState = rememberUpdatedState(zoomed)
    LaunchedEffect(zoomed) { onZoomChanged(zoomed) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(background)
            .clipToBounds()
            .onSizeChanged {
                viewWidth = it.width.coerceAtLeast(1)
                viewHeight = it.height.coerceAtLeast(1)
            }
            .pointerInput(pageIndex) {
                detectTapGestures(
                    onDoubleTap = { position ->
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = ZOOM_SCALE
                            val maxX = viewWidth * (ZOOM_SCALE - 1f) / 2f
                            val maxY = viewHeight * (ZOOM_SCALE - 1f) / 2f
                            offset = Offset(
                                (-(ZOOM_SCALE - 1f) * (position.x - viewWidth / 2f)).coerceIn(-maxX, maxX),
                                (-(ZOOM_SCALE - 1f) * (position.y - viewHeight / 2f)).coerceIn(-maxY, maxY),
                            )
                        }
                    },
                    onTap = { position ->
                        if (!zoomedState.value) {
                            val third = viewWidth / 3f
                            when {
                                position.x < third -> onTapLeft()
                                position.x > third * 2f -> onTapRight()
                                else -> onTapCenter()
                            }
                        }
                    },
                )
            }
            .pointerInput(pageIndex, zoomed) {
                if (zoomed) {
                    detectDragGestures { change, dragAmount ->
                        val maxX = viewWidth * (scale - 1f) / 2f
                        val maxY = viewHeight * (scale - 1f) / 2f
                        offset = Offset(
                            (offset.x + dragAmount.x).coerceIn(-maxX, maxX),
                            (offset.y + dragAmount.y).coerceIn(-maxY, maxY),
                        )
                        change.consume()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            // 旋转 90° / 270° 时先交换图片框的宽高再旋转，旋转后的画面仍贴合屏幕区域而不是被裁切。
            val imageSize = if (pageRotation.swapsAxes) {
                Modifier.size(
                    width = with(density) { viewHeight.toDp() },
                    height = with(density) { viewWidth.toDp() },
                )
            } else {
                Modifier.fillMaxSize()
            }
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "第 ${pageIndex + 1} 页",
                contentScale = ContentScale.Fit,
                modifier = imageSize
                    .graphicsLayer {
                        rotationZ = pageRotation.degrees.toFloat()
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
        } else if (errorMessage != null) {
            PageErrorOverlay(message = errorMessage, onRetry = onRetry)
        } else {
            SkeletonBlock(
                modifier = Modifier.size(width = 96.dp, height = 132.dp),
                shape = RoundedCornerShape(10.dp),
            )
        }
    }
}

/** 纵向卷轴（Webtoon）单页：按页面宽高比占位，解码宽度对齐屏幕宽度，支持双击缩放（以点击位置为锚点）。 */
@Composable
fun WebtoonPage(
    viewModel: ComicsViewModel,
    pageIndex: Int,
    aspectRatio: Float,
    reqW: Int,
    background: Color,
    onTapCenter: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
    retryKey: Int = 0,
    onRetry: () -> Unit = {},
    pageRotation: PageRotation = PageRotation.NONE,
    cropMargins: Boolean = false,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, pageIndex, reqW, retryKey, cropMargins) {
        value = viewModel.pageBitmap(pageIndex, reqW, 0)
    }
    var scale by remember(pageIndex) { mutableFloatStateOf(1f) }
    var offset by remember(pageIndex) { mutableStateOf(Offset.Zero) }
    var viewWidth by remember { mutableStateOf(1) }
    var viewHeight by remember { mutableStateOf(1) }
    val zoomed = scale > 1.01f
    val zoomedState = rememberUpdatedState(zoomed)
    LaunchedEffect(zoomed) { onZoomChanged(zoomed) }
    val baseAspect = aspectRatio.coerceIn(0.05f, 6f)
    val displayAspect = if (pageRotation.swapsAxes) (1f / baseAspect).coerceIn(0.05f, 6f) else baseAspect

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(displayAspect)
            .background(background)
            .clipToBounds()
            .onSizeChanged {
                viewWidth = it.width.coerceAtLeast(1)
                viewHeight = it.height.coerceAtLeast(1)
            }
            .pointerInput(pageIndex) {
                detectTapGestures(
                    onDoubleTap = { position ->
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = ZOOM_SCALE
                            val maxX = viewWidth * (ZOOM_SCALE - 1f) / 2f
                            val minY = -(ZOOM_SCALE - 1f) * viewHeight
                            offset = Offset(
                                (-(ZOOM_SCALE - 1f) * (position.x - viewWidth / 2f)).coerceIn(-maxX, maxX),
                                (-(ZOOM_SCALE - 1f) * position.y).coerceIn(minY, 0f),
                            )
                        }
                    },
                    onTap = { if (!zoomedState.value) onTapCenter() },
                )
            }
            .pointerInput(pageIndex, zoomed) {
                if (zoomed) {
                    detectDragGestures { change, dragAmount ->
                        val maxX = viewWidth * (scale - 1f) / 2f
                        val minY = -(scale - 1f) * viewHeight
                        offset = Offset(
                            (offset.x + dragAmount.x).coerceIn(-maxX, maxX),
                            (offset.y + dragAmount.y).coerceIn(minY, 0f),
                        )
                        change.consume()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            val imageModifier = if (pageRotation.swapsAxes) {
                Modifier.size(width = maxHeight, height = maxWidth)
            } else {
                Modifier.fillMaxSize()
            }
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "第 ${pageIndex + 1} 页",
                contentScale = ContentScale.FillWidth,
                modifier = imageModifier
                    .graphicsLayer {
                        rotationZ = pageRotation.degrees.toFloat()
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    },
            )
        } else if (errorMessage != null) {
            PageErrorOverlay(message = errorMessage, onRetry = onRetry)
        } else {
            SkeletonBlock(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(0.dp),
            )
        }
    }
}

/** 远程图片加载失败时的占位：中文错误提示 + 重试按钮。 */
@Composable
private fun PageErrorOverlay(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.82f),
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "重试",
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.18f))
                .clickable(onClick = onRetry)
                .padding(horizontal = 18.dp, vertical = 8.dp),
        )
    }
}
