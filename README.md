# df-squad-app — 三角洲行动战队管理（原生安卓 App）

Kotlin + Jetpack Compose 编写的原生安卓客户端，配合 `df-squad-web` 网站服务端使用。

## 环境要求

- JDK 17 及以上（CI 使用 17；本机可用更高版本）
- Android SDK：compileSdk 37 / build-tools 37.0.0（`local.properties` 已配置 SDK 路径）
- Gradle 无需单独安装：用项目自带的 wrapper（`gradlew` / `gradlew.bat`，9.8.0）
- Android Studio（可选，用于打开工程）
- 工程路径需为纯 ASCII（当前位于 `C:\Users\14515\Documents\MMR\df-squad-app`）

## 构建命令

```bash
cd C:\Users\14515\Documents\MMR\df-squad-app
gradlew.bat assembleDebug     # 调试包
gradlew.bat assembleRelease   # 签名正式包（R8 混淆裁剪）
gradlew.bat lintDebug         # 静态检查（当前基线 0 errors）
```

产物：`app/build/outputs/apk/debug|release/*.apk`

正式包签名密钥：`app/release.keystore`，密码在 `keystore.properties`（两者均已加入 .gitignore，**请自行备份**——丢失后无法向老用户发升级包，只能换包名重装）。

release 开启 R8 后带混淆：排障需用 `app/build/outputs/mapping/release/mapping.txt` 还原堆栈（该文件未入库，出包后请连同 APK 一起留存）。

## 发新版本

### 方式 A：本地打包

1. 修改 `app/build.gradle.kts` 中的 `versionCode`（+1）与 `versionName`。
2. `gradlew.bat assembleRelease`，把新 APK 发给队员覆盖安装。

### 方式 B：推送到 GitHub 自动出包（推荐）

push 到 `main` 后，GitHub Actions（`.github/workflows/build-apk.yml`）会自动构建并发布到
**Releases → latest**，队员直接下载安装：

```
https://github.com/yoorme/df-squad-app/releases/latest
```

签名所需的 keystore 与密码存放在仓库 Secrets（`RELEASE_KEYSTORE_BASE64` / `KEYSTORE_PASSWORD`）；
未配置时工作流降级为 debug 签名包（可安装但不适合正式分发）。
更换签名密钥后必须在 `keystore.properties` 与仓库 Secrets 两处同步更新。

## 目录结构

```
app/src/main/java/com/yoorme/squadsignup/
├── MainActivity.kt        # 单 Activity 入口；启动等待主题与会话首读，通知点击路由
├── SquadApp.kt            # Application：通知渠道 + 轮询调度 + 应用级协程作用域
├── core/                  # API / 会话存储 / 仓库层 / 时间与拼音工具 / 图片压缩与保存
├── notify/                # 本地通知 + WorkManager 轮询 + 极光推送
└── ui/                    # Compose 界面（auth/events/announcements/members/me/admin）
    ├── theme/             # 配色（默认预设 / 动态取色 / 战队图标）+ 动效令牌
    └── components/        # Markdown 渲染、全屏图片查看、通用组件
```

## 技术要点

- **认证**：`POST /api/auth/app-login` 换取 30 天 Bearer Token，存于应用私有 DataStore；
  401 自动清会话回登录页（改密/重置后旧 token 立即失效）
- **主题**：在「我的 → 外观」选择动态取色（Android 12+）、战队图标取色或六套默认方案。经典蓝沿用网站静态配色。明暗跟随系统，偏好在退出登录后保留。
  选用战队图标取色时，启动或切换到此模式会读取站点的公开 `/favicon.ico`，也可手动刷新。优先使用已缓存的主色，首次离线可使用内置队徽。
- **赛事**按最近开赛时间展示即将进行的比赛。手机点「日历」，宽屏从右栏按北京时间浏览整月或单日。开启「我的赛程」可查看已报名和替补场次。开赛时截止报名。
- **时间统计**从「赛事 → 时间统计」进入。管理员可在确定赛程前独立发起题目，用日历或手动输入添加候选日期。每项可单独启用具体时间，初始值为 20:00。全队可多选、改票、撤票并查看名单。管理员手动结束后只读，投票不会自动报名。
- **添加替补**可从赛事详情或分队调整进入。管理员可在开赛前按昵称、用户名、能力、职责和干员组合搜索，跨搜索多选后批量添加。已报名者的位置不变。
- **分页与离线**支持按页查看已结束赛事、全部赛事、时间统计和公告，每页 20 条。列表和详情的只读快照按站点、账号与会话隔离，最多缓存 40 份、每份 512 KiB，48 小时后失效。点击重试更新，退出或 401 清理快照。投票、编辑、报名和通知轮询始终使用在线接口。
- **公告图片**：编辑页可拍照/相册上传（>5MB 自动压缩并纠正 EXIF 方向，接口与网站管理端相同）；
  正文图片用 `?thumb=1` 请求预览，单击打开原图（拖动/捏合缩放），点下载按钮保存到相册 `Pictures/三角洲行动战队管理`
- **通知**：通知渠道「赛事通知」（高优先级）与「公告通知」；WorkManager 15 分钟轮询兜底
  （跨重启由 WorkManager 自行恢复）；厂商推送见网站仓库 `df-squad-web` 的 `docs/JPush接入指南.md`
  同一通知类型和业务 ID 在本机保留 48 小时去重记录。未向 App 回调的厂商系统直显通知仍需在相应设备上验证。
- **出包**：release 开启 R8 代码及资源裁剪，保留规则见 `app/proguard-rules.pro` 和 `app/src/main/res/raw/squad_keep.xml`。
- **明文 HTTP**：`network_security_config.xml` 仅放行 `20.249.59.63`；站点配置 HTTPS 域名后删掉该文件并改 baseUrl 即可
