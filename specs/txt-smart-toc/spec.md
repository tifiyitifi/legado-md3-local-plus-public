# txt-smart-toc — SDD

## 背景与目标

本地 TXT 书籍目前依赖固定正则规则库和"命中数量"选规则，长书只看文件头 512KB，遇到没有现成规则的标题格式容易退化为按字数硬拆。本规格定义一个**纯端侧、零网络、零模型**的智能分章增强，提升识别率并降低误报，同时保留用户既有规则与阅读进度。

## 功能需求

| ID | 类型 | 需求（EARS + RFC 2119） | 验收标准 |
| --- | --- | --- | --- |
| REQ-1 | State | WHILE "本地智能识别"开启, THE SYSTEM SHALL 用稀疏采样覆盖文件头与全书多个窗口，而不是只看文件头 | AC-1 |
| REQ-2 | Event | WHEN 书首存在目录页且目录标题在正文命中率 ≥ 80%, THE SYSTEM SHALL 优先采用目录推导规则 | AC-2 |
| REQ-3 | Event | WHEN 文本中同一标题骨架出现 ≥ 3 次且序号基本连续, THE SYSTEM SHALL 归纳出一条标题模板规则 | AC-3 |
| REQ-4 | Event | WHEN 候选规则在样本文本上匹配行占比 > 10%、覆盖率 < 30% 或平均章长 < 200 字, THE SYSTEM SHALL 拒绝该规则 | AC-4 |
| REQ-5 | Event | WHEN 匹配只落在行内而非独占一行, THE SYSTEM SHALL NOT 将其计为章节标题 | AC-5 |
| REQ-6 | Event | WHEN `book.tocUrl` 为空且识别结果达到自动应用阈值, THE SYSTEM SHALL 写入识别规则；WHEN 规则来源为 `USER`, THE SYSTEM MUST 保留现有规则；WHEN 规则来源为 `SMART`/`LEGACY`、文件已修改且开启重判, THE SYSTEM SHALL 先用智能结果替换，识别失败时 MUST 保留现有自动规则；WHEN 来源未知且已有规则, THE SYSTEM MUST 按手动规则保留 | AC-6 |
| REQ-7 | State | WHILE "本地智能识别"关闭, THE SYSTEM SHALL 与改造前的规则选择行为一致 | AC-7 |
| REQ-8 | Event | WHEN 单章超过既有拆分阈值, THE SYSTEM SHALL 先尝试按标题二次切分，失败时 MUST 回退原有按字数拆分 | AC-8 |
| REQ-9 | State | WHILE 处理本地 TXT, THE SYSTEM MUST NOT 发起任何网络请求或调用外部模型 | AC-9 |
| REQ-10 | State | WHILE 识别派生规则, THE SYSTEM MAY 不生成分卷规则，并把卷标题当作普通章节 | AC-10 |
| REQ-11 | State | WHILE 用户在预览页查看识别结果, THE SYSTEM SHALL 展示来源、预计章数、评分与可直接应用/需确认状态 | AC-11 |
| REQ-12 | State | WHILE 本地 TXT 已有自动规则且文件未修改, THE SYSTEM SHALL 复用现有规则，不重复运行识别 | AC-12 |

## 非功能需求

- 纯 Kotlin/JVM 算法 MUST 不依赖 Android、Room、网络或文件系统，便于 JVM 单测；
- 10MB 文本的额外识别耗时 SHOULD 控制在 300ms 量级（中端机实测后再校准）；
- 识别过程 MUST NOT 把整本书解码成单个 `String`；
- 规则 MUST 由转义字面量与有界字符类构成，避免灾难性回溯；
- 识别结果 MUST 可回滚：不覆盖来源为 `USER` 的规则，也不覆盖来源未知的已有规则；来源为 `SMART`/`LEGACY` 的自动规则只在文件修改且开启重判时允许被替换，识别失败时保留原规则；检测结果其余情况仅作为预览建议；
- 新增算法代码 MUST 位于 `io.legado.app.localplus`，上游文件只保留窄集成点并登记差异。

## 验收标准

- **AC-1**：采样至少包含文件头与 8 个均匀窗口，窗口边界对齐换行；
- **AC-2**：目录页存在时，识别来源为目录页且记录命中数/总数；
- **AC-3**：`【第N章】`、`Chapter N -` 等格式能归纳出可复用正则；
- **AC-4**：正文中偶然出现的"第N"不会被判为章节；
- **AC-5**：行内匹配被过滤，只有独占一行的标题参与评分；
- **AC-6**：`tocUrl` 为空且评分 ≥ 0.65 时自动应用；`USER` 规则永不被覆盖；`SMART`/`LEGACY` 规则在文件修改且开启重判时可被智能结果替换，失败时保留；来源未知的已有规则按手动规则保留；空规则且未达阈值时回退规则库或按字数分章；
- **AC-7**：关闭开关后同一本书的章数与改造前一致；
- **AC-8**：超长章内含子标题时按标题拆分，否则保持原有按字数拆分；
- **AC-9**：本特性不引入网络依赖，测试中无 HTTP 调用；
- **AC-10**：派生规则缺少 `volumeRule` 时不影响阅读；
- **AC-11**：预览页显示"目录页/标题模板/规则库"、预计章数、评分和应用按钮；
- **AC-12**：已有自动规则且文件未修改时直接复用，不触发额外的智能识别读取；关闭"文件更新时重新识别"后文件修改也不重判。

## 范围外

- 不接入 LLM / AI API / 云端服务；
- 不引入 ONNX、ML Kit、TFLite 等模型运行时；
- 不改变在线书源 `ruleToc`、EPUB/MOBI/UMD/PDF/Markdown 的既有解析；
- 不重写 `TextFile.analyze()` 的流式切分与字节偏移模型；
- 不迁移到 `commonMain` 或新增 Gradle 模块；
- 不承诺识别完全没有标题、也没有重复结构的纯散文。

## 测试映射

| 验收标准 | JVM 单测 | Android / 构建检查 | 脚本 / 手工验证 |
| --- | --- | --- | --- |
| AC-1 | `TxtTocSamplerTest#large file samples multiple windows across the whole file`, `#utf16le windows start on code unit boundaries`, `#utf16be windows start on code unit boundaries` | `:app:compileAppCoreDebugKotlin` | 真机长书耗时 |
| AC-2 | `TxtTocDetectorTest#uses table of contents titles when present` | — | 真机目录型 TXT |
| AC-3 | `ChapterTemplateInducerTest#induces bracketed chinese heading template` | — | 真机特殊格式 TXT |
| AC-4 | `TxtTocDetectorTest#rejects prose that only contains incidental numbers` | — | 真机正文含"第N"样本 |
| AC-5 | 同上 | — | 真机行内匹配样本 |
| AC-6 | `TxtTocApplyPolicyTest#user rule survives a modified file and a confident detection`, `#automatic rule is replaced only when re-evaluation is allowed`, `#automatic rule is kept when detection fails`, `#blank rule auto applies a confident detection with its volume rule` | — | 真机首次导入 / 修改已导入文件 / 修改后智能失败 |
| AC-7 | — | 设置映射测试 | 关闭开关后对比章数 |
| AC-8 | `TxtTocDetectorTest#sub splitter recovers missed headings` | `:app:compileAppCoreDebugKotlin` | 真机超长单章 |
| AC-9 | 代码审查（无网络依赖） | `verifyConfigArchitecture` | 断网导入 |
| AC-10 | `TxtTocDetectorTest` | — | 真机卷章结构 |
| AC-11 | — | Compose 编译 | 预览页手动检查 |
| AC-12 | `TxtTocApplyPolicyTest#automatic rule is kept when re-evaluation is disabled` | 设置映射测试 | 文件修改前后对比识别次数 |
