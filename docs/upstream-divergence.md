# 与上游的差异清单

## 基线

- Upstream: `HapeLee/legado-with-MD3`
- Baseline commit: `c42f954830ab2c36ca411dc75d88ccf590ab8ce1`
- Baseline date: 2026-12-11
- Full commit count at baseline: 9118
- Last baseline tag: `upstream-base-2026-12-04`（仅历史标记；后续同步不再新建 tag）
- License: GPL-3.0

本表记录工作树中相对上游的改动。Phase 0 不改变阅读、书源、RSS、TTS、Web 服务、导入导出或备份恢复的业务逻辑。

## 仓库与治理

| 文件 | 状态 | 原因 |
|---|---|---|
| `.gitattributes` | done | hooks 固定 LF |
| `.gitignore` | done | 忽略 `.localprivacy/`、`dist/`、`.tools/`、release keystore |
| `AGENTS.md` | done | 顶部 Local+ 指针；修正旧 applicationId 说明 |
| `AGENTS.localplus.md` | done | fork 身份、远端、隐私、构建、SDD/TDD/BDD 约束 |
| `README.md` | done | 顶部 Local+ 说明（GPL/差异/构建/发布）；下半为上游原文，冲突时上方保留 Local+、下方取上游 |
| `docs/dev-process.md` | done | SDD/TDD/BDD 流程 |
| `docs/dev-env.md` | done | 工具链、Windows KSP 同盘要求、代理、debug 证书指纹 |
| `docs/reference-project-matrix.md` | done | 五个参考项目对照 |
| `docs/coexistence.md` | done | 与既有 Legado 应用共存和迁移 |
| `docs/upstream-sync.md` | done | 上游同步 runbook |
| `docs/upstream-divergence.md` | done | 本文件 |
| `docs/apk-release.md` | done | 本地发版 runbook |
| `docs/releases/` | done | 每个 release 的说明 |
| `docs/releases/v3.26.31-localplus.9075.md` | done | 本次 release 说明 |
| `docs/releases/3.26.33-local.1.0.md` | done | 私有 squash-release 首次发布说明 |
| `specs/README.md` | done | SDD 模板 |
| `specs/app-identity/spec.md` | done | 应用身份规格 |
| `specs/privacy-gate/spec.md` | done | 隐私门禁规格 |
| `features/README.md` | done | Gherkin 场景到测试映射 |
| `features/app-identity.feature` | done | 身份/About/deep link 场景 |
| `features/privacy-gate.feature` | done | 隐私门禁场景 |

## 构建与身份

| 文件 | 状态 | 原因 |
|---|---|---|
| `build.gradle.kts` | done | 移除 google-services 插件声明 |
| `gradle/libs.versions.toml` | done | 移除 Firebase BOM/Analytics/Perf 与 google-services 插件 |
| `gradle.properties` | done | debug 默认关闭 ABI split；release 脚本显式开启 |
| `app/build.gradle.kts` | done | 移除 google-services/Firebase；追加 `localplus.gradle` |
| `app/localplus.gradle` | done | applicationId、git 版本、固定 debug 签名、BuildConfig、APK 名、build-info、JaCoCo |
| `app/google-services.json` | done | 删除，避免使用上游 Firebase 项目 |
| `.github/workflows/legado.jks` | done | 删除，不复用上游签名密钥 |
| `keystore/debug.keystore` | done | 跨机器固定 debug 签名 |
| `baselineProfile/src/main/java/io/legado/baselineprofile/StartupBenchmarks.kt` | done | target package 改为 Local+ |
| `baselineProfile/src/main/java/io/legado/baselineprofile/BaselineProfileGenerator.kt` | done | target package 改为 Local+ |
| `tools/capture_reader_c3_baseline.py` | done | 默认 debug package 改为 Local+ |
| `app/src/main/AndroidManifest.xml` | done | 增加 `legadolp://`，保留 `legado/yuedu`；Web tile 标签；移除 Firebase provider |
| `app/src/main/java/io/legado/app/localplus/LocalPlusIdentity.kt` | done | 身份/端口/目录/渠道常量 |
| `app/src/main/java/io/legado/app/localplus/BuildInfo.kt` | done | build-info 解析与隐私校验 |
| `app/src/main/java/io/legado/app/localplus/UpdatePolicy.kt` | done | 旧上游检查仍禁用；更新入口已改用 `AppUpdateLocalPlus` |

## 运行时身份与默认值

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/constant/AppConst.kt` | done | 通知渠道 ID 使用 Local+ 前缀；日志 tag |
| `app/src/main/java/io/legado/app/domain/model/settings/OtherSettings.kt` | done | webPort 18222；Firebase/自动更新默认关闭 |
| `app/src/main/java/io/legado/app/data/repository/FeatureSettingsRepositories.kt` | done | 设置映射默认端口/目录/Firebase/自动更新 |
| `app/src/main/java/io/legado/app/ui/config/otherConfig/OtherConfigContract.kt` | done | UI 初始 webPort 18222 |
| `app/src/main/java/io/legado/app/service/WebService.kt` | done | webPort fallback 18222；WebSocket 自动 +1 |
| `app/src/main/java/io/legado/app/domain/model/settings/BackupSettings.kt` | done | WebDAV 默认目录 `legado-local-plus` |
| `app/src/main/java/io/legado/app/ui/config/backupConfig/BackupConfigScreen.kt` | done | WebDAV UI 默认目录 |
| `app/src/main/java/io/legado/app/utils/FirebaseManager.kt` | done | 无 Firebase SDK 调用的安全 no-op |
| `app/src/main/java/io/legado/app/help/update/AppUpdateGitHub.kt` | done | 旧上游检查保留；入口改用 `AppUpdateLocalPlus` |
| `app/src/main/java/io/legado/app/help/update/AppUpdateLocalPlus.kt` | done | 指向 Local+ 公开发布库的更新检查，按产品/ABI/versionCode 选包 |
| `app/src/main/java/io/legado/app/help/JsExtensions.kt` | done | `openUrl` 接受 `legadolp` |
| `app/src/main/java/io/legado/app/ui/widget/dialog/BottomWebViewDialog.kt` | done | scheme 路由接受 `legadolp` |
| `app/src/main/java/io/legado/app/ui/browser/WebViewRouteScreen.kt` | done | scheme 路由接受 `legadolp` |
| `app/src/main/java/io/legado/app/ui/rss/read/RssReadWebController.kt` | done | scheme 路由接受 `legadolp` |
| `app/src/main/java/io/legado/app/ui/book/info/BookInfoScreen.kt` | done | scheme 路由接受 `legadolp` |
| `app/src/main/java/io/legado/app/ui/book/readaloud/cloudtts/CloudTtsViewModel.kt` | done | scheme 判断接受 `legadolp` |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookViewModel.kt` | done | scheme 判断接受 `legadolp` |
| `app/src/main/java/io/legado/app/ui/about/AboutContract.kt` | done | 构建信息 intent |
| `app/src/main/java/io/legado/app/ui/about/AboutViewModel.kt` | done | 读取 build-info；更新禁用提示 |
| `app/src/main/java/io/legado/app/ui/about/AboutScreen.kt` | done | Material/Oxygen/Mochi/COUI About 构建信息入口 |
| `app/src/main/java/io/legado/app/ui/about/MiuixAboutScreen.kt` | done | Miuix About 构建信息入口 |
| `app/src/main/java/io/legado/app/ui/config/privateConfig/PrivateConfigContract.kt` | done | 匿名统计开关首帧默认关闭，与 Local+ 禁用策略一致 |
| `app/src/main/res/values/strings.xml` | done | 品牌、构建信息、更新禁用、WebDAV 文案 |
| `app/src/main/res/values-zh-rCN/strings.xml` | done | 中文品牌与本地化文案 |
| `app/src/main/res/values-zh-rTW/strings.xml` | done | 繁中品牌与本地化文案 |
| `app/src/main/res/values-zh-rHK/strings.xml` | done | 港繁品牌与本地化文案 |
| `app/src/debug/res/values/strings.xml` | done | debug label 与主应用一致 |
| `app/src/debug/res/values-zh-rCN/strings.xml` | done | debug 中文 label |
| `app/src/main/assets/privacyPolicy.md` | done | 声明不启用 Firebase |
| `app/src/main/assets/disclaimer.md` | done | 移除 Firebase Crashlytics 声明 |
| `app/src/main/assets/web/help/md/webDavBookHelp.md` | done | WebDAV 书籍目录示例 |
| `api.md` | done | Local+ ContentProvider authority 与权限说明 |

## 本地书库（Local Shelf）

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfContract.kt` | done | 本地书库 UDF 契约；书架标签、帮助、移除、加入书架与压缩包选择语义 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfViewModel.kt` | done | 本地书库状态、分页、打开、加入书架、压缩包条目选择（图片型漫画压缩包直开）、移出书架与移除动作；所有 toast 走字符串资源与错误码映射 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfGroup.kt` | done | 书架「本地书库」虚拟分组与注入/选中索引纯函数 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfMenu.kt` | done | 本地书库标签的更多菜单动作；视图/筛选/排序已收进布局设置，这里只保留动作 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfContent.kt` | done | 复用书架网格/列表设置的本地书库内容区；接入加入书架回调；漫画目录角标与无障碍标签 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfTabHost.kt` | done | 书架标签宿主：SAF 选择器、效果与弹层（含压缩包条目选择） |
| `app/src/main/java/io/legado/app/localplus/localshelf/components/LocalShelfAddSourceDialog.kt` | done | 添加本地目录对话框 |
| `app/src/main/java/io/legado/app/localplus/localshelf/components/LocalShelfConfigSection.kt` | done | 布局设置里的本地书库分节：视图模式、显示文件夹/子目录/失效条目与排序 |
| `app/src/main/java/io/legado/app/localplus/localshelf/components/LocalShelfMechanismHelp.kt` | done | 可折叠机制说明、帮助弹层与移除确认框；补充彻底删除文件与压缩包解压说明 |
| `app/src/main/java/io/legado/app/localplus/localshelf/components/LocalShelfSourcesSheet.kt` | done | 本地源管理面板；源错误码映射为当前语言文案 |
| `app/src/main/java/io/legado/app/localplus/localshelf/components/LocalShelfItemActionSheet.kt` | done | 条目长按操作面板（含压缩包的加入书架/其它应用打开/重定位/移出书架/从本地书库移除/彻底删除/漫画打开） |
| `app/src/main/java/io/legado/app/localplus/localshelf/components/LocalShelfArchiveEntryDialog.kt` | done | 多书压缩包的条目选择弹层 |
| `app/src/main/java/io/legado/app/localplus/localshelf/components/LocalShelfDeleteFileDialog.kt` | done | 彻底删除源文件的二次确认 |
| `app/src/main/java/io/legado/app/localplus/localshelf/components/LocalShelfCleanupDialog.kt` | done | 清理失效条目的确认框 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfDatabase.kt` | done | 独立 `local_shelf.db` |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfAggregates.kt` | done | 目录聚合的共享写回 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfBookBinder.kt` | done | 已打开书籍的主键迁移 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfEntry.kt` | done | 本地索引实体 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfEntryDao.kt` | done | 本地索引 DAO；增加 `updateKind` 供漫画目录写回 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfScanQueueEntry.kt` | done | 持久化断点扫描队列实体 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfScanQueueDao.kt` | done | 断点扫描队列 DAO |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfRepository.kt` | done | 分页查询、懒物化 Book（含不开书的 ensureBook）、压缩包条目枚举/打开/加入书架、图片型漫画压缩包识别与失效条目修复；失败只携带稳定错误码 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfSaf.kt` | done | SAF/文件路径解析；严格列目录与持久化权限判断 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfScanner.kt` | done | 增量扫描器；空列表不再清空整层索引；错误信息只写稳定错误码；扫描写回扁平漫画目录；懒加载单层扫描不发布 `running` 状态 |
| `app/src/test/java/io/legado/app/localplus/localshelf/data/LocalShelfScannerLazySyncTest.kt` | done | 懒加载不残留扫描状态且仍触发刷新（新增） |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalEntryClassifier.kt` | done | 书籍/压缩包分类 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfActions.kt` | done | 长按动作资格（含加入书架）与打开 MIME 判断 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalScanPlanner.kt` | done | 目录 diff 纯逻辑；空列表保护判定 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfModels.kt` | done | 本地书库领域模型 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfPath.kt` | done | 源相对路径工具 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfScanQueueStatus.kt` | done | 扫描队列状态常量 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfScanRequests.kt` | done | 扫描请求去重 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfScanEta.kt` | done | 扫描 ETA 纯计算 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfRefreshPolicy.kt` | done | 扫描刷新保留分页、规格变化才重置 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfErrorCode.kt` | done | 扫描/修复/压缩包失败的稳定错误码与 `LocalShelfFailure` |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfErrorText.kt` | done | 错误码到字符串资源的纯 JVM 映射，未知码回退原文 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalArchiveEntries.kt` | done | 压缩包内书籍条目的纯筛选与稳定排序 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalMangaDirDetector.kt` | done | 扁平漫画目录与章节容器的纯判定 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfSqlBuilder.kt` | done | 视图/分页 SQL；Folders 视图包含 `MANGA_DIR` |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalSortKey.kt` | done | 自然排序键 |
| `app/src/main/java/io/legado/app/localplus/localshelf/settings/LocalShelfSourceRepository.kt` | done | 源定义与视图偏好 |
| `app/src/test/java/io/legado/app/localplus/localshelf/data/LocalShelfEntryDaoTest.kt` | done | 索引分页/失效测试 |
| `app/src/test/java/io/legado/app/localplus/localshelf/data/LocalShelfRandomRoamGatewayTest.kt` | done | 本地随机补目录判定测试（新增） |
| `app/src/test/java/io/legado/app/localplus/localshelf/data/LocalShelfScanQueueDaoTest.kt` | done | 扫描队列状态与恢复测试 |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalShelfPathTest.kt` | done | 路径测试 |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalSortKeyTest.kt` | done | 排序键测试 |
| `app/src/test/java/io/legado/app/localplus/localshelf/LocalShelfScanPolicyTest.kt` | done | 空列表保护判定测试 |
| `app/src/test/java/io/legado/app/localplus/localshelf/LocalShelfActionsTest.kt` | done | 长按动作资格测试（含加入书架） |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalScanPlannerTest.kt` | done | 扫描 diff 测试 |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalShelfSqlBuilderTest.kt` | done | 视图/分页 SQL 测试 |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalShelfScanRequestsTest.kt` | done | 扫描请求去重测试 |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalShelfScanEtaTest.kt` | done | 扫描 ETA 测试 |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalShelfRefreshPolicyTest.kt` | done | 刷新分页策略测试 |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalShelfErrorTextTest.kt` | done | 错误码资源映射与未知码回退测试 |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalArchiveEntriesTest.kt` | done | 压缩包候选书籍筛选与排序测试 |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalMangaDirDetectorTest.kt` | done | 扁平漫画目录判定与章节容器排除测试 |
| `app/src/test/java/io/legado/app/localplus/localshelf/LocalShelfGroupTest.kt` | done | 虚拟分组注入、选中索引与保留 ID 测试 |
| `app/src/main/java/io/legado/app/ui/main/bookshelf/BookshelfViewModel.kt` | done | 注入「本地书库」虚拟分组；虚拟 ID 在进入 BookDao 前短路 |
| `app/src/main/java/io/legado/app/ui/main/bookshelf/BookshelfScreen.kt` | done | 书架一级标签渲染本地书库；顶栏菜单/搜索分流；布局入口固定在搜索与更多之间；断开独立页面入口 |
| `app/src/main/java/io/legado/app/ui/main/MainScreen.kt` | done | 移除本地书库独立导航回调 |
| `app/src/main/java/io/legado/app/ui/main/MainNavGraph.kt` | done | 旧 `MainRouteLocalShelf` 仅保留恢复返回栈的兼容入口，浏览迁移到书架标签 |
| `app/src/main/java/io/legado/app/ui/main/MainNavKey.kt` | done | 保留旧 route key 供返回栈恢复；不再主动导航 |
| `app/src/main/java/io/legado/app/ui/main/MainNavigator.kt` | done | 旧本地书库 route 的返回栈规则保留 |
| `app/src/main/java/io/legado/app/di/appModule.kt` | done | 注册本地索引库、DAO、Repository、Scanner、ViewModel |
| `app/src/main/java/io/legado/app/constant/PreferKey.kt` | done | `localShelfSettings` 存储键 |
| `app/src/main/res/values/strings.xml` | done | 本地书库英文文案，含 toast/错误码/帮助文案 |
| `app/src/main/res/values-zh-rCN/strings.xml` | done | 本地书库中文文案，含 toast/错误码/帮助文案 |
| `specs/local-shelf/spec.md` | done | SDD：需求、验收条件、测试映射 |
| `features/local-shelf.feature` | done | BDD：本地书库关键流程 |
| `features/README.md` | done | 本地书库场景到测试的映射 |
| `docs/dev/feature-catalog.md` | done | 登记本地书库的 canonical owner |

### 本地书库封面与标题

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/ui/widget/components/image/cover/CoilBookCover.kt` | done | 新增 `showTextOverlay`，本地书库可关闭默认书名绘制 |
| `app/src/main/java/io/legado/app/ui/main/bookshelf/BookItem.kt` | done | 封面标题使用 `titleMaxLines`，并为进度角标预留空间 |

### 本地书库打开与卡片信息修复

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfModels.kt` | done | `LocalShelfBookInfo` 携带未读标记；纯函数判定真实阅读进度，不依赖默认为当前时间的 `durChapterTime` |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfRepository.kt` | done | 物化 Book 到 UI 信息时区分“已物化未读”和“已有进度”，未读不再提供进度文本 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfContent.kt` | done | 网格 footer 的大小和日期拆成两行；未读显示“未读”而不是空进度条；列表和无障碍口径一致 |
| `app/src/main/java/io/legado/app/ui/main/bookshelf/BookshelfScreen.kt` | done | 本地书库物化后改走应用内 `onOpenLocalBook` 回调，不再重新拉起 MainActivity |
| `app/src/main/java/io/legado/app/ui/main/MainScreen.kt` | done | 透传本地书库开书回调 |
| `app/src/main/java/io/legado/app/ui/main/MainNavGraph.kt` | done | 抽取 `Book.toMainOpenRoute`，普通书架和本地书库共用 Nav3 开书分流 |
| `app/src/main/java/io/legado/app/utils/ContextExtensions.kt` | done | `startActivityForBook` 补 `SINGLE_TOP`，其余 Activity 重启入口也能把 intent 送进现有宿主 |
| `app/src/main/java/io/legado/app/utils/FragmentExtensions.kt` | done | 与 Context 版本保持同一套 flag 口径 |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalShelfProgressTest.kt` | done | 未读判定单测 |
| `app/src/test/java/io/legado/app/ui/main/BookOpenRouteTest.kt` | done | 文本/漫画/音频/视频开书路由映射单测 |
| `features/local-shelf.feature` | done | 更新本地书库网格元信息与未读展示的验收描述 |

## TXT 可读性探测与编码/流读取加固

加密、压缩或损坏的 `.txt` 过去会被 ICU 以低置信度猜成 UTF-16LE，导入后整本乱码。
这里增加独立的字节级探测，并在导入和打开前拒绝非文本；同时修复 UTF-16 行分割、
content Uri 映射和 `available()`/`skip()` 依赖。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/help/book/text/TextFileProbe.kt` | done | BOM/UTF-8/GB18030/UTF-16/熵/控制字符探测；先判 kind 再取 charset |
| `app/src/main/java/io/legado/app/help/book/text/TxtLineBreak.kt` | done | UTF-16LE/BE 按代码单元定位换行，避免分块错位 |
| `app/src/main/java/io/legado/app/exception/UnsupportedTextFileException.kt` | done | 有内容但不是可识别文本的专用异常 |
| `app/src/main/java/io/legado/app/model/localBook/TextFile.kt` | done | 打开前探测；使用探测 charset；UTF-16 行分割；skip/read 替代 available |
| `app/src/main/java/io/legado/app/model/localBook/LocalBook.kt` | done | 纯文本导入前探测，密文/损坏文件不落库 |
| `app/src/main/java/io/legado/app/utils/EncodingDetect.kt` | done | 统一走 TextFileProbe；修正 getFileBytes 只采样高字节的问题 |
| `app/src/main/java/io/legado/app/utils/UriExtensions.kt` | done | content Uri 走 ContentResolver/openFileDescriptor，不再转真实路径 |
| `app/src/main/java/io/legado/app/ui/association/FileAssociationActivity.kt` | done | VIEW 单文件持久化授权；无书库目录时复制到应用私有书库 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookLoadDelegate.kt` | done | 不可识别文本给出明确提示，不再只显示 LoadTocError |
| `app/src/main/res/values/strings.xml` | done | 不可识别文本英文文案 |
| `app/src/main/res/values-zh-rCN/strings.xml` | done | 不可识别文本简体文案 |
| `app/src/main/res/values-zh-rTW/strings.xml` | done | 不可识别文本繁中文案 |
| `app/src/main/res/values-zh-rHK/strings.xml` | done | 不可识别文本港繁文案 |
| `app/src/test/java/io/legado/app/help/book/text/TextFileProbeTest.kt` | done | 编码/密文/空文件/采样测试 |
| `app/src/test/java/io/legado/app/help/book/text/TxtLineBreakTest.kt` | done | UTF-16LE/BE 行边界测试 |

## TXT 长章节拆分偏移修复

超长章节（> 102400 字节）拆分时，拆分终点和后续章节起点曾被算成
`块起点 + 上一匹配到本匹配的字节数`，漏掉当前 512 KB 块内标题之前已经走过的前缀。
结果是拆分范围提前结束，剩余正文不属于任何章节，随后又被 `substringAfter(title)`
按标题整段裁掉；用户看到的是「读到某一句后直接跳到下一章」，关掉「拆分超长章节」
才会恢复。原版 Legado、上游与本仓库长期共有该缺陷。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/model/localBook/TextFile.kt` | done | 拆分终点/章节起点改用标题的绝对字节偏移；标题只在正文开头剥离并记录偏移失配 |
| `app/src/main/java/io/legado/app/help/book/text/TxtBlockOffsets.kt` | done | 新增纯逻辑：块内字符下标 → 绝对字节偏移；标题剥离与「标题落在正文中间」检测 |
| `app/src/test/java/io/legado/app/help/book/text/TxtBlockOffsetsTest.kt` | done | 多块偏移回归、重复查询幂等、标题只剥离开头 |

## 隐私门禁与构建脚本

| 文件 | 状态 | 原因 |
|---|---|---|
| `.gitleaks.toml` | done | secret 扫描规则与 debug keystore/脚本允许项 |
| `.githooks/pre-commit` | done | 暂存区门禁 |
| `.githooks/commit-msg` | done | 提交信息门禁 |
| `.githooks/pre-merge-commit` | done | 合并提交门禁 |
| `.githooks/pre-push` | done | 远端可见性 + 推送范围门禁 |
| `scripts/privacy-gate.ps1` | done | PowerShell 5.1 兼容门禁 |
| `scripts/privacy-gate.sh` | done | POSIX 门禁 |
| `scripts/privacy-gate-selftest.ps1` | done | PowerShell fixture 自检 |
| `scripts/privacy-gate-selftest.sh` | done | POSIX fixture 自检 |
| `scripts/privacy-gate-allow-list.txt` | done | 路径级、精确字符串白名单 |
| `scripts/privacy-gate-deny-list.example.txt` | done | 本地 deny-list 模板 |
| `scripts/install-agent-profile.ps1` | done | hooks + deny-list + AGENTS 检查 |
| `scripts/check-remote-visibility.ps1` | done | pre-push fail-closed 私有可见性检查 |
| `scripts/check-env.ps1` | done | JDK/SDK/同盘/历史检查 |
| `scripts/check-identity.ps1` | done | 身份不变量 |
| `scripts/check-feature-map.ps1` | done | Gherkin 到测试映射 |
| `scripts/check-divergence.ps1` | done | 检查改动是否登记 |
| `scripts/build-install.ps1` | done | Windows 构建 + ABI 安装 + 回读校验 |
| `scripts/build-install.sh` | done | POSIX 对应脚本 |
| `scripts/check-apk-identity.ps1` | done | APK 包名/版本/标签/签名检查 |
| `scripts/check-apk-install.ps1` | done | 降级/split/universal 混装检查 |
| `scripts/write-version-stamp.ps1` | done | 生成发版版本戳 |
| `scripts/build-apk.ps1` | done | release 矩阵构建、清空 18PlusList、产物校验与 dist 归档 |
| `scripts/release-gate.ps1` | done | 发版门禁（快速 / `-Full`） |
| `scripts/install-apk.ps1` | done | 按设备 ABI 选择并安装 dist APK |
| `scripts/sync-upstream-public.ps1` | done | 一次性把上游 refs 原样镜像到空的公开库；不推送本地分支或 tag |
| `localplus-version.properties` | done | 发版版本戳（公开库 squash 后的权威版本源） |

## 测试

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/test/java/io/legado/app/localplus/LocalPlusIdentityTest.kt` | done | 身份/端口/目录/渠道/scheme |
| `app/src/test/java/io/legado/app/localplus/BuildInfoTest.kt` | done | build-info 解析与隐私校验 |
| `app/src/test/java/io/legado/app/localplus/UpdatePolicyTest.kt` | done | 上游更新禁用 |
| `app/src/test/java/io/legado/app/help/update/AppUpdateLocalPlusTest.kt` | done | 公开库常量、产品/ABI 选包与清单解析 |
| `app/src/test/java/io/legado/app/localplus/FirebasePolicyTest.kt` | done | Firebase 默认禁用 |
| `app/src/test/java/io/legado/app/data/repository/OtherSettingsMappingTest.kt` | done | Local+ 默认值回归 |
| `app/src/test/java/io/legado/app/data/repository/BackupSettingsMappingTest.kt` | done | WebDAV 默认目录回归 |
| `app/src/androidTest/java/io/legado/app/ExampleInstrumentedTest.kt` | done | 动态 provider authority 与有效路径 |
| `app/src/androidTest/java/io/legado/app/UpdateTest.kt` | done | 删除实时访问上游 Release 的测试 |

## CI

| 文件 | 状态 | 原因 |
|---|---|---|
| `.github/workflows/privacy.yml` | done | sh + pwsh + gitleaks，PR 阻断 |
| `.github/workflows/identity.yml` | done | 身份、BDD 映射、whitespace |
| `.github/workflows/upstream-sync.yml` | done | 每周合并报告/冲突 issue/draft PR |
| `.github/workflows/verify.yml` | done | full history、coverage 门槛 |
| `.github/actions/prepare-ui-forks/action.yml` | done | 安装 36.1/37.2 |
| `.github/workflows/autoupdatefork.yml` | done | repository 守卫，禁止 fork 中合并 gedoor/legado |
| `.github/workflows/auto-release.yml` | done | 所有 job 加 repository 守卫 |
| `.github/workflows/docs.yml` | done | 禁止私有文档部署 |
| `.github/workflows/web.yml` | done | 禁止 fork 自动提交 web 构建 |
| `.github/workflows/build-apk-for-user.yml` | done | repository 守卫 |
| `.github/workflows/release.yml` | done | repository + actor 守卫 |
| `.github/workflows/localplus-release.yml` | done | 私有 squash-release 自动 tag/构建/私有 Release |
| `.github/workflows/retrace-log.yml` | done | 禁止 fork 使用上游 mapping/日志流程 |

## 有意保持不变的实现

- `app/src/main/java/io/legado/app/help/storage/Backup.kt`：本地备份已在应用私有目录，application ID 改变后自然隔离；
- `RuleSubScreen.kt`：继续生成 `legado://`，保持上游生态兼容；
- `OnLineImportActivity` / `OnLineImportViewModel`：导入解析逻辑不变；
- 阅读、书源、RSS、TTS、Web Ktor 服务、Room schema、业务 Gateway 均未改；
- 既有 `firebaseEnable` / update 设置字段保留用于备份兼容，但默认关闭且运行策略硬禁用；
- 上游历史中的 Firebase 配置与 JKS 不从 Git 历史删除；私有仓库阶段保留完整历史，公开前再决定是否整理历史。

## 本地 TXT 智能分章（Local+）

纯端侧、零网络、零模型。新算法位于 `io.legado.app.localplus.toc`，上游文件只保留窄集成点。目录规则通过 `Book.ReadConfig.tocRuleOrigin` 区分为用户规则、智能规则和旧规则库兜底规则；自动规则可在文件更新后重判，用户规则永不被静默覆盖。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/localplus/toc/` | done | 稀疏采样、序号解析、模板归纳、5 维评分、ToC 反查、检测与超长章重切（新增） |
| `app/src/main/java/io/legado/app/localplus/toc/ChapterOrdinal.kt` | done | 章节序号解析 |
| `app/src/main/java/io/legado/app/localplus/toc/ChapterTemplateInducer.kt` | done | 标题模板归纳 |
| `app/src/main/java/io/legado/app/localplus/toc/TxtTocBookDetector.kt` | done | Book/文件层桥接与稀疏采样入口 |
| `app/src/main/java/io/legado/app/localplus/toc/TxtTocDetector.kt` | done | 目录检测主流程 |
| `app/src/main/java/io/legado/app/localplus/toc/TxtTocLineFilter.kt` | done | 候选行过滤 |
| `app/src/main/java/io/legado/app/localplus/toc/TxtTocModels.kt` | done | 检测模型 |
| `app/src/main/java/io/legado/app/localplus/toc/TxtTocRuleOrigin.kt` | done | 目录规则来源（USER/SMART/LEGACY）与 Book 扩展 |
| `app/src/main/java/io/legado/app/localplus/toc/TxtTocSampler.kt` | done | 稀疏窗口采样 |
| `app/src/main/java/io/legado/app/localplus/toc/TxtTocScorer.kt` | done | 5 维评分 |
| `app/src/main/java/io/legado/app/localplus/toc/TxtTocSubSplitter.kt` | done | 超长章二次切分 |
| `app/src/test/java/io/legado/app/data/repository/ReadSettingsMappingTest.kt` | done | 智能分章开关映射测试 |
| `app/src/test/java/io/legado/app/localplus/toc/ChapterOrdinalTest.kt` | done | 序号解析测试 |
| `app/src/test/java/io/legado/app/localplus/toc/ChapterTemplateInducerTest.kt` | done | 模板归纳测试 |
| `app/src/test/java/io/legado/app/localplus/toc/TxtTocDetectorTest.kt` | done | 检测主流程测试 |
| `app/src/test/java/io/legado/app/localplus/toc/TxtTocSamplerTest.kt` | done | 采样测试 |
| `app/src/test/java/io/legado/app/localplus/toc/TxtTocApplyPolicyTest.kt` | done | 用户/自动规则来源与重判策略测试 |
| `app/src/main/java/io/legado/app/model/localBook/TextFile.kt` | done | 接入本地检测；按规则来源决定是否重判；超长章优先按标题重切；派生卷规则内存缓存 |
| `app/src/main/java/io/legado/app/data/entities/Book.kt` | done | `ReadConfig` 新增 `tocRuleOrigin`，记录目录规则来源 |
| `app/src/main/java/io/legado/app/ui/book/toc/TocViewModel.kt` | done | 用户编辑/应用目录规则时标记 `USER` |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookViewModel.kt` | done | 阅读页修改目录规则时标记 `USER` |
| `app/src/main/java/io/legado/app/ui/book/info/BookInfoViewModel.kt` | done | 本地书刷新清空目录规则时同时清空来源 |
| `app/src/main/java/io/legado/app/domain/model/settings/ReadSettings.kt` | done | 新增 `smartTxtTocEnabled` 与 `smartTxtTocReevaluateOnChange`，默认 `true` |
| `app/src/main/java/io/legado/app/data/repository/ReadSettingsRepository.kt` | done | 持久化与 `toReadSettings` / `toGatewayPrefMap` 映射 |
| `app/src/main/java/io/legado/app/constant/PreferKey.kt` | done | 新增开关与重判键 |
| `app/src/main/java/io/legado/app/ui/book/toc/rule/TxtRuleScreen.kt` | done | TXT 目录规则页"本地智能识别"与"文件更新时重新识别"开关 |
| `app/src/main/java/io/legado/app/ui/book/toc/rule/TxtTocRuleContract.kt` | done | 开关 Intent |
| `app/src/main/java/io/legado/app/ui/book/toc/rule/TxtTocRuleViewModel.kt` | done | 读写开关 |
| `app/src/main/java/io/legado/app/ui/book/toc/rule/preview/TxtTocRulePreviewContract.kt` | done | 识别建议 UI 状态与 Intent |
| `app/src/main/java/io/legado/app/ui/book/toc/rule/preview/TxtTocRulePreviewScreen.kt` | done | 识别建议卡片 |
| `app/src/main/java/io/legado/app/ui/book/toc/rule/preview/TxtTocRulePreviewViewModel.kt` | done | 预览页触发本地检测 |
| `app/src/main/res/values/strings.xml` 等 4 个资源文件 | done | 新增可本地化文案 |
| `specs/txt-smart-toc/spec.md` | done | 需求规格与测试映射 |

## 阅读进度行为与底栏布局预设（Local+）

底栏进度条新增「全书进度」刻度（整书估算页码，跨章按章内比例跳转并自动校正），
底栏按钮配置页新增 v1/v2 内置布局预设与用户自建预设。整书页码复用既有
`WholeBookPageIndex`；预设为代码内置 + SharedPreferences 快照，不改 Room schema。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/help/config/ReadBookConfig.kt` | done | 暴露 `wholeBookProgressEnabled`，供整书分页按需启停判定 |
| `app/src/main/java/io/legado/app/model/FullBookPaginator.kt` | done | 全书进度模式也视为需要整书页码估算/分页 |
| `app/src/main/java/io/legado/app/model/ReadBook.kt` | done | 整书页码反查跳转、估算状态刷新回调（500ms 门限） |
| `app/src/main/java/io/legado/app/ui/book/read/BottomBarPreset.kt` | done | 章节箭头位置、内置 v1/v2、用户预设存盘编解码与匹配（新增） |
| `app/src/main/java/io/legado/app/ui/book/read/ReadSeekDelegate.kt` | done | 三种进度行为刻度、全书页码提交、估算需求切换（新增） |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookContract.kt` | done | `ReadSeekUiState.seekEstimated`、菜单配置的箭头/预设、新 intent |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookMenuBar.kt` | done | 把箭头位置与预设传入界面设置页 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookMenuBarBottom.kt` | done | 全书进度读数与提交；v2 箭头移到按钮行两端 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookMenuBarTool.kt` | done | `bottom` 预设下抑制网格里重复的上一章/下一章 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookScreen.kt` | done | 底栏按钮配置页传入箭头位置与预设 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookViewModel.kt` | done | 进度条定位域接进 delegate；行为切换时启停整书估算 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadButtonConfigDelegate.kt` | done | 章节箭头位置与用户预设池的读写；空配置默认项与 v1 对齐 |
| `app/src/main/java/io/legado/app/ui/book/read/pageestimate/WholeBookPageCoordinator.kt` | done | 整书页码反查并补齐章节正文长度 |
| `app/src/main/java/io/legado/app/ui/book/read/pageestimate/WholeBookPageIndex.kt` | done | `locate` 二分反查与 `WholeBookPageLocation` |
| `app/src/main/java/io/legado/app/ui/book/read/sheet/BottomBarConfigSheet.kt` | done | 预设 chips、新建/重命名/覆盖/删除与草稿联动（新增） |
| `app/src/main/java/io/legado/app/ui/book/read/sheet/FloatingBarIconConfigSheet.kt` | done | 移除旧底栏入口，导出共用的条目构建 |
| `app/src/main/java/io/legado/app/ui/book/read/sheet/ReadStyleSheet.kt` | done | 透传箭头位置与预设 |
| `app/src/main/java/io/legado/app/ui/book/read/sheet/SystemMenuPage.kt` | done | 系统设置页复用新的底栏配置页 |
| `app/src/main/java/io/legado/app/ui/book/read/sheet/ToolButtonConfigSheet.kt` | done | 新参数入口 |
| `app/src/main/java/io/legado/app/ui/widget/components/ReorderableConfigList.kt` | done | 可选 `onEntriesChanged`，预设实时拿到当前草稿 |
| `app/src/main/res/values/strings.xml` | done | 全书进度、预设与无障碍文案 |
| `app/src/main/res/values-zh-rCN/strings.xml` | done | 同上，简体 |
| `app/src/main/res/values-zh-rTW/strings.xml` | done | 同上，繁中 |
| `app/src/main/res/values-zh-rHK/strings.xml` | done | 同上，港繁 |
| `app/src/main/res/values/arrays.xml` | done | 进度条行为下拉新增「全书进度」 |
| `app/src/main/res/values/array_values.xml` | done | 新增 `book` 值 |
| `app/src/main/res/values-zh-rTW/arrays.xml` | done | 繁中下拉项 |
| `app/src/test/java/io/legado/app/ui/book/read/BottomBarPresetTest.kt` | done | 预设匹配/归一/往返/损坏数据（新增） |
| `app/src/test/java/io/legado/app/ui/book/read/pageestimate/WholeBookPageIndexTest.kt` | done | 整书页码反查边界 |
| `app/src/test/java/io/legado/app/ui/book/read/ReadBookDomainSplitBoundaryTest.kt` | done | seek 字段与行数棘轮；新增进度条定位域 |
| `docs/guide/reading.md` | done | 进度条行为与底栏预设的用户说明 |

## 随机跳转与全书进度区间（Local+）

底栏共享按钮池新增「本书随机」「书架随机」：按章节字数加权抽章、再抽章内字符位置；
书架随机只取公开分组的文本类书籍，跨书通过带章节落点的阅读路由打开。全书进度条在
估算章内按 ±5%（最多 30 页）的章内区间随机落点，并修正同章跳转误用估算页下标的问题。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/help/book/ChapterLengths.kt` | done | 共享 `wordCount` 解析与本地章节字节跨度（新增） |
| `app/src/main/java/io/legado/app/ui/book/read/RandomReadingTargetPicker.kt` | done | 章节加权抽章与章内随机位置（新增） |
| `app/src/main/java/io/legado/app/ui/book/read/ReadRandomDelegate.kt` | done | 本书/书架随机取数、取消旧任务与跨书 effect（新增） |
| `app/src/main/java/io/legado/app/data/dao/BookDao.kt` | done | 公开分组文本类书架书查询，排除非书架/图片/音视频 |
| `app/src/main/java/io/legado/app/data/repository/BookRepository.kt` | done | 可随机书架书查询并过滤 PDF/本地漫画 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookController.kt` | done | 随机书架 effect 由路由层处理，controller 显式忽略 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookLoadDelegate.kt` | done | 显式章节落点跳过云端进度同步 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookRouteScreen.kt` | done | 处理 `OpenBookAt` 并回调导航宿主 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadMenuActionDefs.kt` | done | 注册两个随机按钮及适用范围 |
| `app/src/main/java/io/legado/app/ui/book/read/pageestimate/WholeBookPageCoordinator.kt` | done | 暴露整书页码可跳区间 |
| `app/src/main/java/io/legado/app/ui/main/MainActivity.kt` | done | 进程恢复时保留阅读路由的章节落点 |
| `app/src/main/java/io/legado/app/ui/main/MainNavGraph.kt` | done | 路由章节参数接入 `ReadBookInitRequest` 与随机书架回调 |
| `app/src/main/java/io/legado/app/ui/main/MainNavKey.kt` | done | `MainRouteReadBook` 增加显式章节/字符位置 |
| `app/src/test/java/io/legado/app/help/book/ChapterLengthsTest.kt` | done | 字数解析与字节跨度边界（新增） |
| `app/src/test/java/io/legado/app/ui/book/read/RandomReadingTargetPickerTest.kt` | done | 卷名/锁定章过滤、加权抽章与位置边界（新增） |
| `docs/guide/reading.md` | done | 随机按钮与全书进度区间的用户说明 |

## 底栏预设 v3 / 默认行为 / 本地书库信息密度（Local+）

v2 的章节箭头从按钮行两端改到目录按钮两侧；新增 v3 默认预设。v3 再精简一版：
设置按钮停靠到进度条右侧，腾出的位置给「本书随机 / 书架随机」，移出书架与彻底删除
合并成一个选择框。新配置默认翻页无动画、不启用悬浮底栏。本地书库列表/网格重排为
「进度独立一行 + 固定信息条」的卡片，more 菜单补齐布局设置与日志。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/ui/book/read/BottomBarPreset.kt` | done | `Bottom` 改 `Catalog`（兼容旧 `bottom` 存值）；新增 v3 与独立按钮集；默认改为 v3 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookMenuBarBottom.kt` | done | 目录两侧三连组原子排版 + 按屏宽自适应每行容量 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookMenuBarTool.kt` | done | 目录前后注入箭头；箭头不显示文字标签 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookContract.kt` | done | v3 按钮 id、管理意图与确认弹窗、默认悬浮底栏关闭 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadMenuActionDefs.kt` | done | 注册移出书架/彻底删除按钮；新增合并的 `book_manage` |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookShelfActionsDelegate.kt` | done | 删除/缓存清理/确认/退出域；合并按钮的选择框入口 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookViewModel.kt` | done | 接线 delegate 与四个意图分支、进度槽参数 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookScreen.kt` | done | 两个管理动作的确认弹窗；合并管理选择框 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadButtonConfigDelegate.kt` | done | 拆分浮动图标行与底栏默认按钮集；空配置默认 v3 |
| `app/src/main/java/io/legado/app/ui/book/read/sheet/BottomBarConfigSheet.kt` | done | 箭头提示改为目录两侧 |
| `app/src/main/java/io/legado/app/ui/main/bookshelf/BookshelfConfigSheet.kt` | done | 本地书库模式，隐藏不生效的设置项 |
| `app/src/main/java/io/legado/app/ui/main/bookshelf/BookshelfScreen.kt` | done | 本地标签透传布局页模式；more 菜单打开布局/日志 |
| `app/src/main/java/io/legado/app/di/appModule.kt` | done | 注入 `DeleteBooksUseCase` |
| `app/src/main/java/io/legado/app/help/config/ReadBookConfig.kt` | done | 新配置默认翻页无动画 |
| `app/src/main/java/io/legado/app/domain/model/settings/ReadSettings.kt` | done | 悬浮底栏默认关闭 |
| `app/src/main/java/io/legado/app/data/repository/ReadSettingsRepository.kt` | done | 兼容读取默认值同步关闭 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfModels.kt` | done | 条目增加可读源根与目录汇总大小 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfSaf.kt` | done | `content://` 根目录转可读路径 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfRepository.kt` | done | 填充源根与汇总大小 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfViewModel.kt` | done | 源 tile 填充可读源根 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfContent.kt` | done | 列表元信息行与网格文件信息卡；v3 重排为书卡（排版封面 + 固定信息条） |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfDisplay.kt` | done | 路径中间省略与紧凑日期纯函数（新增） |
| `app/src/main/java/io/legado/app/ui/main/bookshelf/BookItem.kt` | done | `BookshelfGridItem.title` 可空，本地书库卡片自带书名 |
| `app/src/main/java/io/legado/app/ui/book/read/sheet/ToolButtonConfigSheet.kt` | done | 透传进度条右侧按钮配置 |
| `app/src/main/java/io/legado/app/ui/book/read/sheet/SystemMenuPage.kt` | done | 同上 |
| `app/src/main/java/io/legado/app/ui/book/read/sheet/ReadStyleSheet.kt` | done | 同上 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookMenuBar.kt` | done | 同上 |
| `app/src/main/java/io/legado/app/ui/book/read/sheet/BottomBarConfigSheet.kt` | done | 箭头提示改为目录两侧；新增「进度条右侧」开关 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfMenu.kt` | done | 新增布局设置与日志入口 |
| `app/src/main/res/values/strings.xml` | done | v2/v3、管理按钮、进度条右侧与合并选择框文案 |
| `app/src/main/res/values-zh-rCN/strings.xml` | done | 同上，简体 |
| `app/src/main/res/values-zh-rTW/strings.xml` | done | 同上，繁中 |
| `app/src/main/res/values-zh-rHK/strings.xml` | done | 同上，港繁 |
| `app/src/test/java/io/legado/app/ui/book/read/BottomBarButtonLayoutTest.kt` | done | 三连组不可拆分与自适应分页（新增） |
| `app/src/test/java/io/legado/app/localplus/localshelf/LocalShelfDisplayTest.kt` | done | 路径中间省略与紧凑日期（新增） |
| `app/src/test/java/io/legado/app/localplus/localshelf/data/LocalShelfSafTest.kt` | done | 可读路径纯函数（新增） |
| `features/local-shelf.feature` / `features/README.md` | done | 本地书库信息密度与 more 菜单场景 |
| `docs/guide/reading.md` | done | v2/v3、默认行为与本地书库说明 |

## 审计修复：隐私门禁、构建身份与本地书库数据正确性（2026-11-30）

| 文件 | 状态 | 原因 |
|---|---|---|
| `scripts/privacy-gate.sh` | done | 签名口令/applicationId/suffix/host hash 改为逐匹配判断，修复同一文本块合法值掩盖违规值的 fail-open |
| `scripts/privacy-gate-selftest.sh` | done | 增加合法值 + 违规值混排 fixture |
| `scripts/privacy-gate-selftest.ps1` | done | 同步混排 fixture |
| `app/localplus.gradle` | done | debug 使用当前 commit count / HEAD SHA；release/noR8 继续使用版本戳 |
| `app/src/main/java/io/legado/app/localplus/BuildInfo.kt` | done | 新增脱敏的 fallback 展示，避免 build-info 校验失败时输出原始 BuildConfig 值 |
| `app/src/main/java/io/legado/app/ui/about/AboutViewModel.kt` | done | 使用脱敏 fallback |
| `docs/apk-release.md` | done | 说明 debug 与 release 的版本来源差异 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalScanPlanner.kt` | done | 失效行不再参与改名配对，避免新文件继承旧 bookUrl/进度 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalSortKey.kt` | done | ≥10 位数字段使用长度前缀，修复自然排序翻转 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfScanner.kt` | done | 取消代次防止已出队请求重启；续扫刷新祖先聚合；改名先 rebind 再写索引并在事务失败时回滚 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfRepository.kt` | done | count/page 同事务；relink 先 rebind 后删除目标重复行 |
| `app/src/test/java/io/legado/app/localplus/BuildInfoTest.kt` | done | 覆盖 fallback 脱敏 |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalScanPlannerTest.kt` | done | 覆盖失效行不复用身份 |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalSortKeyTest.kt` | done | 覆盖 10/11 位数字排序 |
| `app/src/test/java/io/legado/app/localplus/localshelf/data/LocalShelfScannerLazySyncTest.kt` | done | 覆盖改名迁移 Book 主键 |

## 审计修复：本地书库交互与可恢复性（WP3，2026-11-30）

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfPickerTarget.kt` | done | 新增选择器回调决策纯函数；取消时丢弃挂起重定位意图 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfActionGate.kt` | done | 新增按 sourceId:path 的 in-flight 门闩，重复「加入书架」只执行一次 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfTabHost.kt` | done | 选择器意图先消费再判断 uri；recursive/pendingRelinkId 使用 rememberSaveable；不再收集 OpenBook effect |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfContract.kt` | done | 删除 OpenBook effect，改为 @Stable pendingOpenBook 状态 + AcknowledgeOpenBook；新增状态转换扩展 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfViewModel.kt` | done | 打开动作写 pendingOpenBook；加入书架加防重入门闩 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfRepository.kt` | done | openEntry/openMangaDirectory 命中已物化 Book 时直接复用，避免重建目录丢进度 |
| `app/src/main/java/io/legado/app/ui/main/bookshelf/BookshelfSearchHandoff.kt` | done | 新增普通书架搜索与本地标签之间的暂存/恢复纯函数 |
| `app/src/main/java/io/legado/app/ui/main/bookshelf/BookshelfViewModel.kt` | done | changeGroup 接入搜索暂存/恢复 |
| `app/src/main/java/io/legado/app/ui/main/bookshelf/BookshelfScreen.kt` | done | 在 pager 外层消费 pendingOpenBook 并回执，避免页面销毁丢导航 |
| `app/src/main/java/io/legado/app/ui/main/bookshelf/BookshelfCoverPreloader.kt` | done | 虚拟本地分组不参与首屏封面预热 |
| `app/src/main/res/values-zh-rTW/strings.xml` | done | 补齐 118 条本地书库文案（繁体） |
| `app/src/main/res/values-zh-rHK/strings.xml` | done | 补齐 118 条本地书库文案（港繁） |
| `scripts/check-localplus-strings.ps1` | done | 新增本地书库四语言 key 集合校验 |
| `app/src/test/java/io/legado/app/localplus/localshelf/LocalShelfPickerTargetTest.kt` | done | 覆盖取消重定位、正常添加、有挂起时重定位 |
| `app/src/test/java/io/legado/app/localplus/localshelf/LocalShelfActionGateTest.kt` | done | 覆盖同键只跑一次、不同键互不阻塞 |
| `app/src/test/java/io/legado/app/localplus/localshelf/LocalShelfOpenStateTest.kt` | done | 覆盖 pendingOpenBook 保留、确认清空、重复打开覆盖 |
| `app/src/test/java/io/legado/app/localplus/localshelf/data/LocalShelfMaterializedBookTest.kt` | done | 覆盖已物化 Book 复用条件 |
| `app/src/test/java/io/legado/app/ui/main/bookshelf/BookshelfSearchHandoffTest.kt` | done | 覆盖进入/离开本地标签的搜索恢复 |
| `app/src/test/java/io/legado/app/ui/main/bookshelf/BookshelfCoverPreloadTest.kt` | done | 覆盖虚拟本地分组不预热 |
| `features/local-shelf.feature` | done | 增加取消选择器、重复打开、pending 打开、防重入、搜索恢复、预热与文案场景 |
| `features/README.md` | done | 同步 WP3 场景映射 |

## 审计修复：TXT 探测、编码与智能分章（WP4，2026-11-30）

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/help/book/text/TxtLineBreak.kt` | done | 新增 `lineBreakLength`，调用方按代码单元推进换行 |
| `app/src/main/java/io/legado/app/localplus/toc/TxtTocSampler.kt` | done | 窗口起点按 charset 代码单元对齐；UTF-16 换行按完整代码单元定位 |
| `app/src/main/java/io/legado/app/localplus/toc/TxtTocApplyPolicy.kt` | done | 新增目录规则应用决策：任何非空 tocUrl 都不被自动覆盖 |
| `app/src/main/java/io/legado/app/model/localBook/TextFile.kt` | done | 智能识别只在 tocUrl 为空时应用；BOM 读满 3 字节；UNKNOWN 文本按不可读拒绝 |
| `app/src/main/java/io/legado/app/model/localBook/LocalBook.kt` | done | 导入时 UNKNOWN 与 BINARY 一样拒绝 |
| `app/src/main/java/io/legado/app/help/book/text/TextFileProbe.kt` | done | BOM 不再免检；UTF-16 用字符熵/控制字符校验；UNKNOWN 提供统一拒绝判定 |
| `app/src/main/java/io/legado/app/help/book/text/TxtBom.kt` | done | 新增短读安全的 UTF-8 BOM 前缀读取 |
| `app/src/main/java/io/legado/app/ui/association/FileAssociationActivity.kt` | done | 私有书库同名导入追加序号，不再覆盖已有文件 |
| `app/src/main/java/io/legado/app/utils/UriExtensions.kt` | done | content Uri 读取改为 `InputStream.readBytes()`，不再依赖 available() |
| `app/src/test/java/io/legado/app/localplus/toc/TxtTocSamplerTest.kt` | done | 覆盖 UTF-16LE/BE 窗口对齐 |
| `app/src/test/java/io/legado/app/localplus/toc/TxtTocApplyPolicyTest.kt` | done | 覆盖用户规则保留、空白规则自动应用/回退 |
| `app/src/test/java/io/legado/app/help/book/text/TxtLineBreakTest.kt` | done | 覆盖换行代码单元长度 |
| `app/src/test/java/io/legado/app/help/book/text/TxtBomTest.kt` | done | 覆盖 1 字节短读的 BOM 读取 |
| `app/src/test/java/io/legado/app/help/book/text/TextFileProbeTest.kt` | done | 覆盖 BOM+随机/控制字符、无 BOM UTF-16 ASCII、UNKNOWN 拒绝 |
| `app/src/test/java/io/legado/app/ui/association/FileAssociationUniqueNameTest.kt` | done | 覆盖同名导入序号与隐藏文件名 |
| `specs/txt-smart-toc/spec.md` | done | REQ-6/AC-6 与非功能条款改为“不覆盖非空 tocUrl” |
| `features/txt-smart-toc.feature` | done | 新增 UTF-16、规则保留、BOM/二进制、短读与同名导入场景 |
| `features/README.md` | done | 同步 WP4 场景映射 |

## 审计修复：阅读器落点、朗读与底栏（WP5，2026-11-30）

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/model/ReadLandingGate.kt` | done | 新增落点 token 消费纯函数 |
| `app/src/main/java/io/legado/app/model/ReadBook.kt` | done | 记录已消费的落点 token，同一路由重入不再拉回旧位置 |
| `app/src/main/java/io/legado/app/ui/main/MainNavKey.kt` | done | 阅读路由增加 `landingToken` |
| `app/src/main/java/io/legado/app/ui/main/MainNavGraph.kt` | done | 随机跳转生成 token 并传入开书请求 |
| `app/src/main/java/io/legado/app/ui/main/MainActivity.kt` | done | 进程恢复不再还原 chapterIndex/chapterPos 落点 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookContract.kt` | done | `ReadBookInitRequest` 增加 `landingToken` |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookLoadDelegate.kt` | done | 只有 token 未消费时才应用显式落点 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookShelfActionsDelegate.kt` | done | 删除/移出前按保存的 bookUrl 停止朗读；合并管理确认加防重入门闩 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadMenuActionDefs.kt` | done | 共享图标池 `def()` 补 `applicable`，漫画/PDF/音频不再显示本书随机 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadButtonConfigDelegate.kt` | done | 老配置缺 chapter_nav/progress_slot 时补 Inline/空槽，仅全新安装用 v3 |
| `app/src/test/java/io/legado/app/model/ReadLandingGateTest.kt` | done | 覆盖同一 token 只应用一次、新 token 仍应用 |
| `app/src/test/java/io/legado/app/ui/book/read/ReadBookShelfActionsTest.kt` | done | 覆盖删除朗读中的书/删除其他书 |
| `app/src/test/java/io/legado/app/ui/book/read/ReadBookShelfActionGateTest.kt` | done | 覆盖双击确认只执行一次 |
| `app/src/test/java/io/legado/app/ui/book/read/ReadMenuActionDefsTest.kt` | done | 覆盖漫画/PDF/音频/视频不显示本书随机 |
| `app/src/test/java/io/legado/app/ui/book/read/ReadButtonConfigMigrationTest.kt` | done | 覆盖老配置迁移与全新安装 |
| `features/reader-actions.feature` | done | 新增落点、朗读、按钮适用性与迁移场景 |
| `features/README.md` | done | 同步 WP5 场景映射 |

## 随机漫游面板（Local+）

底栏「本书随机 / 书架随机」合并成一个「随机漫游」入口：点开后在阅读页浮出可拖动的半透明浮窗。
浮窗第一行固定显示当前书名、整书进度、当前章页数和章节名，下面 3×3 是动作格；默认顺序为
「本书随机 / 书架随机 / 关闭」「上一个 / 下一个 / 历史」「设置 / 随机范围 / 空」。
「设置」打开浮窗编辑器：点格子换动作，可从精选阅读器动作里添加，关闭和设置必需但可移动，
布局持久化到阅读设置。「随机范围」弹窗和设置里的同一组选项可切换书架 / 全本地 / 并集 /
当前书目录（含子目录或仅本层）。队列只保存随机落点，上一个/下一个在两端溢出循环，
历史列表按队列顺序展示并可直接跳转。浮窗与会话状态放在进程级单例，书架随机清空导航栈后仍然存在；
队列默认保留 100 条（设置 10–300，仅内存），浮窗位置也只在本次运行内记住。
浮窗还支持「浮窗防遮挡」：浮窗无操作达到设定秒数时自动进入防遮挡，
变透明和收缩同时开始、各有独立的效果与时长；收缩可只保留一个随机图标。
「直接防遮」动作跳过计时，立即套用自己的一组终态预设（终态透明度、是否收缩）。
透明度、延迟、效果、时长、自动动作和直接防遮预设都持久化在阅读设置里。
浮窗防遮挡默认忽略系统「动画程序时长缩放」（`MotionDurationScale`），
可在浮窗设置里默认折叠的「已知问题」中查看说明并恢复跟随系统。
收缩后的图标支持长按拖动；拖动期间临时显示为完全不透明，松手后按设置时长淡回。
收缩完成后动作格离开组合，只有图标本身可触摸，图标之外的正文手势不再被浮窗拦截。
老配置里的两个随机按钮在读取时合并成 `random_roam`，用户预设也做同样迁移。

「书架随机」按当前落点的范围取数：普通书架走 `books` 表，本地书库走 `local_shelf.db`
索引（含未打开书，随机命中时用 `ensureBook` 按需物化，再由 gateway 的 `ensureChapters`
补解析目录并落库，否则未打开的书没有章节可随机）；并集按 `bookUrl` 去重，目录范围按
`sourceId + path + recursive` 过滤。范围只在本次进程内有效：进入阅读页时仍按入口来源初始化，
手动切换后跨书漫游保持，进程结束、换书或从另一个入口重新打开时回到入口来源。每个落点记录产生它的
`RandomRoamScope`，遍历历史时恢复该落点的范围；目录范围只对本地书库索引中的书可用。
跨书随机仍会 `clear + Home + 新阅读页`，这是既有导航语义：系统返回键回首页，
「上一个」才是漫游内的回退；已知问题同时写在 `docs/guide/reading.md` 和本地书库说明里。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/feature/reader/core/random/RandomRoamHistory.kt` | done | 随机落点队列、范围字段、两端循环遍历、上限截断 |
| `app/src/main/java/io/legado/app/feature/reader/core/random/RandomRoamScope.kt` | done | 书架 / 本地 / 并集 / 目录范围、选项解析与进程重建编解码 |
| `app/src/main/java/io/legado/app/feature/reader/core/random/RandomRoamPadLayout.kt` | done | 9 格动作布局、必需项修复、持久化编码（新增） |
| `app/src/main/java/io/legado/app/feature/reader/core/random/RandomRoamPadAppearance.kt` | done | 浮窗防遮挡的外观模型、终态解析、范围钳制与容错编解码（新增） |
| `app/src/main/java/io/legado/app/domain/gateway/RandomRoamLocalBookGateway.kt` | done | 本地书库取数、候选计数、目录范围解析与首次随机补目录窄接口 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfRandomRoamGateway.kt` | done | 启用源/目录过滤、随机候选、按需物化与本地目录补解析 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfEntryDao.kt` | done | 随机候选与计数：启用源、BOOK、非 PDF、排除当前书、目录递归/本层过滤 |
| `app/src/main/java/io/legado/app/localplus/localshelf/components/LocalShelfMechanismHelp.kt` | done | 本地书库说明与已知问题文案 |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamSession.kt` | done | 进程级会话：浮窗/设置/范围弹窗状态、队列、范围、布局、浮窗位置、跨书 pendingOpen |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamPanel.kt` | done | 浮窗宿主、设置 Sheet、范围弹窗与归一化位置 |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamPad.kt` | done | 4 行浮窗、信息行、3×3 动作格、拖动把手 |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamPadActions.kt` | done | 内置动作与精选阅读器动作的目录/运行时定义（新增） |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamPadSettings.kt` | done | 浮窗编辑器、可用动作、范围选项与动作选择弹窗（新增） |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamHistorySheet.kt` | done | 随机历史底部列表、当前高亮、清空确认 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadRandomDelegate.kt` | done | 本书/书架/并集/目录随机、范围切换、上一个/下一个循环遍历与历史跳转 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookContract.kt` | done | 范围切换意图、章节分页字段 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadSeekDelegate.kt` | done | 当前章页数写入窄进度流，供浮窗信息行使用 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookRouteScreen.kt` | done | 渲染浮窗/设置/范围、返回键优先级、跨书交接与退出关闭 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookFloatingActionBar.kt` | done | 漫游中隐藏锚点胶囊，避免两个返回入口 |
| `app/src/main/java/io/legado/app/ui/main/MainActivity.kt` | done | 进程重建时用 JSON 编解码恢复范围 |
| `app/src/main/java/io/legado/app/ui/main/MainNavKey.kt` | done | 阅读路由携带可序列化的范围模型 |
| `app/src/main/java/io/legado/app/feature/settings/reading/ReadSetting.kt` | done | 新增随机漫游历史条数设置项 |
| `app/src/main/java/io/legado/app/ui/config/readConfig/ReadConfigContract.kt` | done | 历史条数状态与意图 |
| `app/src/main/java/io/legado/app/ui/config/readConfig/ReadConfigViewModel.kt` | done | 历史条数映射与保存 |
| `app/src/main/java/io/legado/app/ui/config/readConfig/ReadConfigScreen.kt` | done | 历史条数滑杆 |
| `app/src/test/java/io/legado/app/feature/reader/core/random/RandomRoamHistoryTest.kt` | done | 队列追加、两端循环、上限与百分比 |
| `app/src/test/java/io/legado/app/feature/reader/core/random/RandomRoamPadLayoutTest.kt` | done | 默认顺序、必需项修复、持久化编解码、动作移动（新增） |
| `app/src/test/java/io/legado/app/feature/reader/core/random/RandomRoamPadAppearanceTest.kt` | done | 默认/自定义往返、范围钳制与坏值逐项回退（新增） |
| `app/src/test/java/io/legado/app/feature/reader/core/random/RandomRoamScopeCodecTest.kt` | done | 静态/目录范围编解码与选项映射（新增） |
| `app/src/test/java/io/legado/app/localplus/localshelf/data/LocalShelfEntryDaoTest.kt` | done | 随机候选过滤与目录递归/本层查询 |

## 审计修复：发版前 P1（2026-12-03）

发版前静态审计确认的 6 个 P1 行为修复；未新增模块、schema 或公开 API。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookLoadDelegate.kt` | done | 显式落点与 token 门禁共用 `hasExplicitTarget`，Activity 重建不再把位置拉回随机落点 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalScanPlanner.kt` | done | 新增 `effectiveEntryKind`，重扫时保留已识别的 MANGA_DIR |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfScanner.kt` | done | 重扫父目录时不再把已打开漫画目录降级为 DIR |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfRepository.kt` | done | relink 拒绝覆盖已物化目标；彻底删除在 resolve 失败时 fail-closed |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfViewModel.kt` | done | 分页 total 统一使用同一次事务查询得到的 `page.total` |
| `app/src/main/java/io/legado/app/localplus/toc/TxtTocSampler.kt` | done | 首个采样窗口剥离 BOM，恢复带 BOM TXT 的目录页识别 |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalScanPlannerTest.kt` | done | 覆盖 MANGA_DIR 保留 |
| `app/src/test/java/io/legado/app/localplus/toc/TxtTocSamplerTest.kt` | done | 覆盖 UTF-8 BOM 剥离 |

## 上游同步：3.26.33（2026-12-03）

- 上游基线从 `222978c5`（2026-11-24，9068）推进到 `b2a2eec9`（2026-12-03，9090），共 22 个上游提交、252 个文件。
- 在 `localplus/dev1` 上执行 `git merge --no-ff upstream/main`；冲突集中在阅读器落点、书架本地分组、封面占位、DI 与多语言字符串。
- 保留双方能力：随机漫游/落点 token、本地书库、上游立体书架/顶部展示、孤儿缓存恢复、同名书籍隔离等。
- 版本戳沿用新的 `3.26.33-local.<x>.<y>` + `RELEASE_N` 方案；本次合并不改发版戳，正式发版提交再更新。
- UI fork 指针更新为 COUI `cd2481b0f3cf`、Miuix `1254dcf9c641`、Mochi `ee1d9c33fdee`。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/test/java/io/legado/app/data/repository/OrphanCacheRecoveryRepositoryTest.kt` | done | 正则转义被隐私门禁 UNC 规则误判，改为 Kotlin 原生字符串；标题恢复测试依赖 Unix 文件身份，Windows 下跳过（CI 仍为 Ubuntu） |
| `app/src/test/java/io/legado/app/data/repository/BookshelfLocalSortTest.kt` | done | NUL 字节夹具与 Local+ TXT 可读性探测冲突；改为等长 ASCII 文本，保留文件大小断言 |

## 上游同步：3.26.33 增量（2026-12-04）

- 上游 `b2a2eec9` → `936e786d`，新增 3 个提交、43 个文件：漫画缓存原图复用、朗读媒体控件上一句/下一句、书源正文缓存随配色失效。
- 合并无冲突；同时保留分支上新增的隐私门禁与 squash-release CI 提交。
- `app/localplus.gradle` 的 `releaseN -lt 1` 改为 Groovy `<`，修复构建脚本语法错误。

## 审计修复：P1/P2（2026-12-04）

发版前复核确认的行为修复：文件关联导入异常不再被吞、本地书库空目录改为连续两次确认、TXT BOM 探测按编码分流，以及随机漫游范围/压缩包门闩/错误码显示/流读取/字数的低风险修正。未改 Room 主库 schema。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/utils/UriExtensions.kt` | done | `readUri` 只包住打开流，success 回调异常回到调用方；content Uri 优先 `openInputStream` 以保留 `startOffset` |
| `app/src/main/java/io/legado/app/ui/association/FileAssociationViewModel.kt` | done | 压缩包没有可读条目时给出本地化终态，不再永久 loading |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfModels.kt` | done | 源增加 `emptyRootScanSuspect`；目录 scanState 常量 |
| `app/src/main/java/io/legado/app/localplus/localshelf/settings/LocalShelfSourceRepository.kt` | done | 持久化 `emptyRootScanSuspect`，旧 JSON 缺省 false |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalScanPlanner.kt` | done | 空列表决策：权限失效/目录不存在保留；首次空记可疑；连续第二次空确认缺失 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfErrorCode.kt` | done | 新增 `DIR_EMPTY_SUSPECT` |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfErrorText.kt` | done | 新错误码映射到本地化文案 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfScanner.kt` | done | 接入两次空扫确认；父目录重扫保留目录 scanState；根目录可疑状态写源设置 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfContent.kt` | done | 空状态错误码经 `LocalShelfErrorText` 映射 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfViewModel.kt` | done | 压缩包加入书架门闩保持到选择弹层选择/取消；确认提示重复点击只执行一次 |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamSession.kt` | done | 只有漫游交接保留落点范围；换入口重开同一本书接受新范围 |
| `app/src/main/java/io/legado/app/feature/reader/core/random/RandomRoamScope.kt` | done | 新增 `resolveEntryRoamScope` 纯函数供会话与单测共用 |
| `app/src/main/java/io/legado/app/help/book/text/TextFileProbe.kt` | done | BOM 文本按编码分流；UTF-8/UTF-32 不再套 UTF-16 多样性启发式；控制字符检查 |
| `app/src/main/java/io/legado/app/model/localBook/TextFile.kt` | done | 目录读取循环读满；超长章拆分只补计未计入的块内前缀，避免字数重复 |
| `app/src/main/res/values/strings.xml` 等 4 个资源文件 | done | 新增归档无可读条目与空目录可疑文案 |
| `app/src/test/java/io/legado/app/localplus/localshelf/LocalShelfScanPolicyTest.kt` | done | 覆盖首次空/第二次空/权限失效/目录不存在 |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalShelfErrorTextTest.kt` | done | 覆盖新错误码 |
| `app/src/test/java/io/legado/app/help/book/text/TextFileProbeTest.kt` | done | 覆盖 UTF-8 BOM 高多样性文本 |
| `app/src/test/java/io/legado/app/feature/reader/core/random/RandomRoamHistoryTest.kt` | done | 覆盖入口范围替换与漫游交接保留 |
| `specs/local-shelf/spec.md` | done | 空目录两次确认与验收标准 |
| `features/local-shelf.feature` / `features/README.md` | done | 新增空目录两次确认场景与测试映射 |

## 审计修复：删除同步与漫游会话（2026-12-04）

补齐删除路径的本地书库索引同步：Book Info/Web API 不再绕过 gateway；漫画压缩包/漫画目录的 `bookUrl` 就是源文件时，彻底删除会移除索引行而不是留下幽灵条目；重进本地书库会刷新源计数；阅读器删除文案区分“本地书库书”和普通本地书。随机漫游会话在阅读页销毁时清空手动范围，目录范围解析使用独立任务，避免被紧接着的随机点击取消。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/domain/model/DeletableBook.kt` | done | 增加 `sourceIsBookUrl`，区分源文件型漫画/目录 |
| `app/src/main/java/io/legado/app/data/repository/BookDomainRepositoryImpl.kt` | done | 从 `Book.isLocalManga` 填充 `sourceIsBookUrl` |
| `app/src/main/java/io/legado/app/domain/gateway/LocalShelfBookIndexGateway.kt` | done | 同步契约增加 `sourceIsBookUrl` |
| `app/src/main/java/io/legado/app/domain/usecase/DeleteBooksUseCase.kt` | done | 传递源文件标志；索引同步 best-effort，避免 Book 已删却报失败 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfBookIndexRepository.kt` | done | 源文件型条目彻底删除索引行；普通压缩包解压书只清 `bookUrl` |
| `app/src/main/java/io/legado/app/ui/book/info/BookInfoViewModel.kt` | done | Book Info 删除后同步本地书库索引 |
| `app/src/main/java/io/legado/app/api/controller/BookController.kt` | done | Web API 删除后同步本地书库索引 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfViewModel.kt` | done | 重进本地书库刷新源计数，空状态提示不再使用旧计数 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookContract.kt` | done | `ConfirmDeleteBook` 携带 `fromLocalShelf` |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookScreen.kt` | done | 删除/管理文案按本地书库来源选择 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookShelfActionsDelegate.kt` | done | 删除前异步解析本地书库来源 |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamSession.kt` | done | 阅读页销毁时清空手动范围/入口状态，避免跨会话泄漏 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadRandomDelegate.kt` | done | 目录范围解析使用独立 job，不被随机跳转取消 |
| `app/src/main/res/values/strings.xml` 等 4 个资源文件 | done | 普通本地书删除文案不再承诺更新本地书库 |
| `app/src/test/java/io/legado/app/data/repository/ReadSettingsMappingTest.kt` | done | 补齐 `randomRoamPadSlots` 映射与 124 字段断言 |
| `app/src/test/java/io/legado/app/localplus/localshelf/data/LocalShelfBookIndexRepositoryTest.kt` | done | 覆盖漫画压缩包/漫画目录彻底删除与普通压缩包保留 |

## 本地书库删除同步（2026-12-04）

阅读页「移出书架 / 彻底删除」原先只删 `Book` 与阅读进度，本地书库索引会留下旧 `bookUrl`；
彻底删除后返回本地书库也不会重新查询。本次通过窄网关把删除结果同步到 `local_shelf.db`，
并让本地书库在宿主重新进入组合时保留分页刷新。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/domain/gateway/LocalShelfBookIndexGateway.kt` | done | 新增删除/移出书架后的本地书库索引同步契约 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfBookIndexRepository.kt` | done | 按 `bookUrl` 反向查找索引：单文件删行，压缩包/漫画目录退回未打开 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfEntryDao.kt` | done | 新增 `findByBookUrl` |
| `app/src/main/java/io/legado/app/domain/usecase/DeleteBooksUseCase.kt` | done | 删除/移出书架成功后调用索引网关 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookShelfActionsDelegate.kt` | done | 弹窗和 toast 区分是否来自本地书库 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookViewModel.kt` | done | 注入索引网关并转发 `fromLocalShelf` |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookContract.kt` | done | `ConfirmRemoveFromShelf` / `BookManage` 携带本地书库标记 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookScreen.kt` | done | 按来源选择移出书架文案并回传标记 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfViewModel.kt` | done | 宿主重新进入组合时保留分页刷新 |
| `app/src/main/java/io/legado/app/di/appModule.kt` | done | 注册索引网关并注入阅读器 |
| `app/src/main/res/values/strings.xml` 等 4 个资源文件 | done | 新增本地书库移出/删除提示文案 |
| `app/src/test/java/io/legado/app/localplus/localshelf/data/LocalShelfBookIndexRepositoryTest.kt` | done | 覆盖单文件删行、压缩包退回未打开、移出书架只清 bookUrl |

## 审计修复：随机漫游去重、目录范围与删除硬化（2026-12-04）

组合范围「本地 + 书架」原先用两个池的原始数量加权，已上架的本地书会被算两次。现在本地候选查询接受书架 `bookUrl` 排除集合（小集合走 SQL `NOT IN`，大集合按参数预算分块或降级为多次随机取样），计数用“总数 − 已上架命中数”得到仅本地数量，选池与最终抽取都只使用去重后的池。目录范围选项改为使用异步解析出的当前书目录（`sourceId/path`）判断可用性和选中态，文件选择器/WebDAV/压缩包提取等无索引本地书不再显示可选项；跨目录漫游后也不会把父目录误标为“当前书目录”。`RandomRoamSession` 的手动范围、入口切换、交接、退出清理和布局热更新补了会话级测试。删除路径的本地书库索引异常改为记录日志并返回失败码，不再冒出协程；`local_entries.bookUrl` 增加索引并提升本地索引库版本（可重建缓存，主库 schema 不变）。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/domain/gateway/RandomRoamLocalBookGateway.kt` | done | 候选/计数增加 `excludeBookUrls`，支持组合范围按 `bookUrl` 去重 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfEntryDao.kt` | done | 随机候选支持排除集合；新增按 `bookUrl` 分块计数；空集合使用哨兵避免 `NOT IN` 恒假 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfRandomRoamGateway.kt` | done | 小集合走 SQL 排除，大集合分块计数/多次抽样；目录范围解析保持窄接口 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadRandomDelegate.kt` | done | 组合范围只按去重后的池加权；目录探测独立 job；抽出纯选池函数 |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamSession.kt` | done | 记录当前书目录与解析状态；设置源抽象为可测试接口；收集布局设置热更新 |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamPadSettings.kt` | done | 目录选项按真实目录判断选中；槽位/可用动作/锁定图标补无障碍语义 |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamPanel.kt` | done | 范围弹窗使用解析出的目录可用性；跳转中禁用关闭/设置 |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamPadActions.kt` | done | busy 时禁用关闭与设置，避免跨书交接强制重开 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookRouteScreen.kt` | done | 跳转中按返回不关闭浮窗，避免被交接重新打开 |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamPad.kt` | done | 信息行只在分页快照属于当前章时显示页码 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookContract.kt` | done | `ReadSeekUiState` 记录分页快照所属章节 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadSeekDelegate.kt` | done | 发布分页快照时带上章节索引 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookViewModel.kt` | done | 开书/换书后异步探测当前书目录 |
| `app/src/main/java/io/legado/app/di/appModule.kt` | done | 注册随机漫游设置源与目录探测依赖 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfEntry.kt` | done | `bookUrl` 增加索引，加速删除回查 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfDatabase.kt` | done | 本地索引库版本 3；仍为可重建缓存，主库不动 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfRepository.kt` | done | 删除/移出/移出书架路径捕获索引异常并返回失败，不冒出协程 |
| `app/src/main/res/values*/strings.xml` | done | 组合空提示与槽位/锁定/添加无障碍文案（4 语言） |
| `app/src/test/java/io/legado/app/ui/book/read/ReadRandomDelegateTest.kt` | done | 组合范围选池边界 |
| `app/src/test/java/io/legado/app/ui/book/read/RandomRoamScopeOptionsTest.kt` | done | 目录范围 selected 需要 sourceId/path/recursive 全匹配 |
| `app/src/test/java/io/legado/app/ui/book/read/RandomRoamSessionTest.kt` | done | 入口/手动范围/交接/退出清理/布局热更新 |
| `app/src/test/java/io/legado/app/localplus/localshelf/data/LocalShelfEntryDaoTest.kt` | done | 排除集合、空集合、计数扣减 |
| `features/reader-actions.feature` / `features/README.md` | done | 新增组合去重、目录选中态、会话清理与交接场景 |

## 扫描/删除协调、页信息回退与恢复兼容（2026-12-05）

扫描写回与删除/移除之间加入进程内索引失效标记：删除前按 `(sourceId, path)` 记录单调时间，`applyPlan` 只丢弃“本次扫描开始后才被删”的 upsert/rename；`missingFiles` / `missingDirs` 仍然生效，后续新扫描时间更晚，重新扫描仍可再次加入。扫描锁没有扩大到删除流程。`LocalBook.deleteBook` 现在返回原文件是否真实删除；`DeleteBooksUseCase` 与 Book Info 在删除失败时跳过本地书库索引同步，保留可重开/重定位入口。浮窗页信息在分页快照缺失或属于上一章时回退到控制器章节页数，不再显示 `0 / 0`。Nav3 route 的 `roamScope` 改为字符串 serializer：旧枚举 `"Bookshelf"` / `"LocalShelf"` 可直接恢复，目录范围复用现有 JSON 编解码。浮窗满格时拒绝通过替换必需动作静默挤掉其他动作；跨书交接 30 秒未消费即丢弃；朗读动作支持长按打开朗读设置。超大排除集合从固定次数随机取样改为按 `id` 分页扫描 + 蓄水池抽样。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfIndexInvalidation.kt` | done | 新增扫描起始时间/删除时间协调器 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfScanner.kt` | done | `applyPlan` 过滤扫描开始后被删的 upsert/rename |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfRepository.kt` | done | 删除文件/移除条目/移出书架/删源前打失效标记 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfBookIndexRepository.kt` | done | 删除/清空 bookUrl 前打失效标记 |
| `app/src/main/java/io/legado/app/model/localBook/LocalBook.kt` | done | `deleteBook` 返回真实原文件删除结果，缓存清理保持 best-effort |
| `app/src/main/java/io/legado/app/domain/gateway/LocalBookGateway.kt` | done | 删除契约返回 `Boolean` |
| `app/src/main/java/io/legado/app/data/repository/LocalBookRepository.kt` | done | 透传原文件删除结果；书籍不存在时视为成功 |
| `app/src/main/java/io/legado/app/domain/usecase/DeleteBooksUseCase.kt` | done | 原文件删除失败时跳过本地书库索引同步 |
| `app/src/main/java/io/legado/app/ui/book/info/BookInfoViewModel.kt` | done | Book Info 删除失败时保留本地书库索引入口 |
| `app/src/main/java/io/legado/app/model/ReadBook.kt` | done | 发布控制器章节页数，供分页快照缺失时回退 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadSeekDelegate.kt` | done | 页信息按 Compose 位置 → 分页快照 → 控制器页数回退 |
| `app/src/main/java/io/legado/app/ui/book/read/ReadBookController.kt` | done | 页数变化后发布并刷新 seek 状态 |
| `app/src/main/java/io/legado/app/feature/reader/core/random/RandomRoamScope.kt` | done | 新增字符串 KSerializer，兼容旧枚举 saved state |
| `app/src/main/java/io/legado/app/ui/main/MainNavKey.kt` | done | `roamScope` 字段使用兼容 serializer |
| `app/src/main/java/io/legado/app/feature/reader/core/random/RandomRoamPadLayout.kt` | done | 满格时拒绝替换必需动作并丢弃其他动作 |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamSession.kt` | done | 跨书交接增加 30 秒过期；移除无消费方的目录书 URL 字段 |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamPad.kt` / `RandomRoamPadActions.kt` | done | 朗读动作长按入口与无障碍标签；清理未用常量 |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamPadSettings.kt` | done | 预览章号与浮窗一致；满格提示；清理未用字符串 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfEntryDao.kt` | done | 新增大排除集合的分页候选查询 |
| `app/src/main/java/io/legado/app/localplus/localshelf/data/LocalShelfRandomRoamGateway.kt` | done | 大排除集合分页扫描 + 蓄水池抽样 |
| `app/src/main/res/values*/strings.xml` | done | 新增朗读长按文案，删除未用随机漫游状态文案（4 语言） |
| `app/src/test/java/io/legado/app/localplus/localshelf/data/LocalShelfIndexInvalidationTest.kt` | done | 时间边界、子树、清源、计划过滤 |
| `app/src/test/java/io/legado/app/domain/usecase/DeleteBooksUseCaseTest.kt` | done | 原文件删除失败保留索引、成功继续同步 |
| `app/src/test/java/io/legado/app/ui/book/read/ReadSeekPageFallbackTest.kt` | done | 快照缺失/过期与控件页数回退 |
| `app/src/test/java/io/legado/app/ui/main/MainRouteReadBookSerializationTest.kt` | done | 旧枚举字符串、目录范围往返、非法值 |
| `app/src/test/java/io/legado/app/localplus/localshelf/data/LocalShelfEntryDaoTest.kt` | done | 大排除集合分页无重复 |
| `features/reader-actions.feature` / `features/README.md` | done | 更新删除失败、页信息回退、恢复兼容与长按朗读场景 |

## 本地书位置提示与同名消歧（Local+，2026-12-10）

同名本地书原先只显示文件名，无法区分来自不同目录的记录。现在书架、本地书库和书架管理页都显示位置提示：
默认每本本地书至少显示父目录，同名冲突时自动加深到能区分的最短路径后缀，存储根
（`storage/emulated/0` 等）会被折叠；提示策略可配置为关闭 / 仅重名 / 总是显示。导入页的「已在书架」
与失效书接回改为按文件位置身份（SAF authority + documentId、规范化路径）判断，不再按文件名；
详情页显示完整路径并可复制。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/help/book/BookLocation.kt` | done | 文件位置身份、路径段解析与同名提示纯逻辑（新增） |
| `app/src/main/java/io/legado/app/data/dao/BookDao.kt` | done | `getBookByFileName` 改为返回全部同名候选 |
| `app/src/main/java/io/legado/app/data/repository/BookImportRepository.kt` | done | 同名歧义不猜；按文件身份接回 |
| `app/src/main/java/io/legado/app/model/localBook/LocalBook.kt` | done | 同一文件的 URI 形态差异按身份复用；失效书逐条判定 |
| `app/src/main/java/io/legado/app/ui/book/import/local/ImportBook.kt` | done | 「已在书架」改由 ViewModel 按位置判定 |
| `app/src/main/java/io/legado/app/ui/book/import/local/ImportBookViewModel.kt` | done | 位置身份判重与接回 |
| `app/src/main/java/io/legado/app/ui/book/info/BookInfoContract.kt` | done | UI 模型携带本地完整路径 |
| `app/src/main/java/io/legado/app/ui/book/info/BookInfoScreen.kt` | done | 详情页显示并可复制路径 |
| `app/src/main/java/io/legado/app/ui/book/info/BookInfoViewModel.kt` | done | 本地书路径字段 |
| `app/src/main/java/io/legado/app/ui/book/manage/BookshelfManageScreen.kt` | done | 管理页位置提示与分词搜索 |
| `app/src/main/java/io/legado/app/ui/book/manage/BookshelfManageScreenViewModel.kt` | done | UI 状态携带位置提示策略 |
| `app/src/main/java/io/legado/app/ui/main/bookshelf/BookItem.kt` | done | 封面标签与副标题显示位置提示 |
| `app/src/main/java/io/legado/app/ui/main/bookshelf/BookShelfItem.kt` | done | `BookUiItem.pathHint` 与搜索匹配 |
| `app/src/main/java/io/legado/app/ui/main/bookshelf/BookshelfViewModel.kt` | done | 按整组计算位置提示 |
| `app/src/main/java/io/legado/app/ui/main/bookshelf/BookshelfConfigSheet.kt` | done | 位置提示设置项 |
| `app/src/main/java/io/legado/app/ui/config/bookshelfConfig/BookshelfConfig.kt` | done | 位置提示设置读取 |
| `app/src/main/java/io/legado/app/constant/PreferKey.kt` | done | 位置提示策略键 |
| `app/src/main/java/io/legado/app/data/repository/BookshelfSettingsRepository.kt` | done | 设置映射 |
| `app/src/main/java/io/legado/app/domain/model/settings/BookshelfSettings.kt` | done | 设置字段 |
| `app/src/main/java/io/legado/app/help/storage/BackupConfig.kt` | done | 备份包含新设置 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfViewModel.kt` | done | 本地书库位置提示与 PATH 模式基线收敛 |
| `app/src/main/java/io/legado/app/localplus/localshelf/LocalShelfContent.kt` | done | 卡片/列表显示提示 |
| `app/src/main/java/io/legado/app/localplus/localshelf/components/LocalShelfItemActionSheet.kt` | done | 长按面板显示并可复制完整位置 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfModels.kt` | done | 条目增加 `pathHint` |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfSqlBuilder.kt` | done | 搜索同时匹配源内相对路径 |
| `app/src/main/java/io/legado/app/localplus/localshelf/domain/LocalShelfPathHints.kt` | done | PATH 模式基线提示判定（新增） |
| `app/src/test/java/io/legado/app/help/book/BookLocationTest.kt` | done | 路径消歧、兜底与作者分流 |
| `app/src/test/java/io/legado/app/help/book/BookLocationContentUriTest.kt` | done | tree/single 文档 URI 身份一致 |
| `app/src/test/java/io/legado/app/help/book/LocalLocationHintsTest.kt` | done | Book 列表提示与 WebDAV 排除 |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalShelfPathHintsTest.kt` | done | PATH 模式基线与冲突提示（新增） |
| `app/src/test/java/io/legado/app/localplus/localshelf/domain/LocalShelfSqlBuilderTest.kt` | done | 路径搜索条件 |

### 剩余风险

- 未做真机/模拟器复测：扫描中删除、只读/权限失效 SAF 源彻底删除失败、切章瞬间页信息、旧包覆盖安装恢复、TalkBack 长按朗读与满格提示。
- 扫描写回与删除不是完全线性化：`applyPlan` 在事务前过滤失效路径，删除发生在过滤后、事务提交前的极窄窗口仍可能被旧计划写回，只能靠下一次扫描/删除对齐。
- 失效标记只在进程内保留，不跨进程；进程被杀时没有未完成扫描计划，因此不参与恢复。
- 大排除集合改为分页扫描全部候选；1k/5k/10k 书架尚未做真机耗时与分布基准，极端偏斜书架的实际抽样收益仍需设备验证。
- 浮窗整书进度仍按章节数加权；未改用底部进度条的整书页数口径。

## 书架多关键词搜索（Local+）

书架与本地书库搜索支持空格分隔多关键词：关键词顺序无关、需全部命中，可分别匹配书名、作者、标签等不同字段；覆盖普通空格、Tab、换行、全角空格与 NBSP，并去重。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/utils/SearchTokens.kt` | done | 按 Unicode 空白拆分关键词并去重（新增） |
| `app/src/test/java/io/legado/app/utils/SearchTokensTest.kt` | done | 拆分、空白与去重覆盖（新增） |
| `app/src/test/java/io/legado/app/ui/main/bookshelf/BookshelfTagDisplayTest.kt` | done | 跨字段、跨标签与来源标签匹配测试 |
| `app/src/test/java/io/legado/app/data/repository/BookshelfSettingsMappingTest.kt` | done | 书架设置映射断言补充位置提示与日期格式字段 |

## 上游同步：3.26.34（2026-12-16）

- 上游 `936e786d` → `c42f95483`，合入 25 个上游提交（3.26.34），在 `localplus/dev1` 上执行 `git merge --no-ff upstream/main`，无文本冲突。
- UI fork 子模块更新为 COUI `25b4e6cc`、Miuix `3c31e236`、Mochi `6e76e36e`；依赖版本随上游更新。
- 双方都改动的 16 个文件逐一核对：Local+ 改动行全部保留（Firebase 移除、`localplus.gradle` 挂载、身份/deep link、本地书库导航与阅读器入口、四语言本地书架文案等），上游改动同时生效。
- 上游新增代码中的 3 处隐私门禁误报（Maven 缓存目录注释、Fish Audio 正则里的 `\\.audio/`、MiMo 测试中的假 `sk-` 密钥样例）加入 `scripts/privacy-gate-allow-list.txt`，按文件精确放行。
- 上游版本升到 `3.26.34` 后，按 `scripts/write-version-stamp.ps1` 刷新 `localplus-version.properties` 以通过 Gradle 版本一致性校验；实际发版戳仍由后续发版提交维护。
- 仍以合并提交维持与上游的历史衔接，不新建基线 tag。

## 发版前代码审查修复（Local+，2026-12-21）

- 本地书库配置 DTO 的所有字段加 `@SerializedName`，防止 R8 混淆字段名变化后升级丢源与视图设置。
- 随机漫游浮窗：收缩/整块淡出结束立即移除动作格（不再等图标淡入），拖动期间暂停防遮挡计时；设置页可点击行补足 48dp 触控高度；`manualScope` 加 `@Volatile`。
- 云 TTS：新建引擎文本区为空时保留 options JSON 里的 `custom_voices`；悬空分隔符不再留在 voice id；保存音色前抓取旧音色 id；自定义音色解析不再吞掉协程取消。
- COUI 面板标题栏放回 `ProvideAppDensity` 内，跟随应用字体缩放。
- 补齐 feature map：新增随机漫游场景映射，收缩图标场景标 `@manual`。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/src/main/java/io/legado/app/localplus/localshelf/settings/LocalShelfSourceRepository.kt` | done | 持久化 DTO 字段固定 `@SerializedName` |
| `app/src/test/java/io/legado/app/localplus/localshelf/settings/LocalShelfSourceRepositorySerializationTest.kt` | done | 反射断言所有持久化字段带 `@SerializedName`（新增） |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamPad.kt` | done | 收缩动画结束即隐藏动作格；拖动期间暂停防遮挡计时 |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamPadSettings.kt` | done | 可点击行动作行 `heightIn(min = 48.dp)` |
| `app/src/main/java/io/legado/app/ui/book/read/RandomRoamSession.kt` | done | `manualScope` 跨线程可见性 |
| `app/src/main/java/io/legado/app/help/readaloud/playback/BreezeCloudTtsProvider.kt` | done | 新增 `resolveEngineOptions`；悬空分隔符不进入 voice id |
| `app/src/test/java/io/legado/app/help/readaloud/playback/BreezeCloudTtsProviderTest.kt` | done | 悬空分隔符与保存时保留 JSON 音色测试 |
| `app/src/main/java/io/legado/app/ui/book/readaloud/cloudtts/CloudTtsViewModel.kt` | done | 使用 `resolveEngineOptions`；保存前抓取旧音色；取消透传 |
| `app/src/main/java/io/legado/app/ui/widget/components/modalBottomSheet/AppModalBottomSheet.kt` | done | COUI 自绘标题栏跟随应用字体缩放 |
| `features/reader-actions.feature` / `features/README.md` | done | 补齐随机漫游场景映射与 `@manual` 标注 |

## 版本号标记调整（Local+，2026-12-21）

- 发版版本号改为 `<本地版本>-upstream-<上游版本号>`；本地版本为 `<major>.<minor+1>.<patch>`，以当前上游 `3.26.34` 为例为 `3.27.0-upstream-3.26.34`（同一上游后续本地修订递增 patch）。
- `-upstream-<上游版本号>` 仅用于 CI 发布包/关于页版本号说明；应用内更新仍按 `versionCode = 10000 + RELEASE_N` 判断。
- 未打戳的 debug 构建版本名改为 `<localVersion>-dev.<commitCount>-upstream-<upstreamVersion>`。
- 相关脚本、校验与文档同步更新；`docs/releases/3.27.0-upstream-3.26.34.md` 为本版发布说明。

| 文件 | 状态 | 原因 |
|---|---|---|
| `AGENTS.localplus.md` | done | 更新发布版本命名规则 |
| `app/localplus.gradle` | done | 校验新格式与本地版本规则；debug 版本名改用 dev 格式 |
| `app/src/test/java/io/legado/app/help/update/AppUpdateLocalPlusTest.kt` | done | 清单测试夹具更新为新版本号 |
| `docs/apk-release.md` | done | 更新版本规则与写戳命令说明 |
| `docs/dev-env.md` | done | 更新发布/debug 版本号说明 |
| `docs/releases/3.27.0-upstream-3.26.34.md` | done | 本版发布说明（新增） |
| `scripts/write-version-stamp.ps1` | done | 按上游推导本地版本并生成新格式版本戳 |
| `scripts/release-gate.ps1` | done | 校验新版本格式、本地版本规则与 stamp 字段一致性 |
| `scripts/build-apk.ps1` | done | 解析与校验新版本格式及 dev 格式 |
| `scripts/check-apk-identity.ps1` | done | APK 版本名标记改用 `-upstream-` |
| `scripts/check-apk-install.ps1` | done | 安装前版本解析支持新发布与 dev 格式 |
| `localplus-version.properties` | done | 刷新为 `3.27.0-upstream-3.26.34` / `RELEASE_N=9200` |

## 公开发布流程与通用 CI（Local+，2026-12-22）

- 发布流程改为 `localplus/dev1` → `squash-only`（私有备份）→ `squash-release`（同一提交）→ 公开库 `main` fast-forward + `squash-release` 触发公开库 CI；公开库 Actions 不受私有额度限制。
- `.github/workflows/localplus-release.yml` 保持公开/私有通用，公开库创建的 Release 为公开；CI 创建 tag 时提供 `GH_TOKEN` 让 hook 可验证远端。
- `privacy.yml` / `identity.yml` 的 diff 范围不再依赖本地 tag `upstream-base-2026-11-24`，支持公开库 squash 提交；`verify.yml` 与 `upstream-sync.yml` 仅在私有/上游仓库自动运行。
- pre-push hook 与 `check-remote-visibility.ps1` 支持已校验公开库，但只允许 `main` / `squash-release` fast-forward 与新建 `v*` tag；私有 origin 行为保留。
- 新增 `scripts/release-publish.ps1` 自动化发布；`check-divergence.ps1` 支持公开库 clone 的基线回退。

| 文件 | 状态 | 原因 |
|---|---|---|
| `AGENTS.localplus.md` | done | 更新公开/私有发布流程与 push 策略 |
| `.github/workflows/localplus-release.yml` | done | 公开/私有通用措辞与 tag push 鉴权 |
| `.github/workflows/privacy.yml` | done | 新分支 push 的 diff 范围回退到 `HEAD~1` |
| `.github/workflows/identity.yml` | done | 空白检查不再依赖本地 upstream-base tag |
| `.github/workflows/verify.yml` | done | 仅上游/私有仓库自动运行上游完整验证 |
| `.github/workflows/upstream-sync.yml` | done | 仅私有仓库运行上游同步报告 |
| `.githooks/pre-push` | done | 公开库发布 ref 白名单与 fast-forward/tag 保护 |
| `scripts/check-remote-visibility.ps1` | done | 支持校验公开/私有远端可见性 |
| `scripts/check-divergence.ps1` | done | 公开库 clone 基线回退到 `origin/main` / `HEAD~1` |
| `scripts/check-identity.ps1` | done | `verify.yml` 纳入 guard 校验 |
| `scripts/release-publish.ps1` | done | 一键 squash/公开库发布脚本（新增） |
| `features/privacy-gate.feature` / `features/README.md` | done | 更新公开库发布 ref 策略场景 |
| `docs/apk-release.md` | done | 重写为公开库 CI 发布 runbook |
| `docs/coexistence.md` / `docs/dev-process.md` | done | 同步公开发布说明 |
| `docs/releases/3.27.0-upstream-3.26.34.md` | done | 改为公开库 CI 发布说明 |

## 覆盖率门禁修复与测试补强（Local+，2026-12-22）

- 修复 Jacoco 对 Robolectric 测试不计覆盖的问题：`includeNoLocationClasses=true` 并排除 `jdk.internal.*`，使 Robolectric 沙箱加载的 Local+ 类也计入行覆盖。
- 补齐 LocalShelf 仓库/扫描/网关、ViewModel、Compose 内容与组件测试，Local+ 包行覆盖率由 16% 提升到 80% 门槛以上（本地仅 Local+ 测试已实测约 85%）。
- `check-env.ps1` 在 CI 中直接从已配置的 Android SDK `platform-tools` 查找 adb。
- 发版 workflow 使用 runner 预装 Android SDK、构建 pinned UI fork 制品并强制 Python UTF-8 输出；release APK 构建在 CI 使用 `-MaxWorkers 1` 串行编译 core/comic，避免双变体并行编译 OOM。
- `RandomRoamPadSettings.kt` 的滑块标签改用 `LocalResources.current` 读取配置感知资源，修复 lint 报错。

| 文件 | 状态 | 原因 |
|---|---|---|
| `app/localplus.gradle` | done | 让 JaCoCo 统计 Robolectric 测试覆盖 |
| `app/src/test/java/io/legado/app/localplus/localshelf/data/LocalShelfRepositoryOperationsTest.kt` | done | 仓库、归档、维护与随机漫游网关测试（新增） |
| `app/src/test/java/io/legado/app/localplus/localshelf/LocalShelfViewModelTest.kt` | done | ViewModel intent、分页、导航、打开/移除/扫描流程测试（新增） |
| `app/src/test/java/io/legado/app/localplus/localshelf/LocalShelfContentTest.kt` | done | Compose 书库内容网格/列表/空态/对话框交互测试（新增） |
| `app/src/test/java/io/legado/app/localplus/localshelf/LocalShelfComponentsTest.kt` | done | 来源面板、配置区、添加/归档/操作/帮助组件测试（新增） |
| `scripts/check-env.ps1` | done | adb 可从 Android SDK platform-tools 查找 |
