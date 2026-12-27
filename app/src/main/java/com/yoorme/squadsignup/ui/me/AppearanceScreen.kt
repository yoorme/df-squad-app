package com.yoorme.squadsignup.ui.me

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Card
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yoorme.squadsignup.core.IconSync
import com.yoorme.squadsignup.core.ThemePreset
import com.yoorme.squadsignup.core.SessionStore
import com.yoorme.squadsignup.core.ThemeMode
import com.yoorme.squadsignup.ui.components.SettingSwitchRow
import com.yoorme.squadsignup.ui.theme.themeColors
import com.yoorme.squadsignup.ui.theme.wallpaperColors
import com.yoorme.squadsignup.ui.theme.dynamicColorSupported
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(store: SessionStore, onBack: () -> Unit) {
    val current by store.theme.collectAsStateWithLifecycle(initialValue = null)
    val settings = current ?: return
    val sync by store.iconPalette.sync.collectAsStateWithLifecycle()
    val floatingBar by store.floatingBar.collectAsStateWithLifecycle(initialValue = true)
    val scope = rememberCoroutineScope()
    val dark = isSystemInDarkTheme()
    val dynamic = wallpaperColors(dark)
    val team = remember(settings.teamSeed, dark) { settings.teamSeed?.let { themeColors(it, dark) } }
    val teamSelected = settings.mode == ThemeMode.TEAM_ICON
    val teamHint = when {
        !teamSelected -> "从战队图标提取主题色"
        sync == IconSync.LOADING -> "正在同步战队图标…"
        sync == IconSync.UNAVAILABLE && team == null -> "暂时无法取色，使用经典蓝"
        sync == IconSync.UNAVAILABLE -> "同步失败，沿用本地配色"
        else -> "使用 ${settings.server.label}图标的主色"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("外观") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("配色方案", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            ElevatedCard(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
                Column(Modifier.selectableGroup()) {
                    ThemeOptionRow(
                        selected = settings.mode == ThemeMode.DYNAMIC,
                        title = "动态取色",
                        subtitle = if (dynamicColorSupported) "跟随系统壁纸配色" else "需要 Android 12 或更高版本",
                        scheme = dynamic,
                        enabled = dynamicColorSupported,
                        onSelect = { scope.launch { store.setThemeMode(ThemeMode.DYNAMIC) } },
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ThemeOptionRow(
                            selected = teamSelected,
                            title = "战队图标取色",
                            subtitle = teamHint,
                            scheme = team,
                            modifier = Modifier.weight(1f),
                            onSelect = { scope.launch { store.setThemeMode(ThemeMode.TEAM_ICON) } },
                        )
                        if (teamSelected) {
                            IconButton(
                                enabled = sync != IconSync.LOADING,
                                onClick = { scope.launch { store.iconPalette.refresh() } },
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = "刷新战队图标配色")
                            }
                        }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    ThemeOptionRow(
                        selected = settings.mode == ThemeMode.DEFAULT,
                        title = "默认方案",
                        subtitle = "内置配色 · ${settings.preset.label}",
                        scheme = remember(settings.preset, dark) { themeColors(settings.preset.seed, dark) },
                        onSelect = { scope.launch { store.setThemeMode(ThemeMode.DEFAULT) } },
                    )
                }
                if (settings.mode == ThemeMode.DEFAULT) {
                    PresetGrid(settings.preset, dark) { preset ->
                        scope.launch { store.selectPreset(preset) }
                    }
                }
            }
            Text(
                "配色即时生效，浅色和深色模式跟随系统。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Text("导航", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp))
            Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
                SettingSwitchRow(
                    title = "悬浮底栏",
                    subtitle = "开启后，内容可从导航栏下方滚过。关闭后，导航栏固定贴底。",
                    checked = floatingBar,
                    onChange = { scope.launch { store.setFloatingBar(it) } },
                )
            }
        }
    }
}

@Composable
private fun ThemeOptionRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    scheme: ColorScheme?,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth()
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium,
                color = if (enabled) colors.onSurface else colors.onSurfaceVariant)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        if (scheme != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (color in listOf(scheme.primary, scheme.secondaryContainer, scheme.tertiaryContainer)) {
                    Box(Modifier.size(14.dp).background(color, CircleShape))
                }
            }
        }
    }
}

@Composable
private fun PresetGrid(selected: ThemePreset, dark: Boolean, onSelect: (ThemePreset) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 16.dp).selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (presets in ThemePreset.entries.chunked(3)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (preset in presets) {
                    val scheme = remember(preset, dark) { themeColors(preset.seed, dark) }
                    val active = selected == preset
                    val shape = MaterialTheme.shapes.medium
                    Column(
                        modifier = Modifier.weight(1f).clip(shape)
                            .background(scheme.surfaceContainer)
                            .border(if (active) 2.dp else 1.dp,
                                if (active) scheme.primary else scheme.outlineVariant, shape)
                            .selectable(active, role = Role.RadioButton, onClick = { onSelect(preset) })
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(32.dp).background(scheme.primary, CircleShape),
                            contentAlignment = Alignment.Center) {
                            if (active) Icon(Icons.Default.Check, null, Modifier.size(20.dp), tint = scheme.onPrimary)
                        }
                        Text(preset.label, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
                    }
                }
            }
        }
    }
}
