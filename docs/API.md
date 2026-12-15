# API 与事件协议

本机开发后端 `http://127.0.0.1:8080`；前端通过Vite同源代理访问。

| 方法 / 路径 | 用途 |
|---|---|
| GET `/api/health` | 公共存活检查 |
| POST `/api/chat`、`/api/chat/stream` | `{conversationId,message}`，普通聊天与 SSE |
| GET `/api/documents?limit=20&offset=0` | 分页列表，limit 最大100 |
| POST `/api/documents` | multipart `file`、可选 `folderId`，PDF/doc/docx/ppt/pptx/md，单份最大10MB，返回201 |
| PATCH `/api/documents/folder` | `{documentIds,folderId}`，事务批量移动，最多100份；folderId=null移到未分类，成功204 |
| GET `/api/documents/{uuid}` | 元数据、状态和错误码 |
| POST `/api/documents/{uuid}/process` | 按页提取并切分；重处理会失效原向量 |
| POST `/api/documents/{uuid}/embeddings` | 生成向量，成功状态 READY |
| GET `/api/documents/{uuid}/chunks` | 原文片段、页码与偏移，分页 |
| GET `/api/documents/{uuid}/file` | 按真实格式返回原文件；PDF inline，Office/Markdown attachment，含原文件名 |
| GET `/api/documents/{uuid}/excerpt?location=1` | 已解析的提取文本，返回locationLabel、totalLocations、text，空白位置返回空字符串 |
| DELETE `/api/documents/{uuid}` | 删除原件及片段/向量，成功204；处理中返回409 |
| GET `/api/folders` | 文件夹列表，含parentId、直接资料数量、READY数量 |
| POST `/api/folders` | `{name,parentId}`，parentId可空，新建成功201 |
| PATCH `/api/folders/{uuid}` | `{name}`，重命名 |
| POST `/api/folders/{uuid}/move` | `{parentId}`，parentId=null移到根目录 |
| DELETE `/api/folders/{uuid}` | 删除叶子文件夹，资料移到未分类；包含子文件夹返回409 |
| POST `/api/search` | `{query,documentIds,topK}`，原始余弦 Top-K，最大20 |
| POST `/api/search/rerank` | 先取20个候选，由 DeepSeek 重排序；失败回退并返回 `rerankApplied:false,warning` |
| POST `/api/rag`、`/api/rag/stream` | `{message,documentIds,topK}`，RAG 的 Top-K 最大10 |
| POST `/api/quiz` | 与 RAG 请求相同，生成1–5道单选题、答案、解释及来源 |
| GET `/api/agent/runs/{uuid}` | 查询持久化的工具请求、范围、结果及完成/失败状态，最多保留最新2000条 |
| POST `/api/agent` | `{conversationId,message,documentIds}`，模型选择工具，返回 answer、executions 与 runId |

`message/query` 不得为空，最多2000字符。`conversationId` 不为空且最多100字符。文档范围最多100个UUID；省略/null=工作空间所有 READY 文档；`[]`=空范围；浏览器要求显式勾选文档。所选文档ID决定本次共享工作空间的检索范围。

错误 JSON：`{code,message}`。参数错误400、超大413、不支持格式或文件头不匹配415、不可解析422、任务冲突409、限流429、上游模型异常502。错误不暴露密钥或上游异常原文。

## 文件格式与位置

支持`.pdf/.doc/.docx/.ppt/.pptx/.md`，按扩展名、声明类型、文件头及解析结构联合校验。原文件使用UUID和真实扩展名存储。

`pageCount/pageNumber`兼容字段承载格式对应的逻辑位置：PDF为页、PowerPoint为幻灯片、Word为正文段落或表格块，Markdown为按空行及代码围栏划分的正文块。`SearchHit.locationLabel`给出可展示的位置名，RAG、练习及工具来源沿用这一字段；Word编号不代表排版页码。空白位置保留编号但不生成检索片段。

`excerpt`从已保存的片段按Unicode偏移还原指定位置，去除切分重叠，不重新调用模型或解析器。未解析返回409、位置越界404。Office及Markdown原文件适合下载后在本机应用查看；正文预览不还原排版。详细范围见[文件格式与识别](文件格式与识别.md)。

## 文件夹和资料归属

文档元数据包含可空的`folderId`。文件夹名称1–80字符，去除首尾空白，不允许斜杠、控制字符、`.`与`..`；同一父级名称忽略大小写唯一，最多8层。移动不能形成循环；不存在的目标返回404，重复名称与包含子文件夹的删除返回409。批量移动有文档不存在时整批回滚。

文件夹属于数据库中的逻辑归类。移动文件夹或资料不会重建向量、改变文档UUID、改写原文件或影响已有引用。学习请求仍使用明确的documentIds，选择文件夹开始学习时由前端展开当前已就绪资料；此后新增资料不会自动加入已有对话。

## RAG 流式协议

POST 请求使用 `fetch` 读取响应流，而非只支持 GET 的原生 EventSource。`Content-Type: text/event-stream;charset=UTF-8`。

```text
event: sources
data: [{"id":"S1","source":{"documentId":"真实UUID","filename":"notes.pdf","pageNumber":3,"content":"真实片段","score":0.8,...}}]

event: token
data: 文本片段 [S1]

event: done
data: {"refused":false,"answer":"最终答案 [S1]"}
```

`sources/done/error` 的 data 为 JSON；`token` 的 data 为原始字符串。读取时需要处理 UTF-8 字节边界、多行 data 和跨网络块的事件。`done.answer` 是最终校验结果：流式文本是生成中的草稿，引用无效或拒答时需用最终结果替换。`error` 事件提供脱敏 message，客户端展示失败。普通聊天保留未命名 data 文本事件与命名 error。

引用由后端从真实检索结果编号，包含文档/片段UUID、原文件名、原始页码、原文及分数；模型不能创造新的有效编号。但编号有效不保证句子的全部语义成立，仍需人工核实。

同步 RAG 返回 `durationMs,inputTokens,outputTokens`。Token 使用量取模型响应元数据，缺失时为 null；流式接口暂未提供 Token 统计。重排序保留原始向量分数，重排后的分数不再保证降序。

## 练习题

返回 `{quiz:{questions:[{question,options:[4项],answerIndex:0..3,explanation,citationId}]},citations}`。校验题数、选项、索引、非空字段与引用集合。格式不合法返回502，不能把失败结构当作练习题展示。

Agent 工具的文档范围由请求固定，模型无法扩大范围。工具执行返回结构化结果，`executions` 可用于查看实际执行了什么。会话以ID及文档范围共同区分，单轮至多4次调用，历史仅在进程内。不要用于多用户隔离场景。

## 多工具调用的来源编号

一次Agent请求中的所有搜索/出题工具共享递增来源编号；例如第一次搜索S1/S2，之后出题使用S3等。出题的citationId和解释沿用同一来源编号。各执行结果仍分别保存在executions中，前端按执行分组展示全部题目及来源，不用最后一次结果覆盖此前内容。编号只在当前请求内唯一；单独RAG/出题请求各自从S1开始。

代码审查修复与回归记录见 [代码审查修复](代码审查修复.md)。
