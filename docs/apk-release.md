# Local+ APK 发版 runbook

## 边界

只做 APK 构建、校验与安装，不修改业务功能；上游 merge 后只修构建问题。
发版链与 lossless-cut / iris 的习惯一致：**私有库开发，公开库 CI 打包发布**。

- `origin` = 私有开发库（`legado-md3-local-plus-private`），保存开发历史与 `squash-only` 备份。
- `public` = 公开发布库（`legado-md3-local-plus-public`），保存 squash 后的发布线和公开 GitHub Release。
- 应用内更新 `AppUpdateLocalPlus` 只读取公开发布库的 Release，因此新版本发布在公开库后才会被应用发现。

## 版本

- `versionName = <localVersion>-upstream-<upstreamVersion>`，例如上游 `3.26.34` → 本地版本 `3.27.0`、`3.27.0-upstream-3.26.34`
- 本地版本 `<localVersion> = <major>.<minor+1>.<patch>`：major 与上游一致、minor 为上游 minor + 1、默认 patch 为 0；同一上游后续本地修订递增 patch（`3.27.1`、`3.27.2`…）
- `-upstream-<upstreamVersion>` 后缀用于 CI 发布包和关于页版本号展示，说明本版包含哪个上游版本的功能；应用内更新仍只比较 `versionCode`
- `RELEASE_N` = 私有发布计数（发版提交在私有连续历史上的计数）
- `versionCode = 10000 + RELEASE_N`
- 版本戳文件：`localplus-version.properties`（提交进仓库，包含 `VERSION_NAME` / `LOCAL_VERSION` / `UPSTREAM_VERSION`）
- tag：`v<versionName>`

版本戳由 `scripts/write-version-stamp.ps1` 生成（默认按上游自动推导本地版本，可用 `-LocalVersion 3.27.1` 指定同上游修订），`app/localplus.gradle` 在 release/noR8
构建中读取它；debug 构建始终使用当前 HEAD 的 commit count 与 Git SHA（版本名形如
`3.27.0-dev.<commitCount>-upstream-3.26.34`），避免所有开发安装
共享发版 versionCode 和旧提交号。Gradle 会校验 `VERSION_CODE = 10000 + RELEASE_N`、
本地版本规则以及 upstream 版本与 `app/version.properties` 一致。

squash 时把 `RELEASE_N` / `VERSION_CODE` / `VERSION_NAME` 原样带过去，
不得按公开库自己的 commit count 重算。`release-gate.ps1 -Mirror` 只校验 stamp 与 tag。

## 发布分支与 CI

```text
localplus/dev1（私有开发分支）
  → squash-only（私有 origin 备份，不触发发布）
  → squash-release（同一提交）
  → 推公开库 main（fast-forward） + squash-release（触发 CI）
```

- 每次发布只生成一个 squash 提交，其父提交是当前公开库 `main` 的最新提交，所以公开库 `main` 可以 fast-forward，CI 的 `HEAD~1..HEAD` 隐私扫描只检查本次发布增量。
- 不要把开发分支、功能分支或私有历史推到公开库；`.githooks/pre-push` 只允许公开库接收 fast-forward 的 `main` / `squash-release` 和新建的 `v*` tag。
- `squash-release` 推私有 `origin` 不再触发发布；私有库 CI 只是备用（私有仓库 Actions 额度受限时公开库 CI 仍免费可用）。

`.github/workflows/localplus-release.yml`（公开库和私有库通用）监听 `squash-release`：

1. 读取 `localplus-version.properties`，要求 `docs/releases/<VERSION_NAME>.md` 存在；
2. 运行隐私门禁 selftest、`-Strict` 发布范围扫描、gitleaks；
3. 运行 `release-gate.ps1 -Full -SkipBuild`；
4. 构建 `core` / `comic` 全 ABI APK、校验签名、生成 checksum/manifest/mapping；
5. 创建 tag `v<VERSION_NAME>` 并创建 GitHub Release（公开库为公开 Release）。

公开库和私有库都需要配置同名 Actions Secrets：
`SIGNING_KEY`（keystore base64）、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`。

## 签名配置

本地使用以下任一方式（都不要提交进仓库）：

1. 环境变量：`RELEASE_STORE_FILE`、`RELEASE_STORE_PASSWORD`、`RELEASE_KEY_ALIAS`、
   `RELEASE_KEY_PASSWORD`；可选 `EXPECTED_CERT_SHA256` 固定证书指纹。
2. 仓库根目录的未跟踪文件 `release.properties`，键名同上。

`release.properties` 与 `*.jks` / `*.keystore` 已在 `.gitignore` 中排除（debug keystore 例外）。
可选键 `EXPECTED_CERT_SHA256` 用于跨 APK 校验证书。发布密钥请妥善离线备份。

## 发版步骤

```powershell
# 0. 环境（每次新 shell 都要设置）
$env:JAVA_HOME='<JDK-21_HOME>'
$env:ANDROID_HOME='<ANDROID_SDK>'
$env:ANDROID_SDK_ROOT=$env:ANDROID_HOME
$env:GRADLE_USER_HOME='<GRADLE_HOME_ON_SAME_DRIVE>'
$env:PATH="$env:JAVA_HOME\bin;$env:PATH"

# 1. 在 localplus/dev1 写版本戳与 release notes，提交发布内容
pwsh -NoProfile -File scripts/write-version-stamp.ps1
# 同一上游后续本地修订可传 -LocalVersion 3.27.1（须符合 <major>.<minor+1>.<patch>）
# 编辑 docs/releases/<version>.md
git add localplus-version.properties docs/releases
git commit -m 'release: <version>'
git push origin localplus/dev1

# 2. 本地门禁（-Full 仅 merge 上游后使用，耗时很长）
pwsh -NoProfile -File scripts/release-gate.ps1 -SkipBuild   # 预览（含签名）
pwsh -NoProfile -File scripts/release-gate.ps1              # 含 assemble
pwsh -NoProfile -File scripts/release-gate.ps1 -Full        # 单测/lint/覆盖率
pwsh -NoProfile -File scripts/release-gate.ps1 -Mirror -SkipBuild  # 公开镜像只校验 stamp

# 3. 一键发布（推荐）：生成 squash-only → squash-release，推私有备份和公开库，等待公开 CI
pwsh -NoProfile -File scripts/release-publish.ps1 -DryRun
pwsh -NoProfile -File scripts/release-publish.ps1 -Watch
# 也可先不推： -NoPush；或 -SkipChecks 跳过本地重复隐私扫描

# 手工等价步骤：
# git fetch public
# 用 commit-tree 以 public/main 为父提交创建单提交 squash，指向 squash-only/squash-release
# git push origin squash-only
# git push public squash-release:refs/heads/main
# git push public squash-release:refs/heads/squash-release

# 4. 需要本地构建六个 release APK 时（正式发布由公开库 CI 完成）
pwsh -NoProfile -File scripts/build-apk.ps1 -Product all -Abi all
# 内存较小的机器或 CI 可串行编译：加 -MaxWorkers 1
pwsh -NoProfile -File scripts/build-apk.ps1 -VerifyOnly

# 5. 本地安装（按设备 ABI 选择，缺失时回落 universal）
pwsh -NoProfile -File scripts/install-apk.ps1 -Version <version> -Product core
pwsh -NoProfile -File scripts/install-apk.ps1 -Version <version> -Product core -DryRun
```

手工打 tag 仅在 CI 不可用时使用；正常流程由 `.github/workflows/localplus-release.yml` 完成。

## 产物

```text
dist/v<version>/
  core/arm64-v8a/*.apk
  core/armeabi-v7a/*.apk
  core/universal/*.apk
  comic/...
  SHA256SUMS.txt
  release-manifest.json
```

公开库 Release 附带 6 个 APK、`SHA256SUMS.txt`、`release-manifest.json` 与
`appCoreRelease-mapping.txt` / `appComicRelease-mapping.txt`。

每个 APK 校验：包名 `io.legato.localplus`、版本与版本戳一致、标签
`Legado MD3 Local+`、release 证书（禁止 debug 证书）、`lib/<abi>` 只含目标 ABI
（universal 至少含 arm64-v8a 与 armeabi-v7a）、`assets/18PlusList.txt` 为空。

## 18PlusList

release 构建前清空 `app/src/main/assets/18PlusList.txt`，与上游 `auto-release.yml`
一致；debug 本地构建保留。构建脚本在 `finally` 中恢复源文件，不把清空结果提交。
`-Keep18PlusList` 仅用于排查，不能用于发版。

## 安装保护

- 检测设备 ABI，优先精确 ABI，缺失才用 universal。
- 已安装版本更高 → 拒绝降级。
- universal 与 split 混装 → 拒绝，提示手动卸载（会清数据）。
- 签名冲突 → 不自动卸载，提示手动处理。
- 安装后回读 `dumpsys package` 比对版本。

## 失败与回滚

- 构建失败：不发版、不打 tag。
- 已发布版本有问题：不回退 versionCode，发更高版本并在 release notes 标注。
- 公开库只接收保护后的发布 ref：`main` / `squash-release` fast-forward 与新建 `v*` tag；
  其他分支、删除或强推会被 pre-push hook 拒绝。
