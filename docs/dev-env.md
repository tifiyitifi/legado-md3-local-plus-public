# Local+ 开发环境

## 固定工具链

| 组件 | 固定版本 | 说明 |
|---|---|---|
| JDK | 21（Temurin 21.0.12.1） | `JAVA_HOME` 必须指向 JDK 21 |
| Gradle | 9.8.0 | wrapper 自带 SHA-256 校验 |
| Android Gradle Plugin | 9.5.2 | `gradle/libs.versions.toml` |
| Kotlin | 2.4.21 | 与 vendored Miuix 对齐 |
| compileSdk | 37.2 | `compileSdk = 37` + `compileSdkMinor = 2` |
| targetSdk | 37 | 上游固定 |
| minSdk | 26 | 上游固定 |
| Build Tools | 37.0.0 | |
| Android SDK Platform | `platforms;android-37.2` | 必须安装，37.0/37.1 不够 |
| Python | 3.11+ | `scripts/prepare-ui-forks.py` |
| Git | 全量历史 | 禁止 shallow checkout |

## Windows：Gradle 缓存必须与工程同盘

KSP 2.x 在 Windows 上存在未修复问题：工程与 Gradle User Home 不在同一盘时，Room/Glide KSP 会报：

```text
IllegalArgumentException: this and base files have different roots
```

因此：

- 工程在 D 盘时，`GRADLE_USER_HOME` 也必须在 D 盘；
- 推荐目录形状：`D:\work\gradle-home`（占位示例）；
- 不要把 `GRADLE_USER_HOME` 写进仓库；
- Android Studio 中通过 Gradle settings 指向同一个目录；
- CI 的工程与 Gradle Home 都在 runner 同一文件系统，不受此问题影响。

首次迁移缓存后，后续构建只使用 D 盘缓存，不需要重复下载。

## 首次准备

```powershell
# 1. 安装缺失 SDK（JAVA_HOME 已设置）
sdkmanager "platforms;android-37.2" "build-tools;37.0.0"

# 2. 在仓库根创建 local.properties（gitignored）
# sdk.dir=<Android SDK path>

# 3. 安装本地门禁与 hooks
pwsh -NoProfile -File scripts/install-agent-profile.ps1

# 4. 检查环境
pwsh -NoProfile -File scripts/check-env.ps1

# 5. 生成 pinned UI forks
python scripts/prepare-ui-forks.py

# 6. 编译基线
.\gradlew.bat :app:compileAppCoreDebugKotlin --no-configuration-cache
```

## 网络与代理

Java/Gradle **不会自动继承** Windows 系统代理或 PowerShell 的环境代理。

- 如果 Maven Central 直连不稳定，给 Gradle JVM 配 HTTP/HTTPS 代理；
- 如果代理不支持 Google Maven 的 CONNECT，把 `dl.google.com`、`*.google.com`、`storage.googleapis.com` 放进 `http.nonProxyHosts` 直连；
- 代理地址、端口、账号、密码只放本机环境变量或用户级 Gradle 配置，不写仓库；
- `http.nonProxyHosts` 在 Windows `.bat` 环境中必须整体加引号，否则 `|` 会被 cmd 当管道。

## 构建与安装

```powershell
# 查看将要执行的命令
pwsh -NoProfile -File scripts/build-install.ps1 -Mode debug -Product core --dry-run

# 构建并安装到唯一已连接设备
pwsh -NoProfile -File scripts/build-install.ps1 -Mode debug -Product core

# 指定设备
pwsh -NoProfile -File scripts/build-install.ps1 -Mode debug -Product core -Serial <device>

# 只校验已有 APK
pwsh -NoProfile -File scripts/check-apk-identity.ps1 -ApkPath <apk>
```

模式映射：

| 脚本模式 | Gradle build type | ABI |
|---|---|---|
| `debug` | debug | universal only |
| `noR8` | noR8 | 上游 split + universal |
| `release` | release | 上游 split + universal |

`debug` 固定使用仓库内 `keystore/debug.keystore`。`release` 需要本地未跟踪签名配置或 CI secret。

## 版本与构建信息

- 发布版 `versionName = <localVersion>-upstream-<upstreamVersion>`，本地版本为 `<major>.<minor+1>.<patch>`（如上游 `3.26.34` → `3.27.0-upstream-3.26.34`）；
- 发布版 `versionCode = 10000 + RELEASE_N`，`RELEASE_N` 来自 `localplus-version.properties`；
- debug 仍按当前 HEAD 的 commit count 生成 `<localVersion>-dev.<commitCount>-upstream-<upstreamVersion>`，并带 `_debug` 后缀；
- 公开镜像只读取 stamp，不按公开库 commit count 重算；
- CI checkout 必须 `fetch-depth: 0`；
- `BUILD_TIME_UTC`、`BUILD_HOST_HASH` 由构建脚本/CI 注入；
- `BUILD_HOST_HASH` 只保存哈希，不保存 hostname；
- About 读取 `assets/build-info.json`；直接 IDE 构建缺少注入值时回退显示 `unset`。

## APK 命名

```text
legado-md3-local-plus_<versionName>_<product>_<abi>_<buildType>.apk
```

`<product>` 为 `core` 或 `comic`；`<abi>` 为 `universal`、`arm64-v8a` 或 `armeabi-v7a`。

## 固定 debug 证书

`keystore/debug.keystore` 的证书 SHA-256  MUST 为：

```text
55:47:6A:8D:79:A2:F1:3F:ED:7C:A5:A4:72:AA:32:FE:CD:87:46:34:24:41:20:64:97:52:D3:EB:68:18:13:3C
```

`check-apk-identity.ps1` 会校验 debug APK 的签名指纹。

## 已知外部依赖

- UI forks：COUI、Mochi 从源码构建；Miuix 使用 composite build；
- Cronet：首次 assemble 可能从 Google Storage 下载；
- Maven Central、Google Maven、JitPack 需要网络；
- `modules/web` 不在 Phase 0 构建；app 使用仓库内已构建 web assets。
