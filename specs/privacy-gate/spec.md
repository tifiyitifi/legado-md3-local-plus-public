# privacy-gate — 需求规格

## 背景与目标

私有 fork 的开发机、账户和构建环境不能进入源码、提交信息或推送内容。门禁必须在本地和 CI 都可执行，并在推送前验证目标仓库私有。

## 功能需求

| ID | 类型 | 需求（EARS + RFC 2119） | 验收标准 |
| --- | --- | --- | --- |
| REQ-1 | Event | WHEN 代码暂存或提交, THE SYSTEM SHALL 检查新增行、文件名与提交信息 | AC-1 |
| REQ-2 | Event | WHEN 执行 push, THE SYSTEM SHALL 检查实际推送范围，包括 `--no-verify` 已提交内容 | AC-2 |
| REQ-3 | Event | WHEN 目标为 upstream, THE SYSTEM SHALL 拒绝推送 | AC-3 |
| REQ-4 | Event | WHEN 目标可见性无法验证或非 private, THE SYSTEM SHALL 拒绝推送 | AC-4 |
| REQ-5 | State | WHILE 门禁运行, THE SYSTEM SHALL 拦截 token、私钥、签名密钥与带凭据 URL | AC-5 |
| REQ-6 | State | WHILE 门禁运行, THE SYSTEM SHALL 拦截真实用户名、姓名、邮箱、手机号、设备序列号与本机绝对路径 | AC-6 |
| REQ-7 | State | WHILE applicationId 被检查, THE SYSTEM SHALL 拒绝个人标识并只允许 Local+ ID | AC-7 |
| REQ-8 | Event | WHEN 新增 keystore, THE SYSTEM SHALL 只允许 `keystore/debug.keystore` | AC-8 |
| REQ-9 | Event | WHEN 门禁自检失败, THE SYSTEM SHALL 返回独立错误码而不是报告 clean | AC-9 |
| REQ-10 | Event | WHEN PR 运行 CI, THE SYSTEM SHALL 在 privacy job 失败时阻断合并 | AC-10 |
| REQ-11 | Event | WHEN 文件名为非 ASCII, THE SYSTEM SHALL 解码后检查文件名而不是使用 Git 转义形式 | AC-11 |
| REQ-12 | State | WHILE 读取白名单, THE SYSTEM SHALL 只在匹配路径下移除精确字符串，其余内容继续检查 | AC-12 |
| REQ-13 | Event | WHEN `-Strict` 发布扫描运行, THE SYSTEM SHALL 对真实路径、真实文件名与本地数据文件失败 | AC-13 |

## 非功能需求

- PowerShell 版本 MUST 兼容 Windows PowerShell 5.1，源码保持 ASCII；
- sh 版本 MUST 使用 POSIX 语法并在 Linux CI 运行；
- 两种实现 MUST 对同一组 fixture 给出一致结果；
- 本地 deny-list MUST gitignored；
- 全量上游历史中的既有 key/JKS MUST NOT 导致所有 PR 永久失败；扫描范围为 fork 基线之后的提交。

## 验收标准

- **AC-1**：staged fixture 含违规内容时退出 1；clean fixture 退出 0；
- **AC-2**：`-Pushed -Range A..B` 能捕获范围内新增违规；
- **AC-3**：push 到 upstream 被拒绝；
- **AC-4**：origin 非 private、未知、gh 缺失或离线时拒绝；
- **AC-5**：合成 token/private key/credential URL 被拦截；
- **AC-6**：真实路径/手机号/adb serial/deny term 被拦截，stand-in 路径放行；
- **AC-7**：`io.legato.localplus` 与 `.debug` 放行，其他 ID 拒绝；
- **AC-8**：白名单 debug keystore 放行，其他 keystore 拒绝；
- **AC-9**：自检失败退出 2；
- **AC-10**：CI privacy job 非 continue-on-error，失败即红；
- **AC-11**：中文/非 ASCII 文件名命中 deny-list 时退出 1，而不是显示 Git 八进制转义；
- **AC-12**：白名单路径下的精确公开 URL 放行；同一字符串出现在其他路径仍退出 1；
- **AC-13**：`-Strict` 对真实路径、相机/书名文件名与本地数据文件退出 1，stand-in 与路径段误报不触发。

## 范围外

- 不扫描或改写 Git 历史；
- 不自动删除或轮换已泄露 secret；
- 不把本地 deny-list 上传 CI；
- 不在本阶段决定公开仓库历史策略。

## 测试映射

| 验收标准 | 脚本测试 | CI |
| --- | --- | --- |
| AC-1 | `scripts/privacy-gate-selftest.ps1` / `.sh` | `privacy.yml` |
| AC-2 | pushed-range fixture | `privacy.yml` |
| AC-3 | `check-remote-visibility.ps1` fixture | 代码审查 + pre-push |
| AC-4 | `check-remote-visibility.ps1` fixture | 代码审查 + pre-push |
| AC-5 | runtime-constructed secret fixtures | privacy job |
| AC-6 | runtime-constructed path/identity fixtures | privacy job |
| AC-7 | `check-identity.ps1` | identity job |
| AC-8 | runtime-constructed keystore fixtures | privacy job |
| AC-9 | 两种实现的自检退出码 | privacy matrix |
| AC-10 | workflow YAML | branch protection |
