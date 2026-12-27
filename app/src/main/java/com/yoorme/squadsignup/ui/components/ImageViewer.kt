package com.yoorme.squadsignup.ui.components

import androidx.activity.ExperimentalActivityApi
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import coil.compose.SubcomposeAsyncImage
import kotlinx.coroutines.CancellationException

/**
 * 全屏图片查看：拖动平移、双指捏合缩放（1x–5x）、双击复位。
 * 左上角 ✕ 退出、右上角 ⬇ 保存到相册（毛玻璃圆形按钮）。
 * 系统返回：预测式返回（PredictiveBackHandler）——手势进行中画面随进度缩小淡出，
 * 完成后退出全屏，取消则回弹。
 */
@OptIn(ExperimentalActivityApi::class)
@Composable
fun FullScreenImageViewer(
    url: String,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ImageViewerStatusIcons()
    val safeInsets = WindowInsets.safeDrawing
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var backProgress by remember { mutableFloatStateOf(0f) }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val next = (scale * zoomChange).coerceIn(1f, 5f)
        scale = next
        offset = if (next <= 1f) Offset.Zero else offset + panChange
    }

    PredictiveBackHandler(enabled = true) { progress ->
        try {
            progress.collect { event -> backProgress = event.progress }
            onDismiss()
        } catch (e: CancellationException) {
            // 手势取消：回弹
            backProgress = 0f
            throw e
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            // 把状态栏遮罩放在缩放图层外，明亮照片和预测式返回时都能看清白色图标。
            .drawWithCache {
                val top = safeInsets.getTop(this).toFloat()
                val height = top + 8.dp.toPx()
                val shade = Color.Black.copy(alpha = 0.64f)
                val brush = Brush.verticalGradient(
                    0f to shade, top / height to shade, 1f to Color.Transparent,
                    endY = height,
                )
                onDrawWithContent {
                    drawContent()
                    if (top > 0f) drawRect(brush, size = Size(size.width, height))
                }
            }
            .graphicsLayer {
                // 预测式返回进度 → 缩小并淡出，露出下层页面
                val p = backProgress.coerceIn(0f, 1f)
                scaleX = 1f - 0.08f * p
                scaleY = 1f - 0.08f * p
                alpha = 1f - 0.35f * p
            }
            .background(Color.Black)
            .clipToBounds(),
    ) {
        SubcomposeAsyncImage(
            model = url,
            contentDescription = "公告图片",
            contentScale = ContentScale.Fit,
            loading = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            },
            error = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("图片加载失败", color = Color.White)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    // 限制平移范围，避免把图片拖出屏幕
                    val maxX = (size.width * (scale - 1f)) / 2f
                    val maxY = (size.height * (scale - 1f)) / 2f
                    translationX = offset.x.coerceIn(-maxX, maxX)
                    translationY = offset.y.coerceIn(-maxY, maxY)
                }
                .transformable(transformState)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { scale = 1f; offset = Offset.Zero },
                    )
                },
        )

        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(safeInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            GlassIconButton(Icons.Default.Close, contentDescription = "退出全屏", onClick = onDismiss)
            GlassIconButton(Icons.Default.Download, contentDescription = "保存到相册", onClick = onDownload)
        }
    }
}

/** 查看器独占状态栏的图标明暗，所有退出路径都恢复进入前的设置。 */
@Composable
internal fun ImageViewerStatusIcons() {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    DisposableEffect(window, view) {
        val controller = WindowCompat.getInsetsController(window, view)
        val previous = controller.isAppearanceLightStatusBars
        controller.isAppearanceLightStatusBars = false
        onDispose { controller.isAppearanceLightStatusBars = previous }
    }
}

/** 毛玻璃风格的圆形图标按钮（半透明底 + 细描边），用于全屏图片上的操作 */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.54f))
            .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}
