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


## 协作与说明

- 只依据当前代码、配置和可核查结果说明项目，用现状组织文档和回答。
- 使用现有功能、路径和运行方式讲解，面试材料应与源码对应。
- 按用户要求在本地开发和验证，不使用Computer Use或电脑界面工具。
- 凭据放在环境变量或被Git忽略的本机配置中，不展示或提交。
- 不自动提交仓库中已有的用户修改；测试、文档和代码完成状态分别记录。

## 当前配置

- 后端8080，前端5173，Vite代理/api和/actuator到8080。
- IDEA运行BackendApplication-local，主类com.itmzh.backend.BackendApplication，模块backend，工作目录$PROJECT_DIR$/backend；本机绑定127.0.0.1。
- scripts/backend.py读取.env和本机IDEA配置后启动，scripts/stop_backend.py核对项目身份后停止。前端使用scripts/frontend.sh。
- PostgreSQL：127.0.0.1:5432，studyhub；Ollama：127.0.0.1:11434，bge-m3，1024维。
- 本机上传原文件在backend/data/uploads，OCR模型在backend/data/ocr/tessdata，日志和备份在backend/data内；这些目录被Git忽略。
- .run/BackendApplication-local.run.xml已配置模型与数据库环境变量，文件被Git忽略。
- 页面与API直接访问；ApiRequestFilter保留路径一致的限流和响应头处理，每来源IP每分钟120次。
- 当前使用JDK24.0.2编译release21，Node26；JDK21运行及完整容器首次启动待独立验收。
- 启动前核对端口和服务状态，不假定任何进程正在运行。环境说明见docs/本地开发环境.md。

## 已实现

- Spring Boot Controller/Service/DTO、构造方法注入、请求校验、统一异常与脱敏日志。
- Spring AI ChatClient连接项目配置的deepseek-flash；普通聊天支持同步/SSE和进程内记忆。
- PDF/doc/docx/ppt/pptx/md上传校验、UUID与真实扩展名存储、查询、解析、切分、状态、重试与文档清理。数据库结构由Flyway管理。
- MarkdownParser支持UTF-8 .md、BOM及CRLF，按正文块引用、保留围栏代码空行；复用切分、Embedding、检索、正文预览及下载。前端文件选择、拖入和MD来源已同步。
- DocumentParser分派PDF、Office与Markdown解析；Apache POI 6.0.0提取Word正文段落/表格、PPT幻灯片文字。Word正文块与幻灯片编号用于来源定位，SearchHit提供locationLabel。Office正文预览按片段偏移去重建文本，原文件按真实MIME和文件名下载。
- Office每份10MB，压缩内容64MiB/4096条目、文本200万码点、Word5000正文块/PPT200张、嵌套深度限制；Office纯图片内容可导出PDF走OCR。
- PDFBox按页提取文字；Tesseract识别无文字且含图片的PDF页，支持chi_sim+eng。页码和提取/识别文字偏移用于追溯。
- OCR使用240DPI、单页1200万像素上限、30秒子进程超时、文档300秒预算、100个图片页上限、单进程并发、临时清理；公式与图表需核对原页。
- 600 Unicode码点、100重叠按页切分；本地Embedding批处理、响应检查、有限重试，全部准备成功后事务写入。
- JDBC执行pgvector精确余弦Top-K，按READY、模型/维度、文档ID过滤，返回文件、页码、原文和分数。
- RagService组织检索、证据上下文、生成、来源编号检查和拒答；同步及sources/token/done/error流式协议。RAG按单次问题检索。
- searchDocuments/generateQuiz工具由模型选择，服务端固定文档范围，每轮最多4次调用；同轮共享递增来源编号，前端按执行保留题目与来源。
- 题目DTO校验题数、选项、答案索引、非空字段和引用；Agent审计持久化至PostgreSQL，保留最近2000条。
- 普通聊天及Agent每会话最多10条消息，最多200会话，2小时过期；记忆为进程内，审计独立持久化。
- 前端回答使用Markdown与净化，可点击引用并在宽屏并排高亮原文；QuizPractice先作答后判分，作答按Message及工具执行区分保存；会话保存独立草稿并可复制/导出。
- 上传支持拖入、逐文件阶段与错误、取消等待项及单文件继续处理；资料选择器支持文件夹过滤与批选；DOM测试使用jsdom。
- Vue3/TypeScript工作空间为资料库与学习对话：层级文件夹、批量移动、搜索筛选、固定资料范围、问答/练习/复习和引用原页；sessionStorage保留最近12段对话、每段最后40消息。
- Flyway V5管理document_folders与documents.folder_id；结构写事务检查同级重名、环和8层深度，批量移动事务回滚，删除叶子文件夹后资料移到未分类，文档UUID/原文件/向量保持关联。
- 固定30题合成评测集、检索/LLM重排序和两组切分实验；Docker/CI配置、本地脚本、接口和面试材料。

## 验证证据

- 最近完整verify：后端98项、前端48项、Python6项通过，TypeScript与生产构建通过；数据库集成测试真实连接本地PostgreSQL。
- 真实业务记录含三份文本PDF、15个RAG问题、10个工具案例、SSE及清理；原始结果在evaluation/results。
- 32页扫描样例得到87片段并生成1024维向量，查询CDMA码片序列Top1为第1页；OCR与切分69.189秒、Embedding32.920秒，仅为单次功能冒烟。
- 30题含24道有答案、6道无答案，素材仅六条短事实。基线Recall@5=1、MRR约0.9792，LLM重排本轮MRR=1但更慢，不外推通用准确率。
- 600/100与300/50在该短语料上得到相同六片段，不能据此判断参数优劣。
- 现有4份PDF通过文件校验与真实HTTP读取；8080健康、前端代理、重复启动提示、停止脚本及数据库备份读取已验证。
- 浏览器完整交互/视觉回归、容器首次启动、口头讲解和Agent连续请求专项测试按实际验收推进，不自动勾选。
- 详细说明：docs/本地交付验收.md、docs/RAG-Evaluation-Report.md、docs/OCR识别.md、docs/面试项目讲解手册.md。

## 后续衔接

- 用户正在整理和理解项目，教学先核对当前运行及理解程度，再围绕PDF到带引用回答的全过程讲解。
- 文档按现状维护，功能、参数、端口、目录与源码一致；保留测试与模型实测的区别。
- 最近工作为支持Markdown上传读取。后端98项、前端48项（19项DOM交互）、Python6项及生产构建通过；MD的数据库集成使用真实PostgreSQL和Embedding替身，未请求真实模型。见evaluation/results/markdown-verification.json。
- 8080/5173现有进程未改动。启用新MD接口需在IDEA重启最新后端，前端刷新；浏览器视觉验收仍按实际推进。支持范围见docs/文件格式与识别.md。
