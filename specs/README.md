# Local+ 规格模板

```markdown
# <feature> — SDD

## 背景与目标
一句话说明用户问题与目标。

## 功能需求
| ID | 类型 | 需求（EARS + RFC 2119） | 验收标准 |
| --- | --- | --- | --- |
| REQ-1 | Event | WHEN <触发>, THE SYSTEM SHALL <响应> | AC-1 |

## 非功能需求
- 性能、隐私、可维护性、跨机器一致性等。

## 验收标准
逐条可验证判据。

## 范围外
明确本阶段不做什么。

## 测试映射
| 验收标准 | JVM 单测 | Android 测试 | 脚本/手工验证 |
| --- | --- | --- | --- |
| AC-1 | `Class#method` | `Class#method` | command |
```

约束：

- 使用 `MUST`、`MUST NOT`、`SHOULD`、`MAY`；
- 一条需求只描述一个可观察行为；
- 不写 Gradle 任务名、类名等实现细节到需求正文；
- 没有真实测试的验收标准不得标记完成。
