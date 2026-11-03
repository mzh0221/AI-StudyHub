# AI StudyHub

面向 Java 初学者的 AI 学习助手。当前已实现 Spring AI + DeepSeek 同步聊天、SSE 流式回答、按 conversationId 保存的多轮会话、请求校验与异常提示。已接入 PostgreSQL + pgvector、PDF 上传与逐页解析、文本切分、本地 Ollama 向量化及 Top-K 检索。RAG 回答生成、前端和完整部署尚未实现。

## 本地运行

项目目标为 Java 21，使用 Maven Wrapper。首次运行需要联网下载 Maven 和依赖。

```bash
cd backend
export DEEPSEEK_API_KEY='替换为自己的密钥'
export POSTGRES_PASSWORD='替换为数据库密码'
./mvnw spring-boot:run
```

密钥通过环境变量提供，不写入 YAML、Git 或日志。IDEA 启动时，在所选 Application 运行配置的环境变量中设置同名变量。若启动报密钥缺失且 `target/classes/application.yaml` 不存在，先运行 `./mvnw process-resources`，再启动；该资源构建问题尚未确认根因。

健康检查：

```bash
curl -i http://localhost:8080/actuator/health
curl -i http://localhost:8080/api/health
```

预期返回 HTTP 200，status 为 UP。

## 本地数据库

根目录 `.env` 中设置 `POSTGRES_PASSWORD`，然后在项目根目录执行 `docker compose up -d db`。数据库名和用户名均为 `studyhub`，只向本机开放 `127.0.0.1:5432`，数据保存在 Compose 命名卷中。首次创建数据库后启用扩展：

```bash
docker compose exec db psql -U studyhub -d studyhub -c 'CREATE EXTENSION IF NOT EXISTS vector;'
```

后端读取 `POSTGRES_PASSWORD` 环境变量。Compose 会读取 `.env`，从 IDEA 启动的 Java 程序不会自动读取。本机已建立 `BackendApplication-local` 运行配置，含原有 API Key 和数据库密码，保存在被 Git 忽略的 `.run/BackendApplication.local.run.xml`；选择该配置即可启动。其他开发者需自行配置相同的环境变量。若修改 `.env` 的数据库密码，需要同步更新运行配置；对于已初始化的数据卷，仅改环境变量不会修改数据库内账号的密码。

`/actuator/health` 会触发数据库健康检查；自定义 `/api/health` 只返回应用信息。现有聊天测试排除了数据库自动配置，不依赖本地数据库；真实数据库连接另以 Actuator 检查及连接池日志验证。

## PDF 与向量检索

项目根目录执行：

```bash
docker compose up -d db ollama
docker compose exec -T ollama ollama pull bge-m3
```

后端启动时自动通过 Flyway 建表及迁移。先上传 PDF，再调用解析和向量化接口，最后检索；模型运行在本机，不需要额外 API Key。默认上传上限 10MB、切分 600 码点/重叠 100、向量 1024 维。文件保存在被 Git 忽略的 data/uploads 下。`.env.example` 列出可选模型与存储配置；IDEA 启动时这些可选项也需作为运行环境变量设置，默认值无需添加。

接口示例、30 项完整测试、真实模型结果及限制见 [Day 09–13 验收](docs/Day09-13-验收.md)。快速验证：

```bash
python3 evaluation/smoke_ingestion.py
```

该脚本上传三份仓库自生成 PDF，并调用真实本地模型，保留演示文档。当前只有开发 API，没有文档删除接口和用户鉴权。

## 聊天与流式回答

```bash
curl -i http://localhost:8080/api/chat \
  -H 'Content-Type: application/json' \
  -d '{"conversationId":"demo-a","message":"请记住我的暗号是蓝鲸742"}'

curl -i http://localhost:8080/api/chat \
  -H 'Content-Type: application/json' \
  -d '{"conversationId":"demo-a","message":"我的暗号是什么？"}'

curl -N -i http://localhost:8080/api/chat/stream \
  -H 'Content-Type: application/json' \
  -d '{"conversationId":"demo-a","message":"用三句话解释依赖注入"}'
```

同步接口返回 `{"answer":"…"}`；流式接口返回 `text/event-stream`，每段内容通过 `data:` 事件输出。`-N` 关闭 curl 输出缓冲，便于观察逐段输出。

同一 conversationId 的同步和流式接口共享历史。改用 demo-b 追问暗号，应不知道 demo-a 的暗号。历史窗口最多保存 10 条消息（不是 10 轮问答），System 提示另行保留；当前历史在内存中，重启丢失。conversationId 是客户端传入的会话标识，尚不具备用户身份授权隔离；同一会话应串行发送请求。

## 校验和错误

conversationId 必填、最长 100 字符；message 必填、不能全为空白、最长 2000 字符。

```bash
curl -i http://localhost:8080/api/chat \
  -H 'Content-Type: application/json' \
  -d '{"conversationId":"demo-a","message":"   "}'
```

预期 HTTP 400，JSON 为 `{"code":"VALIDATION_ERROR","message":"消息不能为空"}`。

| 场景 | HTTP 状态 | code |
|---|---|---|
| 字段校验失败 | 400 | VALIDATION_ERROR |
| JSON 错误或请求体缺失 | 400 | INVALID_REQUEST_BODY |
| 同步模型调用失败 | 502 | MODEL_SERVICE_ERROR |
| 未预期内部异常 | 500 | INTERNAL_ERROR |
| 其他 MVC 请求错误 | 保留原状态，如 404/405/415 | REQUEST_ERROR |

流式接口在参数校验通过后，模型失败会发送以下事件，然后结束流（HTTP 200）。即使尚未输出首段内容，也使用此约定。客户端须识别 `event: error`，不能只检查 HTTP 状态：

```text
event:error
data:{"code":"MODEL_SERVICE_ERROR","message":"模型服务暂时不可用，请稍后重试"}

```

开始推流前的参数或 JSON 校验错误返回 HTTP 400 + JSON。日志记录调用模式、耗时、结束状态或异常类型，不记录问题、回答、会话编号、密钥和上游异常正文。当前没有额外配置应用级模型超时策略。

## 自动化验收

```bash
cd backend
./mvnw test
```

默认测试使用模拟模型及占位密钥，不需要真实 API Key，也不发出模型网络请求；数据库集成测试默认跳过，按 Day 09–13 验收文档可开启。覆盖健康接口、同步响应、请求校验、JSON 格式错误、模型异常、流式事件、流中途失败、会话历史和历史淘汰。真实模型回答质量和逐段到达仍以手工 curl 验收为准。

开发计划见 [56 天计划](docs/AI-StudyHub-开发计划.md)，第一周验证记录见 [第一周验收](docs/第一周验收.md)。
