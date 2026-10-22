# AI StudyHub

AI StudyHub 项目目录。当前后端是可启动的 Spring Boot 基础工程；前端、RAG、Agent 和评测模块仍是预留结构。

```text
ai-studyhub/
├── backend/             Spring Boot 后端
├── frontend/            Vue 3 前端预留目录
├── evaluation/          RAG 评测预留目录
├── docs/                架构文档
├── docker-compose.yml
├── .env.example
└── README.md
```

后端开发：`cd backend && ./mvnw spring-boot:run`。
测试：`cd backend && ./mvnw test`。
容器启动：在项目根目录执行 `docker compose up --build`。

当前仓库只包含基础后端和目录骨架；数据库、Spring AI、前端和 RAG 功能尚未接入。
