package com.yoorme.squadsignup.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yoorme.squadsignup.core.FeedPage
import com.yoorme.squadsignup.core.Snapshot
import com.yoorme.squadsignup.core.TimeFmt
import kotlinx.coroutines.CancellationException
import java.time.Instant

@Composable
internal fun OfflineBanner(savedAt: Long, retry: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("离线只读 · ${TimeFmt.short(Instant.ofEpochMilli(savedAt).toString())} 缓存",
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = retry) { Text("重试") }
        }
    }
}

// 仅在内存保留当前页；切换条件时取消旧请求，离开详情后恢复页码。
@Composable
internal fun <T> FeedList(
    query: String,
    refreshToken: Int,
    top: Dp,
    bottom: Dp,
    empty: String,
    load: suspend (Int) -> Snapshot<FeedPage<T>>,
    id: (T) -> String,
    filter: (T) -> Boolean = { true },
    onOffline: (Boolean) -> Unit = {},
    header: (@Composable (List<T>) -> Unit)? = null,
    row: @Composable (T) -> Unit,
) {
    var page by rememberSaveable(query) { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    var result by remember(query, page) { mutableStateOf<Snapshot<FeedPage<T>>?>(null) }
    var failure by remember(query, page) { mutableStateOf<String?>(null) }
    LaunchedEffect(query, page, refreshToken, retry) {
        failure = null
        try {
            result = load(page)
            onOffline(result?.offlineSince != null)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (e: Exception) {
            onOffline(true)
            failure = if (e is java.io.IOException) "网络不可用，当前页暂无缓存" else e.message ?: "加载失败"
        }
    }
    val snapshot = result
    when {
        failure != null -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top + 12.dp, bottom = bottom),
        ) {
            if (header != null) item { header(emptyList()) }
            if (page > 1) item { TextButton(onClick = { page-- }) { Text("返回上一页") } }
            item { ErrorBox(failure.orEmpty(), retry = { retry++ }) }
        }
        snapshot == null -> LoadingBox()
        else -> key(query, page) {
            val data = snapshot.value
            val visible = data.items.filter(filter)
            LazyColumn(
                modifier = Modifier.fillMaxSize().contentEnter(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top + 16.dp, bottom = bottom),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                snapshot.offlineSince?.let { savedAt -> item { OfflineBanner(savedAt) { retry++ } } }
                if (header != null) item { header(data.items) }
                if (visible.isEmpty()) item { EmptyBox(empty) }
                items(visible, key = { id(it) }) { row(it) }
                if (data.hasNext || page > 1) item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { page-- }, enabled = page > 1) { Text("上一页") }
                        Text("第 $page 页", style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = { page++ }, enabled = data.hasNext) { Text("下一页") }
                    }
                }
            }
        }
    }
}
