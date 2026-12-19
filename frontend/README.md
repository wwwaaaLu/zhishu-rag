# 知枢 · 企业知识问答 Agent 前端 V1.3

本地单页应用，采用 Vue 3、TypeScript、Pinia、Vite、Fetch、Markdown-it、Highlight.js 和 Lucide。组件使用原生 dialog 和 CSS，无需路由、UI 框架或第二套请求库。建议使用 Node.js 24，实测 24.22.3、npm 11.19.1。

## V1.3 检索过程

新回答下方点「参考资料」查看送给模型的片段，点「检索过程」对比向量排名、BM25 排名、RRF 融合分、精排分数与最终顺序。点击候选行可读原文或摘要。有工具执行记录时展示名称。历史版本的回答没有这些记录，不会重新发起检索。

检索快照也以明文保存在浏览器中，删除源文档不会移除历史片段。请按需删除本地对话。Markdown 导出默认只含问答，不附加知识库原文。需配套 V1.3 后端，前端开发代理仍为 5173。

## V1.2 知识库

从左侧「知识库」选择一份 UTF-8 Markdown 或 TXT 文件，确认后提交并等待向量化。每份上限 64 KB、32 个片段。列表可按文件名搜索、刷新、查看状态及片段数。历史来源只读，仅本模块上传的文档可删除。删除前需确认，已有聊天不会清除。建议新建对话提问验证效果。

管理接口见[后端文档](../docs/API.md)。主界面使用 DocumentLibrary.vue 和 documents.ts。本机启动脚本打开独立文档开关，保留原有问答追加开关关闭。仓库默认只读，需要显式开启。修改后端源码后应重新构建并运行新 JAR，避免使用旧的本机演示包。

## V1.1 操作

- 在桌面端点标题左侧的侧栏按钮切换专注阅读，刷新后保留折叠状态。折叠时可用标题旁的加号新建对话。
- 悬停问题或用键盘聚焦铅笔图标，修改后点「在新对话中发送」。只提交修改后的问题，不复制原会话记忆，不覆盖原草稿。触屏直接显示编辑按钮。
- 从对话菜单选择「导出 Markdown」，浏览器会下载当前对话，保留回答原始 Markdown。接收中需等结束或停止后再导出。文件可包含敏感信息和外部链接，请在可信且禁用脚本的阅读器中打开。
- 问答超时为 180 秒。知识录入遇到 403 或写入状态不确定时会阻止在同一弹窗重复提交，请先核对后端配置及写入记录。

## 在当前电脑体验

访问 [知枢](http://127.0.0.1:5173/)。固定使用这个地址，同一浏览器的 localhost 和 127.0.0.1 不共享历史。欢迎页示例问题来自后端示例文档的主题，点击问题只会填入输入框。Enter 发送，Shift + Enter 换行。关闭「流式回答」即可切换为普通问答。

本机已准备好依赖和配置。若服务已在运行，请勿重复启动。用 PowerShell 检查两个端口。

```powershell
# 请在 zhishu-rag 仓库根目录执行
Invoke-RestMethod http://127.0.0.1:10011/api/actuator/health
(Invoke-WebRequest -UseBasicParsing http://127.0.0.1:5173/).StatusCode
```

若已经关机或服务停止，在本机先启动 Docker Desktop，等引擎就绪。仅在后端未启动时，从项目根目录运行以下命令。

```powershell
docker start zhishu-redis zhishu-parade
docker exec zhishu-parade pg_isready -U rag_app -d rag_local
# 等待显示 accepting connections 后再运行
python .local/start-frontend-v13.py
Invoke-RestMethod http://127.0.0.1:10011/api/actuator/health
```

这个本机专用脚本基于已有的 .local/start-live.py，启动 .local/v13-final/target 下的 V1.3 JAR，使用本机 JDK 17、现有用户环境配置、知枢容器和已有演示文档，校验演示目录仅包含原版 demo.md。请勿为通过校验覆盖文档。若环境已变化，使用下方通用方式。脚本在后台运行 Java，日志和进程号分别在 .local/demo/frontend-v13.log 和 frontend-v13.pid。停服前先核对该进程确为本次启动的 Java 服务。脚本、日志和浏览器检查目录均在 Git 忽略范围内，其他电脑无需复制。

若前端已停止，在仓库根目录运行以下命令，保持终端开启，Ctrl+C 停止。

```powershell
Set-Location frontend
npm.cmd run dev
```

## 从新检出目录启动

1. 按[后端配置](../docs/CONFIGURATION.md)和[混合检索配置](../docs/HYBRID_RETRIEVAL.md)准备 JDK 17、Maven、Redis、PostgreSQL/pgvector、检索索引及模型服务。数据库和模型凭据仅配置在后端运行环境。使用已有知识时保持 RAG_LOAD_ON_STARTUP=false，避免重复向量化。全新空库需要先完成后端初始化。
2. 在仓库根目录按原方式启动后端。已有可运行 JAR 时可跳过 Maven 构建。下例按后端默认端口 10010 配置，假设中间件、凭据及检索参数已经配置。

   ```powershell
   mvn package
   $env:DASHSCOPE_CHAT_MODEL='qwen-plus'
   $env:RAG_LOAD_ON_STARTUP='false'
   $env:BM25_INITIALIZE_INDEX='false'
   $env:RAG_KNOWLEDGE_WRITE_ENABLED='false'
   $env:RAG_DOCUMENTS_ENABLED='true'
   $env:EMAIL_ENABLED='false'
   $env:MCP_ENABLED='false'
   java -jar target/InfiniteChat-Agent-0.0.1-SNAPSHOT.jar
   ```
3. 在另一个终端进入 frontend，执行以下命令。npm ci 用于首次安装或锁文件更新。

   ```powershell
   npm.cmd ci
   npm.cmd run dev
   ```

Vite 仅监听 127.0.0.1:5173。默认代理到 http://127.0.0.1:10010 。若端口变化，在 frontend/.env.local 写入单独一行 `ZHISHU_BACKEND=http://127.0.0.1:10011` 并重启 Vite。地址不带 /api 和尾部斜线。本机已有该文件，只含回环地址。请勿把任何密钥放入前端。生产构建文件在 dist，开发代理不会打包进静态文件。

## 代码与验证

| 文件 | 作用 |
| --- | --- |
| src/App.vue、style.css、public/zhishu.svg | 会话导航、欢迎页、输入区、弹窗、品牌和响应式布局 |
| src/sessions.ts | Pinia 会话、草稿、独立 ID、本地历史与停止接收 |
| src/api.ts | POST、状态码、业务错误、流式解码、知识写入结果 |
| src/export.ts、tests/iteration.test.mjs | 会话导出及编辑、导出测试 |
| src/Answer.vue、markdown.ts、markdown.css | Markdown、代码高亮、表格、链接限制和复制 |
| src/KnowledgeForm.vue | 问答追加、文件名校验与部分成功提示 |
| vite.config.ts、.env.example、tsconfig.json、package*.json | 回环代理、类型检查、依赖及锁文件 |
| tests/core.test.mjs | 不联网的协议、渲染与会话测试 |

```powershell
npm.cmd test
npm.cmd run typecheck
npm.cmd run build
```

build 会再次执行类型检查。测试使用 Node 内置测试器，模拟响应只在 tests 目录使用。参阅[本次验收记录](VERIFICATION.md)。

## 使用限制

- 普通问答和流式问答共用会话，userId 固定为本地监控标识 1。sessionId 为密码学随机生成的正安全整数，在 Java Long 范围内。两者均无鉴权含义。
- 历史以明文保存在当前浏览器 localStorage，键名为 zhishu:v1:history。避免输入敏感资料。存储满、数据损坏或其他标签页已改动记录时页面会提示。建议只开一个标签页编辑。删除仅影响本地记录。Redis 记忆窗口为 20 条消息，默认 TTL 3600 秒，长时间后继续提问可能丢失上下文。
- 单页一次接收一个回答。停止按钮用 AbortController 取消客户端读取，不能保证服务端模型停止或不计费。新流式协议使用检索记录作为完成标记，缺少末帧会提示中断。
- 知识录入默认关闭。若维护者以后主动开启 RAG_KNOWLEDGE_WRITE_ENABLED，/api/insert 将先写文件再向量化，且可能同时开放后端写入工具。sourceName 可留空，后端默认 InfiniteChat.md。文件已写但向量失败时请勿重复提交，先人工核对文件及向量库。
