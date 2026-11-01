package com.yoorme.squadsignup.core

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

// 按战队切换桌面启动图标：通过启停 activity-alias 实现
// （MMR → ic_mmr，未选择/未登记 → 默认图标）
// "yfd" 条目与 MainYfd 别名保留：YFD 站点已下线，但老用户设备上该别名可能仍处于
// 启用状态，保留它才能在启动迁移时被正确禁用，避免出现两个桌面入口。
object AppIconManager {

    private val ALIASES = linkedMapOf(
        "default" to ".MainDefault",
        "mmr" to ".MainMmr",
        "yfd" to ".MainYfd",
    )

    fun applyForServer(context: Context, serverId: String?) {
        val target = if (serverId != null && ALIASES.containsKey(serverId)) serverId else "default"
        ALIASES.forEach { (id, cls) ->
            val component = ComponentName(context, "${context.packageName}$cls")
            val newState =
                if (id == target) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            if (context.packageManager.getComponentEnabledSetting(component) != newState) {
                runCatching {
                    context.packageManager.setComponentEnabledSetting(
                        component,
                        newState,
                        PackageManager.DONT_KILL_APP,
                    )
                }
            }
        }
    }
}
