# 工程规范对照表

> 只借鉴流程、命名和门禁设计，不复制任何参考项目源码。各项目许可证不同；本 fork 的对应实现均为独立编写。

| 项目 | 观察到的做法 | 结论 | 本项目落地 |
|---|---|---|---|
| **irirs** | 提交固定 `debug.keystore`；debug/profile 共享签名 | **借鉴** | 独立生成并提交 `keystore/debug.keystore`，仅用于 debug |
| **irirs** | `applicationIdSuffix` 让 flavor/debug 共存 | **借鉴** | 只用 `.debug`，不引入按作者分的 flavor |
| **irirs** | `version.properties` 由 pre-commit 自增 | **不采用** | 改为 `10000 + git commit count`，同 commit 跨机器一致，不产生“提交即改版本文件” |
| **irirs** | `check-apk-install` 检查降级、split/universal 混装 | **借鉴** | `scripts/check-apk-install.ps1`，检查包名、versionCode、签名与 ABI |
| **irirs** | `.githooks` 四件套 + `local-gate.sh` 调 PowerShell 检查器 | **借鉴** | 四个 hook + `scripts/privacy-gate.ps1/.sh`，增加远端可见性检查与 CI |
| **irirs** | release profile 区分 private/public 远端 | **借鉴** | Phase 0 只私有；发版前再决定公开仓库与历史策略 |
| **irirs** | Flutter `sync-version-code.sh`、按作者 flavor | **不适用** | 本项目是 Android/Gradle，不引入 Flutter 流程 |
| **aves** | 提交 `debug.keystore`；固定 NDK/JDK | **借鉴** | 固定 JDK 21 与 debug 签名；NDK 不额外改变上游 |
| **aves** | 上游 release job 用 `github.repository` 守卫，fork 中不删文件 | **借鉴** | 给上游危险 workflow 加 repository 守卫，保留文件以降低 merge 冲突 |
| **aves** | `quality-check` 分离 analysis/test/CodeQL | **部分借鉴** | 复用上游 `verify`，新增 privacy/identity；私有仓库不强依赖 CodeQL |
| **aves** | `build_install.sh` 检测设备 ABI、安装后回读 versionCode | **借鉴** | `scripts/build-install.ps1/.sh` 适配 core/comic 与 Android Gradle 变体 |
| **aves** | Flutter flavor 切换、Play 发布 | **不适用** | 不引入 flavor swap 或 Play 发布 |
| **losslesscut** | 单一版本来源；tag `v<version>` | **借鉴** | 版本来自 `app/version.properties` + git count；发版 tag 后续确定 |
| **losslesscut** | 产物名包含 product/version/platform/arch | **借鉴** | APK 名包含 product/version/ABI/buildType |
| **losslesscut** | 发布前校验产物存在并生成 `SHA256SUMS` | **借鉴** | `build-install`/CI 校验 APK；发版时生成 checksums |
| **losslesscut** | Electron 跨平台打包矩阵 | **不适用** | Phase 0 只 Android APK |
| **yacreader** | feature 五件套 + ADR decisions | **借鉴** | Local+ 使用 `specs/` + `features/`；不重复上游已有 feature 文档 |
| **yacreader** | `.ai_tmp` 只放本机内容；行为命名测试 | **借鉴** | 本地内容放 `.localprivacy/`；新测试用行为命名 |
| **yacreader** | 明确不用 Gherkin | **不适用** | 用户明确要求 Gherkin，因此使用 `features/*.feature` + 测试映射 |
| **yacreader** | C++/Qt/CMake 与本地漫画库扫描 | **不适用** | 不复制其文件管理/扫描实现；Legado 已有本地书籍扫描 |
| **gamer-assistant** | `check-local-paths.ps1` 的 staged/message/pushed/all 模式 | **借鉴** | 同模式 + secret/identity/applicationId 规则 |
| **gamer-assistant** | 自检失败退出 2；ASCII-only 兼容 Windows PowerShell 5.1 | **借鉴** | 隐私门禁启动即自检 |
| **gamer-assistant** | `install-git-hooks.ps1` 自动生成 gitignored deny-list | **借鉴** | `install-agent-profile.ps1` 同时检查 `AGENTS.localplus.md` |
| **gamer-assistant** | 本地 hook fail-open、CI 不检查 | **不采用** | 提交 hook 缺失 PowerShell 时明确报错；pre-push 可见性 fail-closed；CI 双平台检查 |
| **gamer-assistant** | Python 项目的 feature gate | **不适用** | 不引入 Python 业务门禁；脚本规则用 PowerShell/sh 独立实现 |

## 共同结论

1. **固定 debug 签名**用“提交专用 debug keystore”，不用任何参考项目的密钥；
2. **版本号**用 git 历史确定性生成，不用 pre-commit 改文件；
3. **上游 workflow**用 repository 守卫，不删除，降低 merge 冲突；
4. **隐私门禁**本地与 CI 双层，pre-push 对目标可见性 fail-closed；
5. **BDD**采用 Gherkin 文档 + 测试映射，不增加第二套运行器；
6. **业务实现**优先复用上游，不把参考项目的功能搬进 Legado。
