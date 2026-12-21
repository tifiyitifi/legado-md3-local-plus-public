# Local+ 开发流程（SDD / TDD / BDD）

本页只定义 **Local+ fork 自己新增或修改的行为**。上游已有功能继续遵循上游 `AGENTS.md`，不重复建立规格。

## 1. 目录约定

```text
specs/<feature>/spec.md          # 需求、验收、范围外、测试映射
features/<flow>.feature          # Gherkin 用户场景
features/README.md               # 场景 -> 测试映射表
app/src/main/java/io/legado/app/localplus/  # Local+ 生产代码
app/src/test/java/io/legado/app/localplus/   # JVM 单测
app/src/androidTest/java/io/legado/app/localplus/ # Android 行为测试
docs/upstream-divergence.md      # 每处上游改动
```

## 2. SDD：先写“要什么”

`spec.md` 至少包含：

1. 背景与目标；
2. 功能需求表：ID、EARS 句式、RFC 2119 关键词；
3. 非功能需求；
4. 验收标准；
5. 明确的范围外；
6. 每条验收标准对应的测试或手工验证。

推荐句式：

- `WHEN <触发>, THE SYSTEM SHALL <响应>`
- `WHILE <状态>, THE SYSTEM SHALL <响应>`
- `IF <异常>, THEN THE SYSTEM SHALL <响应>`
- `WHERE <可选能力>, THE SYSTEM SHALL <响应>`

关键词使用 `MUST`、`MUST NOT`、`SHOULD`、`MAY`。规格只写可观察行为，不写 Gradle、类名等实现细节。

## 3. TDD：先写会失败的测试

1. 从 spec 选一个验收标准；
2. 写最小失败测试；
3. 运行并确认失败原因就是该验收标准；
4. 写最小实现；
5. 运行通过；
6. 重构并保持通过。

测试分层：

| 逻辑 | 位置 |
|---|---|
| 纯 Kotlin、JSON 解析、版本/身份规则、端口/目录常量 | JVM 单测 |
| Room、Context、资源、Manifest、通知渠道、安装行为 | instrumented test / 构建检查 |
| 隐私脚本、identity 脚本 | 脚本自检 + fixture 测试 |
| 必须真机且 CI 无法稳定复现 | `@manual`，写入手工验证清单 |

覆盖率：

- `io.legado.app.localplus.*` line coverage **MUST** ≥ 80%；
- 上游代码先生成报告，不设门槛，避免为历史债务阻断 fork；
- 新功能覆盖率不能靠排除新代码来达标。

## 4. BDD：场景必须映射到真实证据

`features/*.feature` 示例：

```gherkin
Feature: Local+ build identity
  Scenario: About shows the build identity
    Given the app is installed from a Local+ APK
    When I open About and tap Build info
    Then I MUST see the product identity, version, Git SHA and variant
```

规则：

- 每个 scenario **MUST** 带 `@unit:`、`@android:` 或 `@manual:` 标签；
- `features/README.md` **MUST** 把场景映射到测试类/方法；
- 标签引用的测试文件/方法必须存在；
- 未实现流程不写“已完成”的 Gherkin；放进 spec 的“范围外/后续阶段”；
- Gherkin 是文档和映射层，不引入第二套 Cucumber 运行时。

## 5. 提交与分支

- 分支：统一在 `localplus/dev1` 开发，不再按切片新建分支；
- 不在 `main` 直接提交；
- Conventional Commits：

```text
feat(localplus): ...
fix(localplus): ...
docs(localplus): ...
test(localplus): ...
build(localplus): ...
ci(localplus): ...
chore(upstream): merge upstream/main
```

- 一个提交只完成一个可验证切片；
- 改上游文件时，同提交更新 `docs/upstream-divergence.md`；
- 提交前运行隐私门禁、相关测试和 `git diff --check`；
- push 前运行 `scripts/privacy-gate.sh pushed` 或 `privacy-gate.ps1 -Pushed`；pre-push hook 会校验远端可见性，并限制公开库只接受发布相关 ref。

## 6. PR 清单

- [ ] spec 已写或更新；
- [ ] 先失败后通过的测试存在；
- [ ] Gherkin 场景与测试映射已更新；
- [ ] Local+ 新代码在 `io.legado.app.localplus`；
- [ ] 上游文件改动已登记 divergence；
- [ ] 隐私门禁通过；
- [ ] identity 检查通过；
- [ ] 相关 JVM / instrumented 测试通过；
- [ ] debug APK 构建并通过 APK 身份检查；
- [ ] 如实记录未验证的真机/外部服务项。

## 7. 与上游协作

1. `git fetch upstream`；
2. 在 `localplus/dev1` 上执行 `git merge upstream/main`；
3. 解决冲突时优先保留上游行为，只重新应用 Local+ 身份/构建覆盖；
4. 跑 identity、privacy、测试和 assemble；
5. 更新 divergence；
6. 发布时把 `localplus/dev1` 快进合并到 `main`。
