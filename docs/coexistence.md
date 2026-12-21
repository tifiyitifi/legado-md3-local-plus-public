# 与既有 Legado 应用共存

## 包名矩阵

Local+ 使用独立 application ID：

| 应用 | application ID | 说明 |
|---|---|---|
| Legado MD3 Local+ release | `io.legato.localplus` | 本 fork |
| Legado MD3 Local+ debug | `io.legato.localplus.debug` | 可与 release 共存 |
| 上游 MD3 | `io.legato.kazusa` | 上游当前 application ID |
| 既有 Legado 变体 | `com.legado.app.release` | 不覆盖 |
| 既有 Legado 变体 | `io.legado.app.releaseS` | 不覆盖 |
| 既有 Legado 变体 | `io.legato.app.refgd` | 不覆盖 |
| 既有 Legado 变体 | `io.legado.app.release` | 不覆盖 |

`scripts/check-identity.ps1` 会断言 Local+ ID 不等于以上任一 ID，也不包含账户名。

## Android 组件隔离

- ContentProvider / FileProvider authority 使用 `${applicationId}`，不冲突；
- 应用没有 `sharedUserId`；
- 没有与其他 Legado 变体同名的自定义签名权限；
- 本地数据、缓存、备份临时目录都在应用私有目录内；
- 通知渠道 ID 使用 `localplus_channel_` 前缀；
- debug 使用 `.debug` suffix，可与 Local+ release 共存。

## Deep link

Manifest 同时注册：

- `legadolp://`：Local+ 主 scheme；
- `legado://`：上游生态兼容；
- `yuedu://`：旧版兼容。

当本机同时安装上游和 Local+ 时，点击 `legado://` 可能弹出选择器。选择 Local+ 后可在系统设置中设为“始终”。如果希望链接继续进入上游，不要设默认应用。

## Web 服务

- Local+ 默认 HTTP 端口：`18222`；
- WebSocket：`18223`；
- 上游默认 `1122` / `1123`；
- 两个应用可以同时运行 Web 服务，不抢端口；
- 如果从上游备份恢复，保存的 `webPort=1122` 会被恢复；需要手动改回 `18222` 才能与上游同时运行。

## 备份与恢复

### 从上游迁移到 Local+

1. 在上游应用中导出备份；
2. 在 Local+ 中选择“恢复”并导入该备份；
3. 本地书籍文件、字体等路径如果使用 SAF URI，迁移后可能需要重新授权；
4. WebDAV 账号/密码恢复后，检查服务器与目录。

### WebDAV

- 新安装默认目录：`legado-local-plus`；
- 上游默认目录：`legado`；
- 从上游恢复配置后，目录仍是 `legado`；
- 如果希望两个应用使用同一份云端备份，可以保留 `legado`；
- 如果希望完全隔离，把 Local+ 改成 `legado-local-plus`，并把需要的备份文件复制/移动到该目录。

### 本地备份目录

上游本地备份本来就在应用私有 `filesDir/backup` 和应用专属外部目录中，因此 application ID 改变后自然隔离，不需要共享或迁移本地 `/legado` 目录。

## 更新

Local+ 只检查自己的公开发布库（legado-md3-local-plus-public）的 GitHub Release，不检查上游 Release，也不会下载 `io.legato.kazusa` 的 APK。公开发布库还没有 Release 时，手动检查更新会提示“已是最新版本”；公开库 CI 发布新版本后，应用按当前产品（core/comic）和设备 ABI 选择安装包。

## 验证命令

```powershell
# 查看已安装的相关包
adb shell pm list packages | Select-String 'legado|legato'

# 校验 Local+ APK 身份
pwsh -NoProfile -File scripts/check-apk-identity.ps1 -ApkPath <apk>

# 安装 debug（不会覆盖 release 或上游）
pwsh -NoProfile -File scripts/build-install.ps1 -Mode debug -Product core
```
