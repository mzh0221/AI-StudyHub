# AI StudyHub

AI StudyHub 是面向不同学科的通用学习助手。可以自由提问、学习解题方法与制定复习计划，也可以上传课程资料，进行带来源的问答和练习。

## 功能

- **资料库**：层级文件夹、重命名与移动、批量移动资料、文件名搜索、状态筛选、PDF、Word、PowerPoint和Markdown上传与处理重试。
- **文本与图片识别**：PDFBox按页提取PDF文字，扫描PDF用本地Tesseract识别中英文；Apache POI读取Word正文/表格和PowerPoint幻灯片文字。
- **引用定位**：PDF按页码、Word/Markdown按正文块、PowerPoint按幻灯片编号追溯；Office与Markdown支持提取文本预览和原文件下载。
- **向量检索**：bge-m3生成1024维向量，pgvector按文档范围执行精确余弦Top-K检索。
- **资料问答**：根据检索片段生成回答，展示文件、页码和原文片段，支持SSE与证据不足拒答。
- **学习对话**：按文件夹选择资料，Markdown回答与可点击引用、宽屏并排核对原文；独立输入草稿、复制与导出对话。
- **知识自测**：先选择答案再提交判分，查看解释和来源，可重新练习；练习进度随当前标签页对话保存。
- **上传反馈**：拖入文件、逐文件处理记录、单独重试与取消排队，成功资料可直接开始学习。
- **聊天记忆**：普通聊天及Agent每会话最多10条消息，最多200个会话，闲置2小时过期。
- **练习题与工具**：资料搜索、结构化单选题生成，每轮最多4次工具调用；按执行展示题目与来源。
- **执行记录**：PostgreSQL保存最近2000条Agent执行审计，可按runId查询。
- **工程验证**：每IP每分钟120次请求限制、异常脱敏、自动化测试和固定题集评测。

## 本地环境

| 组件 | 地址或目录 |
|---|---|
| 前端 | http://127.0.0.1:5173/ |
| 后端 | http://127.0.0.1:8080/ |
| PostgreSQL | 127.0.0.1:5432，studyhub |
| Ollama | 127.0.0.1:11434，bge-m3 |
| 上传文件 | backend/data/uploads/ |
| OCR语言包 | backend/data/ocr/tessdata/ |

项目编译目标为Java 21，本机验证环境为JDK24.0.2、Node26、Python3和Docker Desktop。

## 准备环境

在项目根目录创建`.env`，填写`POSTGRES_PASSWORD`和`DEEPSEEK_API_KEY`。数据库密码需与创建数据库时一致。

```sh
cp .env.example .env
docker compose --profile embedding up -d
docker compose exec ollama ollama pull bge-m3
```

准备本地OCR：

```sh
# macOS；Linux通过系统包管理器安装Tesseract
brew install tesseract
python3 scripts/setup_ocr.py
```

OCR安装脚本下载固定版本的中英文语言包并校验SHA-256。数据库结构由`backend/src/main/resources/db/migration/`中的Flyway迁移管理。

构建应用：

```sh
cd backend
./mvnw package
cd ../frontend
npm ci
cd ..
```

## 启动与停止

IDEA选择 **BackendApplication-local**，工作目录为`$PROJECT_DIR$/backend`，端口8080。也可以在项目根目录使用命令行启动：

```sh
python3 scripts/backend.py
```

另开终端启动前端：

```sh
scripts/frontend.sh
```

打开 http://127.0.0.1:5173/ 。健康检查：http://127.0.0.1:8080/api/health 。

停止后端：

```sh
python3 scripts/stop_backend.py
```

IDEA与命令行共用8080，切换启动方式前先停止运行中的后端。前端在所属终端按Ctrl+C停止。

在“资料库”按课程或章节新建文件夹，进入文件夹后上传PDF、Word、PowerPoint或Markdown。等资料“已就绪”，点击“学习”或勾选多份资料“开始学习”，进入“学习对话”。对话内可提问、生成练习、综合复习并核对引用原页；选择“自由提问”可直接交流通用知识。切换学习资料会开启独立对话，最近对话可从侧栏返回。CPU图片识别和向量化需要等待；失败时点击“继续处理”。

文件夹支持最多8层，资料可批量移动到指定文件夹或“未分类”。删除不含子文件夹的文件夹后，其中资料保存在“未分类”。完整操作见 [前端使用说明](docs/前端使用说明.md)。

## 验证与评测

```sh
# 后端集成测试、Python测试、前端测试、类型检查与生产构建
python3 scripts/verify.py --integration
# 真实模型端到端验收
python3 evaluation/local_acceptance.py
# 固定题集检索评测
python3 evaluation/retrieval_benchmark.py
python3 evaluation/retrieval_benchmark.py --rerank --output rerank.json
# 切分参数比较
python3 evaluation/chunk_experiment.py
```

最近完整验证：后端98项、前端49项、Python6项测试通过，TypeScript检查和生产构建通过。结果与定义见 [验收](docs/本地交付验收.md) 和 [评测报告](docs/RAG-Evaluation-Report.md)。

检索评测使用三份短PDF、30个问题，属于小样本。OCR中的公式和图表需要对照原页核实；引用编号校验用于检查来源对应关系，回答内容仍需核对。

## Docker编排配置

仓库提供前端、后端、数据库和模型服务的编排配置：

```sh
docker compose -f compose.yaml -f compose.app.yaml --profile embedding up -d --build
```

前端入口为8088，后端容器使用8080。容器文件位于独立卷`/app/data/uploads`。完整镜像构建及首次启动待验证；本机启动方式已有实际验收。

## 目录与说明

| 目录 | 内容 |
|---|---|
| backend/src | Java实现、配置、Flyway迁移和测试 |
| backend/data | 本机文件、OCR模型、日志与备份，Git忽略 |
| frontend | Vue、TypeScript、SSE、前端测试与构建配置 |
| scripts | 环境准备、启动、停止与验证 |
| evaluation | 样例、固定题集、评测脚本与原始结果 |
| docs | 开发、接口、架构、运维与面试材料 |

[本地开发环境](docs/本地开发环境.md) · [用户体验与使用流程](docs/用户体验检查与改进.md) · [文档索引](docs/README.md) · [API](docs/API.md) · [系统架构](docs/系统架构.md) · [支持的文件格式](docs/文件格式与识别.md) · [OCR](docs/OCR识别.md)
