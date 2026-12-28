# 三角洲行动战队管理 · Android

[![Build APK](https://github.com/yoorme/df-squad-app/actions/workflows/build-apk.yml/badge.svg?branch=main)](https://github.com/yoorme/df-squad-app/actions/workflows/build-apk.yml)
**Android 8.0+** · Kotlin · Jetpack Compose · Material 3

**[下载正式版 APK](https://github.com/yoorme/df-squad-app/releases/download/latest/app-release.apk)** · [发行页](https://github.com/yoorme/df-squad-app/releases/tag/latest) · [队员使用说明](https://github.com/yoorme/df-squad-web/blob/main/docs/App使用说明.md) · [网页端与后端](https://github.com/yoorme/df-squad-web)

用手机查看赛程、报名分队、统计可用时间和查找队友。当前客户端连接 MMR 战队站点，和网页端共用账号与数据。首次加入战队，请向管理员获取邀请码。

## 从哪里开始

| 页面 | 常用操作 |
| --- | --- |
| 赛事 | 按开赛时间或日历找比赛，报名、加入替补或取消报名。「我的赛程」包含正式和替补场次。 |
| 公告 | 查看公告、图片和留言，参加时间统计。点「仅显示时间统计」筛选，再点一次恢复。 |
| 成员 | 按昵称、职责、能力或擅长干员搜索。可以用空格组合条件。 |
| 我的 | 修改个人资料、密码、外观和通知设置。 |

**管理员**可以在公告页右下角发布公告或时间统计，也可以在赛事详情和分队调整中管理替补。时间统计支持多选、改票和撤票。投票不会自动创建赛事或替你报名。

网络中断时，已缓存的赛事、公告和时间统计可只读查看。报名、投票和编辑需要联网。缓存按账号和会话隔离，退出登录后会清理。

## 本地构建

准备 JDK 17 或兼容版本、Android SDK 37（minor API 2）及 Build Tools 37.0.0。使用仓库自带的 Gradle Wrapper。通过 `ANDROID_HOME` 或本地 `local.properties` 的 `sdk.dir` 指定 SDK 目录。

```bash
git clone https://github.com/yoorme/df-squad-app.git
cd df-squad-app
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
```

Windows PowerShell 在仓库根目录执行 `.\gradlew.bat assembleDebug` 和 `.\gradlew.bat testDebugUnitTest lintDebug`。调试包位于 `app/build/outputs/apk/debug/`。

要连接自建站点，先在 [Session.kt](app/src/main/java/com/yoorme/squadsignup/core/Session.kt) 的 `Servers` 中修改站点地址和战队前缀，再重新构建。推送配置见 [JPush 接入指南](https://github.com/yoorme/df-squad-web/blob/main/docs/JPush接入指南.md)。

## 签名与分发

| 方式 | 操作 | 产物 |
| --- | --- | --- |
| 本地签名 | 按 [构建配置](app/build.gradle.kts) 准备仓库根目录的 `keystore.properties` 和签名文件，运行 `./gradlew assembleRelease` | `app/build/outputs/apk/release/` |
| GitHub Actions | 向 `main` 推送触发 [Build APK](.github/workflows/build-apk.yml)。手动运行工作流仅生成构建附件 | 推送构建会更新 `latest` 发行页 |

- 本地签名配置读取 `storeFile`、`storePassword`、`keyAlias` 和 `keyPassword`。`storeFile` 相对 `app/` 解析。不要提交密钥或口令。
- 自动签名使用仓库 Secrets 中的 `RELEASE_KEYSTORE_BASE64` 和 `KEYSTORE_PASSWORD`，工作流使用别名 `squadapp`。缺少密钥时会构建调试包，正式分发前请核对文件名和签名。
- 发新版时在 [app/build.gradle.kts](app/build.gradle.kts) 更新 `versionName` 并递增 `versionCode`。覆盖安装需要沿用原签名。为便于还原 R8 堆栈，请将同次构建的 `app/build/outputs/mapping/release/mapping.txt` 与 APK 一起留存。

## 代码导航

| 目录 | 内容 |
| --- | --- |
| [core](app/src/main/java/com/yoorme/squadsignup/core) | API、会话、离线缓存、成员搜索和图片处理 |
| [ui](app/src/main/java/com/yoorme/squadsignup/ui) | Compose 页面、导航、主题与共用组件 |
| [notify](app/src/main/java/com/yoorme/squadsignup/notify) | 极光推送、通知去重与 WorkManager 定期检查 |
| [测试](app/src/test/java/com/yoorme/squadsignup) | 单元测试及 Robolectric 上的 Compose 界面测试 |
