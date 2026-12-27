package com.yoorme.squadsignup.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.flow.map

@Composable
internal fun separatingFold(): FoldingFeature? {
    val activity = LocalActivity.current ?: return null
    val features = remember(activity) {
        WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).map { layout ->
            layout.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull { it.isSeparating }
        }
    }
    return features.collectAsStateWithLifecycle(initialValue = null).value
}

@Composable
internal fun SquadRail(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.width(80.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerLow)
            .verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        listOf("赛事" to Icons.Default.EmojiEvents, "公告" to Icons.Default.Campaign,
            "成员" to Icons.Default.Groups, "我的" to Icons.Default.Person).forEachIndexed { index, (label, icon) ->
            NavigationRailItem(
                selected = selected == index,
                onClick = { onSelect(index) },
                icon = { Icon(icon, null) },
                label = { Text(label) },
            )
        }
    }
}

// 在实际可用区域内布局。折叠特征为窗口坐标，需要扣除系统栏和侧栏偏移。
@Composable
internal fun AdaptivePanes(
    fold: FoldingFeature?,
    primary: @Composable (dual: Boolean) -> Unit,
    detail: (@Composable () -> Unit)? = null,
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        Modifier.fillMaxSize().onGloballyPositioned { if (fold != null) origin = it.positionInWindow() },
        contentAlignment = Alignment.TopCenter,
    ) {
        val density = LocalDensity.current
        val bounds = fold?.bounds
        val vertical = fold?.orientation == FoldingFeature.Orientation.VERTICAL
        val horizontal = fold?.orientation == FoldingFeature.Orientation.HORIZONTAL
        val first = with(density) {
            when {
                vertical -> (bounds!!.left - origin.x).toDp()
                horizontal -> (bounds!!.top - origin.y).toDp()
                else -> (maxWidth * 0.43f).coerceIn(320.dp, 520.dp)
            }
        }
        val gap = with(density) {
            when {
                vertical -> bounds!!.width().toDp()
                horizontal -> bounds!!.height().toDp()
                else -> 0.dp
            }
        }
        val second = (if (horizontal) maxHeight else maxWidth) - first - gap
        val usableFold = fold != null && first > 0.dp && second > 0.dp
        when {
            usableFold && horizontal && detail != null -> Column {
                Box(Modifier.height(first).fillMaxWidth()) { primary(true) }
                Spacer(Modifier.height(gap))
                Box(Modifier.weight(1f).fillMaxWidth()) { detail() }
            }
            detail != null && ((usableFold && vertical) || (fold == null && maxWidth >= 680.dp)) -> Row {
                Box(Modifier.width(first).fillMaxHeight()) { primary(true) }
                if (gap > 0.dp) Spacer(Modifier.width(gap)) else VerticalDivider()
                Box(Modifier.weight(1f).fillMaxHeight()) { detail() }
            }
            else -> {
                // 单栏内容放在较大的半屏，避免按钮落在铰链下。
                val safe = when {
                    !usableFold -> Modifier
                    horizontal && first >= second -> Modifier.padding(bottom = second + gap)
                    horizontal -> Modifier.padding(top = first + gap)
                    first >= second -> Modifier.absolutePadding(right = second + gap)
                    else -> Modifier.absolutePadding(left = first + gap)
                }
                Box(safe.widthIn(max = 760.dp).fillMaxSize()) { primary(false) }
            }
        }
    }
}
