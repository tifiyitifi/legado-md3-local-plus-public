# 上游同步 Runbook

## 原则

- `upstream` 只读，push URL 为 `DISABLED`；
- `main` 保持可合并 `upstream/main`；
- Local+ 新代码集中在 `io.legado.app.localplus` 与 `app/localplus.gradle.kts`；
- 每处上游改动登记 `docs/upstream-divergence.md`；

## 本地同步

```powershell
git fetch upstream --prune
git switch localplus/dev1
git merge --no-ff upstream/main
```

冲突处理顺序：

1. 先看上游是否已经提供相同能力；有则删除 Local+ 重复实现；
2. 身份/构建覆盖尽量保留在 `localplus.gradle.kts`；
3. Manifest/字符串/设置默认值只重新应用最小身份差异；
4. About 入口保持 additive；
5. 检查上游 CI workflow 是否重新引入发布/自动同步行为。

验证：

```powershell
pwsh -NoProfile -File scripts/check-identity.ps1
pwsh -NoProfile -File scripts/privacy-gate.ps1 -All
pwsh -NoProfile -File scripts/check-divergence.ps1
.\gradlew.bat :app:compileAppCoreDebugKotlin --no-configuration-cache
.\gradlew.bat :app:assembleAppCoreDebug --no-configuration-cache
pwsh -NoProfile -File scripts/check-apk-identity.ps1 -ApkPath <apk>
git diff --check
```

最后更新 `docs/upstream-divergence.md`，发布时把 `localplus/dev1` 快进合并到 `main`。

## CI 自动报告

`.github/workflows/upstream-sync.yml` 每周运行：

1. fetch `upstream/main`；
2. 建临时分支尝试 `git merge --no-commit --no-ff`；
3. 有冲突：开 issue，列出冲突文件；
4. 无冲突：推 `sync/upstream-YYYYMMDD`，开 draft PR；
5. 不自动合并、不自动 push `main`。

## 上游 PR

如果修复是通用的：

1. 仅当用户明确要求提上游 PR 时，才从 `upstream/main` 准备干净分支；日常开发一律留在 `localplus/dev1`；
2. 只带通用修复与测试；
3. 移除 Local+ 身份、隐私脚本、私有 CI 和本机内容；
4. 跑上游要求的验证；
5. 向上游提 PR。
