# AI StudyHub 教学开发约定

## 计划与目标

- 以 `docs/AI-StudyHub-开发计划.md` 的 56 天计划为主线，目标为 2027 年寒假 AI 应用开发实习准备可展示项目。
- 技术路线：Java 21、Spring Boot、Spring AI、DeepSeek Chat、PostgreSQL + pgvector、PDFBox、Vue 3 + TypeScript、Docker Compose。
- 以实际验收推进，不按日历强行跳进度。优先完成 RAG 主链路、可追溯引用、评测和部署；复杂 Agent 与界面美化可后置。

## 教学方式

- 使用中文，按初学者能理解的节奏带用户亲手开发。先解释本步目标与必要概念，再提供一小步可操作的代码或 IDEA 操作，最后说明验证方法和预期结果。
- 用户说“下一步”时，承接最近未完成的验收，不一次性实现后续整周内容。用户明确要求代写、排错或执行时，按其要求操作。
- 结合本项目解释原理，帮助用户理解 Controller、Service、DTO、依赖注入及后续 AI 开发概念。
- 区分“已给出教程”“代码已实现”“已验证通过”；仅有示例或讲解不能标记完成。
- 继续教学前核对当前代码和用户反馈；阶段结束时记录实际进度及下一步。没有明确确认或可核查结果，不勾选计划中的验收项。
- 不虚构功能、评测数据或优化幅度；密钥使用环境变量，不写入仓库。

## 衔接记录（2026-10-23）

- 已读取用户指定会话 `codex://threads/01a1620f-67ba-7ad0-9e79-b97e1c4bedfe` 的本地聊天记录，并核对当前代码。
- 用户已确认 Spring Boot 启动、`/actuator/health` 返回 `UP`、`/api/health` 返回 JSON，以及 `HealthResponse` DTO 改造跑通。
- 已核对 `HealthService` 和 Controller 构造方法注入实现，并存在提交 `29a2b06 refactor: introduce health service with constructor injection`。已讲解 `private final`、`this` 和三层职责；用户回复“ok”，本轮未另行运行接口验收。
- 下一教学步：Day 03 接入 DeepSeek，先指导用户修改 Maven 依赖并重新加载；尚未代改依赖或配置密钥。
- 已查阅 Spring AI 官方入门与 DeepSeek 文档：Spring AI 2.0.x 支持当前 Spring Boot 4.1.x，文档列出稳定版本 2.0.2；采用 BOM 与 `spring-ai-starter-model-deepseek`。继续接入时以实际依赖解析和运行结果验证。
- 后续已核对 BOM/Starter 已配置、IDEA 已导入 backend 模块；YAML 已使用 `${DEEPSEEK_API_KEY}`，用户确认环境变量已保存。尚未验证真实模型调用。
- 已提供 `ChatService` 教学代码，尚未核对是否实现；接下来核对 Service，再教学 HTTP 聊天接口。
- 模型名纠正：DeepSeek 官方 API 文档 https://api-docs.deepseek.com/ 当前明确推荐 `deepseek-flash`；`deepseek-v4-flash` 是仍被接受的旧名称。用户现有 `deepseek-flash` 正确，勿再按 Spring AI 文档中的旧示例要求改名。
- 最新验收：已核对 `ChatService`、`ChatController`、`ChatRequest`、`ChatResponse` 实现；用户在浏览器 Console 发送 POST `/api/chat`，截图显示 HTTP 200，响应 `answer` 为模型对依赖注入的回答。Day 03 聊天主链路已验证通过。
- 空消息校验已通过：用户发送 `message: "   "`，浏览器返回 HTTP 400，与 `@Valid` / `@NotBlank` 校验预期一致。
- 已核对本阶段提交存在：`68bc2f8 feat: add DeepSeek chat API with request validation`。
- 2026-10-24：用户希望先从总体到细节学习 Spring AI。本轮结合现有 Controller、Service、DTO 讲解 Spring AI 的位置、ChatClient / ChatModel、自动配置与依赖注入、请求与响应链路；未新增业务功能。之后承接 Day 04 Prompt 与模型参数实践。
- 2026-10-24 启动排错：IDEA 当前 Application 配置已设置密钥，但 `backend/target/classes/application.yaml` 缺失，启动报 `DeepSeek API key must be set`。执行 `./mvnw process-resources` 恢复资源后，通过原 IDEA 配置启动成功；GET `/api/health` 实测返回 UP。若清理输出后复发，检查 IDEA 资源构建和启动前 Build 任务，不要反复要求重新输入密钥。
- Day 04 Prompt 对比已验收：用户分别提供初学者教学与面试回答两组真实模型输出，固定问题“什么是依赖注入？”，第二组按三要点回答、无类比及代码，明显更短。结果与局限已记录于 `docs/Prompt-对比实验.md`。
- 已核对 `ChatService` 使用 `builder.defaultSystem(...)` 设置学习助手规则，用户提供了成功返回的模型回答。已讲解 Token、上下文窗口、Temperature 概念，尚未进行参数对比实践。
- `ChatRequest` 已加入 `@Size(max = 2000)`；用户发送 `"好".repeat(2001)` 实测返回 HTTP 400，超长消息校验通过。下一步完成本阶段 Git 提交并核对；参数实践尚未验收，不自动推进至 SSE。
- 后续已核对提交 `ea2b923 feat: configure learning assistant prompt and limit chat input`；实验记录和 AGENTS.md 尚未提交。
- Temperature 实验收到两组真实输出，但发现配置 `type:disabled` 缺少空格，无法确认非思考模式已生效，不将输出差异归因为 Temperature。用户明确表示已学会、要求进入下一项，尊重此决定，继续 Day 05 SSE，不要求重做该实验。
- Day 05 起点：当前 Service 只有同步 `chat()`，Controller 只有 POST `/api/chat`。先教学新增 `Flux<String> streamChat(String message)`，再添加 SSE HTTP 接口并验收流式输出；目前尚未实现或验收流式功能。
- 用户随后明确要求今天不开始 Day 05，明天再做。已给出的流式方法仅为教学示例，不代表实现或验收。今日到此结束；下次先核对代码，再从 Day 05 的 Flux / SSE 基础开始。
- 2026-10-26：已核对 `ChatService.streamChat()` 返回 `Flux<String>`、POST `/api/chat/stream` 声明 `text/event-stream` 并复用请求校验。用户提供 curl 真实结果：HTTP 200、Content-Type 为 text/event-stream、多个 data 事件，并明确确认内容陆续出现。Day 05 流式响应验收通过，计划对应项已勾选；尚未核对本阶段 Git 提交。当前继续解释 curl 命令与 HTTP 请求各部分，下一步收尾提交，再进入 Day 06 多轮会话。
- 本次启动排错：再次确认 `target/classes/application.yaml` 缺失，执行 Maven process-resources 成功恢复；用户随后确认启动成功。IDEA workspace 中存在 Application 和临时 Spring Boot 两个同名配置，前者显式保存密钥环境变量，后者没有；最后核对选中的是 Application。尚未确认资源缺失的底层原因，也未验收持久修复，不将运行配置差异直接认定为本次故障根因。
- 2026-10-27 Day 06：已核对 ChatRequest 增加非空且最长 100 字符的 conversationId；Service 配置 MessageWindowChatMemory（maxMessages=10）与 MessageChatMemoryAdvisor，同步和流式方法均按 conversationId、message 顺序接收参数，Controller 已传通。已讲解参数声明与按位置传参，修正漏声明及同类型参数顺序反转。
- 用户提供真实 curl 结果：同步会话 A 记住并回答“蓝鲸742”，新会话 B 表示不知道；独立流式会话记住并正确回答“开发一个 PDF 知识库”，均返回 HTTP 200。Day 06 的连续追问与会话隔离验收通过；10 条历史窗口配置已核对，淘汰边界尚未单独运行测试。记忆保存在进程内，重启丢失；尚未实现用户授权隔离。已同步 Day 05/06 计划勾选。下一步由用户完成本阶段 Git 提交并核对，之后再开始 Day 07 异常处理、日志与本周验收。

- 2026-11-03：用户要求一次性直接完成此前内容，本轮按此前 W1 未完成收尾执行；已确认 Day 05/06 提交 `01bdb7c feat: add conversation memory to chat APIs`，未按日历跳到 W2。
- Day 07 已实现：GlobalExceptionHandler 统一参数/JSON/MVC/内部异常提示，同步模型错误返回 502；ChatService 包装模型异常、记录模式/耗时/异常类型；SSE 保留 data 文本事件并在模型失败时发送命名 error 事件；应用日志不记录输入、回答、密钥和上游异常原文，并关闭 Spring AI MessageAggregator 原文异常日志。
- 已通过 Maven test：14 tests，0 failures，0 errors，包含 Boot MVC 接口、中文 SSE 字节、流前/流中模型错误、请求校验、实际 ChatClient + 模拟 ChatModel 的历史传入/会话隔离/旧历史淘汰。上下文测试使用占位密钥，无真实网络模型请求。运行环境为 JDK 24.0.2，编译 release 21；未验证 JDK 21 运行环境。Maven Wrapper 在沙箱内缓存路径写入失败，最终使用已缓存的同版本 Maven 3.10.0 执行测试。
- README 已按实际功能重写，新增 `.env.example`、根目录密钥文件忽略规则与 `docs/第一周验收.md`。W1 全部勾选依据此前真实验收 + 本轮自动化结果；Temperature 实验仍无有效因果结论，IDEA 资源缺失根因和用户身份授权隔离仍未解决。本轮未重新调用 DeepSeek。
- 下一教学步为 Day 08 PostgreSQL + pgvector 数据库准备；开始前先核对 Docker 环境。W2 及之后仍未实现，不因日期自动标记完成。

- 2026-11-03 Day 08：用户要求先由其亲手操作，已指导创建 compose.yaml、.env 并成功启动 pgvector/pgvector:0.8.7-pg17；用户提供 psql 真实结果，vector 扩展版本 0.8.7。数据库 studyhub、用户 studyhub，本机 127.0.0.1:5432，命名卷持久化。用户已手动添加 JDBC Starter 和 PostgreSQL runtime 驱动。
- 用户随后授权代为完成当前数据库连接配置，并明确禁止 Computer Use；后续不要使用电脑界面工具。已添加 spring.datasource URL/用户名/密码变量，并创建被 Git 忽略的本机 BackendApplication-local 运行配置，IDEA 已识别含 DEEPSEEK_API_KEY、POSTGRES_PASSWORD；原 BackendApplication 配置保留。独立配置含本机密钥，不读取展示、不提交。曾试写 workspace 配置未被运行中的 IDE 采纳，已撤回该密码变更，改用独立配置。
- 已通过 IDEA build 和 Maven 14 项测试；现有聊天测试排除数据库自动配置，保持不依赖外部数据库。已通过 BackendApplication-local 启动后端，GET /actuator/health 与 /api/health 均 HTTP 200、UP；运行日志显示 HikariPool 新增真实 org.postgresql.jdbc.PgConnection，确认 Java 后端已连通数据库。未调用真实模型。数据库连接配置和验证已完成；文档/Chunk 元数据表尚未设计，Day 08 暂不整项勾选。下一步教学表结构设计，然后再进入上传。

- 2026-11-03：用户授权直接创建 documents 表。已新增 `docs/sql/01-create-documents.sql`，确认 public.documents 原先不存在后执行成功；通过 psql `\d documents` 核对 id/filename/file_size/status/created_at 五字段、UUID 与时间默认值、主键及大小/状态约束。未插入业务数据。下一步为 document_chunks 表设计与创建，Day 08 尚未整项完成。

- 2026-11-03：用户授权直接创建 document_chunks 表。已新增并执行 `docs/sql/02-create-document-chunks.sql`，psql 实测六字段、主键、(document_id, chunk_index) 唯一约束、页码/序号/文本校验和引用 documents 的 ON DELETE CASCADE 外键正确。回滚事务中实测重复序号、不存在的文档、0 页码均被拒绝，删除本次临时文档后片段被级联删除；事务已回滚，未保留测试数据。结合此前数据库连接与 vector 扩展验收，Day 08 已完成并勾选。向量字段待 Embedding 模型及维度确定后添加；当前设计按页切分，一片段对应一页。
- 下一步先完成 Day 08 Git 收尾（当前建表脚本、Compose、数据库连接等尚未提交），再教学 Day 09 PDF 上传。用户说“下一步”时按小步教学；明确要求“你来做”时可代为执行当前步骤。继续遵守不使用 Computer Use 的要求。

- 2026-11-03：用户要求“直接完成到今天的任务”，按今天对应 Day 13 执行 Day 09–13，并授权整理本阶段提交。询问 Embedding 偏好后未收到选择，在给出默认方案并留出回复时间后采用本机 Ollama，不依赖新增 API Key；通过 Compose 官方镜像启动 CPU 版服务、下载 bge-m3（约 1.2GB），当前 Ollama 0.40.14、模型 ID 790764642607。未使用 Computer Use，未请求收费聊天模型。
- 已实现 DocumentController/Service/Repository：PDF multipart 上传、类型/大小/文件头/结构校验、UUID 文件存储、元数据列表/详情；PDFBox 3.0.8 按页提取并保留原始页码，处理损坏/加密/无文本；600 Unicode 码点、100 重叠按页切分，保存页内起止偏移。Flyway V1/V2 接管并增量迁移现有表，支持新空数据库；以后用迁移管理结构，不要反复执行 docs/sql 原始脚本。
- 已实现本地 Ollama Embed 批处理、响应数量/维度/有限非零值检查、120 秒超时、网络/429/5xx 有限重试；全部向量准备好后事务写入，失败回到 PARSED 可重试。PostgreSQL 使用 pgvector 精确余弦 Top-K；返回真实文档/文件名/页码/原文/分数，按模型及维度过滤，可指定 documentIds（省略为全部 READY，空数组为空）。暂无身份授权隔离。
- 实际验收：最终 Maven package 30 tests、0 failures、0 errors、0 skipped；其中 7 项 API 集成测试使用真实 PostgreSQL，Embedding 异常测试使用替身。IDEA Build 通过，无编译警告；JDK 24.0.2 运行、release 21 编译，仍未验收 JDK 21 运行。三份可复现自生成 PDF 保存在 evaluation/fixtures，每份 3 页（第 2 页空白），真实上传解析后各 2 片段并全部生成 1024 维向量；三个中文查询均命中预期原文与正确页码，真实上传超限 413、伪 PDF 415、检索范围校验通过。完整结果 evaluation/results/Day09-13-smoke.json，运行脚本 evaluation/smoke_ingestion.py；结果只代表小样本功能测试，不声称准确率或性能提升。
- 已更新 README、.env.example、Day09-13 验收记录及计划勾选；本机 .env 和 BackendApplication-local 密钥配置仍被 Git 忽略。后端已用该配置在 8080 启动，数据库和 Ollama 正在运行，三份 READY 演示文档留存。Day 09–13 已完成；Day 14 未完成，下一步是删除原文件/向量清理及摄取闭环。无 OCR、后台处理/崩溃恢复、前端、用户鉴权、RAG 生成或固定集评测；不要把这些写为已实现。
