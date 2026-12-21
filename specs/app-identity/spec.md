# app-identity — 需求规格

## 背景与目标

Local+ fork 必须与上游及其他 Legado 变体共存，并让用户能辨别当前安装包的来源与构建信息，同时尽量保持上游功能不变。

## 功能需求

| ID | 类型 | 需求（EARS + RFC 2119） | 验收标准 |
| --- | --- | --- | --- |
| REQ-1 | State | WHILE Local+ 已安装, THE SYSTEM SHALL 使用不含个人标识的 application ID `io.legato.localplus` | AC-1 |
| REQ-2 | State | WHILE debug 变体已安装, THE SYSTEM SHALL 使用 `io.legato.localplus.debug` 且 MUST 与 release 共存 | AC-2 |
| REQ-3 | State | WHILE 应用显示名称, THE SYSTEM SHALL 显示 `Legado MD3 Local+` | AC-3 |
| REQ-4 | Event | WHEN 用户打开外部导入链接, THE SYSTEM SHALL 接受 `legadolp://`、`legado://`、`yuedu://` | AC-4 |
| REQ-5 | State | WHILE Web 服务使用默认配置, THE SYSTEM SHALL 使用 HTTP 18222 与 WebSocket 18223 | AC-5 |
| REQ-6 | State | WHILE WebDAV 使用默认配置, THE SYSTEM SHALL 使用目录 `legado-local-plus` | AC-6 |
| REQ-7 | Event | WHEN 用户打开 About 的构建信息, THE SYSTEM SHALL 展示产品身份、版本、Git SHA、branch、UTC 时间、host hash、variant、product 与 ABI | AC-7 |
| REQ-8 | State | WHILE host hash 被展示或写入 APK, THE SYSTEM MUST NOT 包含原始 hostname | AC-8 |
| REQ-9 | Event | WHEN 用户检查更新, THE SYSTEM SHALL 只查询 Local+ 公开发布库且 MUST NOT 提供上游仓库的 APK | AC-9 |
| REQ-10 | State | WHILE 应用运行, THE SYSTEM MUST NOT 向上游 Firebase 项目发送分析数据 | AC-10 |

## 非功能需求

- 同一 Git commit 在不同机器上的 versionCode MUST 一致；
- debug APK MUST 使用固定签名，使 `adb install -r` 不需要卸载；
- APK 文件名 MUST 包含 identity、version、product、ABI、buildType；
- 应用 MUST 能同时安装在上游及既有 Legado 变体旁边；
- 上游阅读、书源、RSS、TTS、Web、导入导出与备份恢复行为 MUST 保持可用。

## 验收标准

- **AC-1**：合并 Manifest/APK 的 package 为 `io.legato.localplus`，源码 namespace 为 `io.legado.app`；
- **AC-2**：debug package 为 `io.legato.localplus.debug`，release package 不同；
- **AC-3**：默认与中文资源的 `app_name` 为 `Legado MD3 Local+`；
- **AC-4**：Manifest 注册三个 scheme，`legadolp` 与上游 scheme 都能进入导入页；
- **AC-5**：设置模型、UI 初值、WebService fallback 与文档一致；
- **AC-6**：`BackupSettings` 默认 WebDAV 目录为 `legado-local-plus`；
- **AC-7**：About 能从 `assets/build-info.json` 读取并展示完整身份；
- **AC-8**：build-info 与 BuildConfig 不含原始 hostname；
- **AC-9**：更新入口只查询 Local+ 公开发布库（legado-md3-local-plus-public），不产生上游下载 URL；无 Release 时提示已是最新版本；
- **AC-10**：Firebase 插件/json 移除，运行初始化安全 no-op。

## 范围外

- 不实现新的本地书籍扫描、文件管理或目录监听；
- 不重写上游导入、分享、阅读、RSS、TTS 或 Web 服务；
- 不定义公开发布流程、发布流水线与签名密钥管理；
- 不改变上游数据库 schema 或业务规则。

## 测试映射

| 验收标准 | JVM 单测 | Android / 构建检查 | 脚本 / 手工验证 |
| --- | --- | --- | --- |
| AC-1 | `LocalPlusIdentityTest#applicationIdIsStable` | `check-identity.ps1` | `check-apk-identity.ps1` |
| AC-2 | `LocalPlusIdentityTest#debugIdIsStable` | Gradle variant 检查 | `check-apk-identity.ps1` |
| AC-3 | — | 资源/Manifest 检查 | `check-identity.ps1` |
| AC-4 | `LocalPlusIdentityTest#deepLinkSchemesAreCompatible` | Manifest 检查 | `@manual` 真机点击三种链接 |
| AC-5 | `LocalPlusIdentityTest#defaultPortsAreIsolated` | 设置映射测试 | `check-identity.ps1` |
| AC-6 | `LocalPlusIdentityTest#webDavDirectoryIsIsolated` | `BackupSettingsMappingTest` | `check-identity.ps1` |
| AC-7 | `BuildInfoTest#parsesGeneratedIdentity` | Compose/instrumented About 测试 | `@manual` About 页面 |
| AC-8 | `BuildInfoTest#rejectsRawHostName` | build-info 生成检查 | `check-identity.ps1` |
| AC-9 | `AppUpdateLocalPlusTest` | About 行为 | `@manual` 手动检查更新 |
| AC-10 | `FirebasePolicyTest#analyticsDisabledByDefault` | 构建检查 | `check-identity.ps1` |
