# 扫描PDF本地OCR（2026-11-07）

## 使用

当前支持PDF中的无文字层图片页识别。PDFBox先提取每页文字；有文字的页面保留原有提取结果，没有文字且包含图像的页面调用本地Tesseract识别中英文。空白页继续跳过，页码始终使用原PDF页码。

本机使用Tesseract5.5.4，中英文语言包已配置。运行BackendApplication-local后，上传PDF或点击文档的“继续处理 / 重试”。前端会继续完成解析、向量化，成功后文档为“已就绪”。

新环境：

```sh
# macOS；Linux安装系统tesseract-ocr软件包
brew install tesseract
python3 scripts/setup_ocr.py
```

脚本从官方tessdata_fast固定提交下载chi_sim和eng，校验SHA-256，模型保存在`backend/data/ocr/tessdata`并被Git忽略。项目根目录/后端目录启动时自动查找；其他工作目录可设置`OCR_TESSDATA_DIRECTORY`绝对路径。macOS默认会查找Homebrew的Tesseract路径，IDEA无需依赖终端PATH配置。

| 变量 | 默认 | 用途 |
|---|---|---|
| OCR_ENABLED | true | 无文字图片页的OCR回退开关 |
| OCR_COMMAND | tesseract | 执行文件或绝对路径，不是shell命令 |
| OCR_LANGUAGES | chi_sim+eng | 简体中文与英文 |
| OCR_TESSDATA_DIRECTORY | 空，自动查找 | 语言包目录；找不到本地目录时由Tesseract使用系统目录 |

## 处理与限制

- 每次最多运行1个OCR子进程；繁忙时返回可重试错误。
- 默认240 DPI，单页最大1200万像素；先检查栅格化尺寸，再生成灰度图，开启PDFBox图像下采样。
- 默认每页子进程超时30秒，文档识别预算300秒，最多100个OCR图片页。文档预算在步骤间检查并限制子进程等待时间，PDFBox渲染本身不是独立硬超时沙箱。
- 超时/中断会终止OCR子进程，并清理本地临时图片与文字；错误信息及日志不包含识别正文。
- 单页输出最多1MiB，总提取字符数沿用原有上限；按页串行处理，失败不以部分结果冒充整份文档成功，文档状态回到FAILED供重试。
- 调用通过ProcessBuilder参数列表完成，不经过shell。文档页面不上传外部OCR服务；后续Embedding仍调用本机Ollama。
- 当前针对无可提取文字、且含图像对象（含表单内图像）的页面；已有部分文字层的页面不会额外识别其中的图片，纯矢量轮廓字也不属于此回退范围。
- 上传入口为PDF，识别结果为按页组织的文字。

## 来源与准确性

原PDF保持不变；引用页码可回到原页，片段偏移对应识别后的字符串。OCR文字可能与图片不完全一致。抽查用户样例发现正负号、括号等公式内容有误识别，因此界面已提示公式和图表需要核对原文。不能把OCR输出等同于公式理解，也不能以“页面都有文字”声称识别准确率100%。

## 实际验证

- 后端完整verify：91项测试全部通过、无跳过；包含OCR页选择、原页码、禁用开关、空输出、错误传播、字符上限、OCR页数上限，以及子进程缺失、语言包缺失、超时终止、临时清理、尺寸/输出限制。
- 当前完整验证中，前端48项测试、TypeScript检查和生产构建通过；Python6项测试通过。
- 用户提供的32页图片型PDF：32页均有OCR文字，形成87片段；OCR与切分约69.189秒，本地1024维Embedding约32.920秒，状态达到READY。
- 真实pgvector查询“CDMA 通信的码片序列”，Top-1为原PDF第1页。只代表这次功能冒烟，不是识别准确率或通用检索质量评测。
- 验证在独立临时数据库和临时后端中执行，结束删除测试文档、数据库和临时服务，原PDF及现有知识库未修改。
- OCR正文样例只保留在被Git忽略的`backend/data/ocr/validation`；跟踪结果只含统计数据，见`evaluation/results/ocr-smoke.json`。
- Dockerfile配置Tesseract和语言包，完整容器构建待验证。

复现：

```sh
python3 scripts/verify.py --integration
python3 evaluation/ocr_smoke.py --pdf /absolute/path/to/scanned.pdf
```

复现脚本会临时创建测试数据库，需要已有Docker数据库、Ollama模型及本机OCR就绪。只向本机发送文件，结果JSON不会保存原文件路径和识别正文。按需核对来源文件的隐私与使用权限。

依据：[Tesseract命令行](https://tesseract-ocr.github.io/tessdoc/Command-Line-Usage.html)、[官方语言模型](https://github.com/tesseract-ocr/tessdata_fast)、[PDFBox渲染资源说明](https://github.com/apache/pdfbox-docs/blob/master/content/3.0/faq.md)。
