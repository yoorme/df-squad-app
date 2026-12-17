# 交接文档（df-squad-app）

> 更新：2026-12-17 · 对应 main 最新提交 · 版本仍为 `versionName 1.5.1 / versionCode 14`

## 1. 项目概览

- 三角洲行动战队管理：Android 原生客户端（Kotlin + Jetpack Compose），配合网站服务端 `yoorme/df-squad-web`（Next.js）。
- 包名 `com.yoorme.squadsignup`；minSdk 26 / targetSdk 36 / compileSdk 37.2；AGP 9.4.1 / Kotlin 2.4.20 / Gradle 9.8.0。
- **当前只保留 MMR 一个站点**：`http://20.249.59.63:3000`（2026-12-17 从旧机 121.196.195.27:3000 迁移，数据已迁）。
- YFD（3001）与 RnSt（3002）已永久下线并从 App 移除；`Servers.RETIRED`（`core/Session.kt`）保留 `yfd`/`rnst` 映射，用于老用户升级时识别残留 `serverId` 并提示。

## 2. 目录与关键文件

```
app/src/main/java/com/yoorme/squadsignup/
├── MainActivity.kt          # 入口：splash 等主题/会话首读、主题实时观察、已下线站点迁移、通知跳转
├── SquadApp.kt              # Application：通知渠道、轮询调度、应用级 appScope
├── core/
│   ├── Session.kt           # Servers.ALL(MMR)/RETIRED、SessionStore(DataStore：token 快照、主题、悬浮底栏、通知水位)
│   ├── Api.kt / Repo.kt     # Retrofit 封装；401 → 清会话 + AuthRequiredException；token 走内存快照
│   ├── ImagePreparer.kt     # 公告图片压缩（>5MB：EXIF 纠向 + 长边 2048 + JPEG）
│   ├── ImageSaver.kt        # 保存到相册（MediaStore / 旧版存储权限）
│   ├── PinyinSearch.kt      # 拼音搜索（API29+ ICU，结果 LruCache）
│   └── AppIconManager.kt    # 桌面启动图标按 serverId 切换（MainDefault/MainMmr；MainYfd 兼容保留）
├── notify/                  # PollWorker(15min 轮询)、Notifier、极光 JPush 封装
└── ui/
    ├── Nav.kt               # Root（登录/注册 + NavHost 路由）+ 页面转场
    ├── MainTabs.kt          # 主界面：底栏（自绘 SquadNavBar）、页签切换、四个列表页
    ├── theme/Theme.kt       # 默认配色(=网站 globals.css)/动态取色、SquadShapes、animateColorScheme
    ├── theme/Motion.kt      # M3 动效令牌（与网站 --md-sys-motion-* 同参）
    ├── components/          # Markdown 渲染、FullScreenImageViewer、Common 通用组件
    ├── announcements/ events/ members/ me/ admin/ auth/
    └── me/AppearanceScreen.kt  # 「我的 → 外观」：主题色切换 + 悬浮底栏开关
app/src/test/.../ShortNavBarTest.kt  # Robolectric 底栏回归测试（悬浮/贴底两态断言 4 个页签）
```

## 3. 近期已交付（2026-10 ~ 12）

- **主题色**：默认（与网站 `globals.css` 静态回退配色逐角色一致）/ 动态取色（Android 12+），「我的 → 外观」切换，**实时生效**（`MainActivity` 用 `collectAsState` 持续观察 `store.themeMode`，切换经 `animateColorScheme` 420ms 过渡）。
- **底栏**：默认悬浮胶囊（可在「外观 → 导航 → 悬浮底栏」关回贴底）；避开系统手势指示条（`navigationBars ∪ mandatorySystemGestures(Bottom)`）；**自绘实现**（`MainTabs.kt` 的 `SquadNavBar`/`SquadNavItem`，普通 Row + 等分 weight）。曾用 material3 `ShortNavigationBar`，真机 release 包上只显示选中项（本地 debug/Robolectric/R8 dex 检查均正常，根因未定位），2026-12-17 改自绘后修复。
- **预测式返回**：Manifest `enableOnBackInvokedCallback=true`；NavHost（navigation 2.10.2）原生 predictive 转场；全屏图片查看用 `PredictiveBackHandler`（进度驱动缩小淡出）；无 App 内开关。
- **公告图片**：编辑页可相册多选上传（>5MB 自动压缩、≤20 张、离开清理未保存 tmp）；正文图片单击全屏（拖动/双指缩放/双击复位、⬇ 保存、✕ 退出、系统返回）；详情页「下载全部照片」；保存到 `Pictures/三角洲行动战队管理`。
- **自查修复**：备份/迁移排除会话 DataStore（`res/xml/backup_rules.xml`、`data_extraction_rules.xml`）；移除未用日历权限；`ImagePreparer` 移出主线程；编辑页详情加载失败不再展示空白表单；注册页返回回登录页；token 内存快照（去掉拦截器每请求 `runBlocking` 读 DataStore）；拼音缓存；`MainTabs` 独立成文件；M3 形状令牌显式化；CI actions 升级 Node24。
- **已删除**：「切换战队站点」入口（只剩 MMR 单站点）。

## 4. 关键约定 / 易踩坑

- **升级迁移**：`MainActivity` 启动时若本地 `serverId` 不在 `Servers.ALL` → 清会话、默认站点归位、登录页一次性提示（文案来自 `Servers.RETIRED`）。`MainYfd` 别名与 `ic_yfd` 资源**故意保留**（老用户设备上该别名可能仍启用），未来版本可删。
- **401 链路**：`Repo.call` 收到 401 → `store.clear()` + 抛 `AuthRequiredException`（**不是** `ApiException` 子类）；UI 协程 catch 需覆盖 `AuthRequiredException` / `ApiException` / `Exception` 三类（未包装的 IO 异常会直接抛）。
- **token 内存快照**：`SessionStore.tokenSnapshot()` 供 OkHttp 拦截器同步读取；由 `token` Flow 的 `onEach`、`saveLogin`、`clear` 更新，`MainActivity` 启动首读用 `currentToken()` 预热。改动时务必保证「有 token 的进程在发出任何 API 前快照已填充」，否则 401 清会话。
- **默认配色 = 网站静态配色**：`ui/theme/Theme.kt` 与 `df-squad-web/src/app/globals.css` 的 `--md-sys-color-*` 逐角色对应，改色两边同步。
- **服务端行为**：`/api/events` 按 `eventTime` 倒序（不是 createdAt）；推送按 `lastSeenAt` 30 天活跃窗口过滤设备。
- **公告图片契约**：`POST /api/upload`（multipart 字段 `file`，仅管理员，≤5MB，魔数嗅探）→ 返回 `/uploads/tmp/xxx`；保存公告时服务端迁移并改写正文与 `images`；`DELETE /api/upload?path=`。
- **推送契约**：JPush extras `type`（`NEW_EVENT`/`NEW_ANNOUNCEMENT`/`EVENT_REMINDER`）+ `eventId`/`announcementId`；设备绑定 `POST/DELETE /api/me/devices`。
- **构建**：`gradlew.bat assembleDebug|assembleRelease|lintDebug|testDebugUnitTest`。release 开 R8（约 5.2MB），`mapping.txt` 在 `app/build/outputs/mapping/release/mapping.txt`（排障必需，未入库）。`isShrinkResources` 保持关闭（极光按名引用资源）。
- **单元测试**：Robolectric 4.18.1 + compose ui-test-junit4；`app/build.gradle.kts` 的 `testOptions` 里测试 JVM 关字节码校验（极光 jar 老字节码缺 stackmap，仅测试进程生效）。
- **发布**：push `main` → CI（`.github/workflows/build-apk.yml`）构建并发布 `Releases → latest`。本地 APK 副本在 `Documents\MMR\三角洲行动战队管理-v1.5.1.apk`。
- **明文 HTTP**：`res/xml/network_security_config.xml` 仅放行 `20.249.59.63`。
- **本机环境**：`~/.gradle/init.gradle`（国内镜像脚本）→ `settings.gradle.kts` 用 `PREFER_SETTINGS` 兼容；本机 JDK 25、CI JDK 17。

## 5. 已知问题 / 后续待办

1. 底栏「只显示赛事」的根因未定位（已用自绘底栏绕过并加 Robolectric 测试）；若未来换回 material3 组件，务必真机验证 release 包。
2. **双通知隐患**：服务端配好 JPUSH 环境变量后，服务端推送与 App `PollWorker` 本地轮询互不去重，同一条可能提醒两次；需先与网站端约定谁负责哪类通知。
3. 资源裁剪未开；`material-icons-extended` 体积大（R8 已裁未用图标），想再瘦身可开 `isShrinkResources`（需 keep 极光资源 + 真机验证）。
4. App 主题不跟随网站「从队徽取色」：网站按各队图标取色，App 只有默认静态色/动态取色。
5. 预测式返回真机未细验；版本号仍为 1.5.1 / 14（发版按 README 升）。
6. `MainYfd` / `ic_yfd` 历史遗留待未来版本删除；拼音搜索在 Android 8/9 不可用（Transliterator 需 API 29+，现状接受）。
7. 明文 HTTP + IP；后续上 HTTPS 域名需改 baseUrl 并删 `network_security_config`。
8. CI 偶发失败：阿里云 Maven 镜像 502 时重跑即可（与代码无关）。

## 6. 与网站端协作

- 网站仓库 `yoorme/df-squad-web` 有独立 Claude 会话（跨会话消息协作，名称以 ListAgents 为准）。约定：两仓库独立改动，涉及同时改的接口契约先在对话里定好再各自落地。
- 网站端近期相关：改密/重置密码时停用设备 + 30 天 `lastSeenAt` 窗口（401 后旧账号推送不再到达）；MMR 已迁新机 `20.249.59.63:3000`。
