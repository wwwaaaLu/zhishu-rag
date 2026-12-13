# 知枢 · 企业知识问答 Agent：架构与核心实现

## 组件边界

项目为单个 Spring Boot Maven 工程。Controller 负责 HTTP 输入和响应；AiServices 装配模型、检索、记忆和工具；Redis 保存会话记忆；pgvector 保存文档向量。当前没有独立前端构建工程或多 Agent 调度服务。

| 组件 | 实现位置 | 职责 |
| --- | --- | --- |
| HTTP 接口 | [AiChatController](../src/main/java/com/shanyangcode/infinitechatagent/controller/AiChatController.java) | `/chat`、`/streamChat`、`/insert` |
| AI 装配 | [AiChatService](../src/main/java/com/shanyangcode/infinitechatagent/ai/AiChatService.java) | 模型、检索器、会话记忆、可选工具 |
| RAG | [RagConfig](../src/main/java/com/shanyangcode/infinitechatagent/config/RagConfig.java) | 文档切分、元数据变换、入库器和检索器 |
| 文档导入 | [RagDataLoader](../src/main/java/com/shanyangcode/infinitechatagent/job/RagDataLoader.java) | 根据开关加载本地文档并入库 |
| 记忆 / 向量库 | [config](../src/main/java/com/shanyangcode/infinitechatagent/config/) | Redis、pgvector Bean 配置 |
| 指标 | [Monitor](../src/main/java/com/shanyangcode/infinitechatagent/Monitor/) | 请求、错误、耗时、Token 指标注册 |

## 文档导入链路

```mermaid
sequenceDiagram
    participant L as RagDataLoader
    participant F as 本地文档
    participant I as EmbeddingStoreIngestor
    participant E as EmbeddingModel
    participant P as pgvector
    L->>F: 加载 RAG_DOCS_PATH
    L->>I: ingest(documents)
    I->>I: 三级标题切分 / 超长递归细分 / 保留 file_name
    I->>E: 批量 Embedding
    I->>P: 写入向量、文本和元数据
```

`MarkdownHeadingSplitter(3, 1500, DocumentSplitters.recursive(1000, 100))` 只识别合法三级标题，忽略代码围栏中的伪标题；超长块按字符递归切分。每个片段复制元数据并保留 `file_name`，文本前置来源名。默认向量维度 1024，必须与实际 Embedding 输出匹配。

导入默认关闭。当前加载失败只记录日志，不会据此终止整个应用；启动成功不能证明入库成功。当前没有内容哈希去重或增量同步，重复导入需要后续治理。

## 聊天链路

1. Controller 接收 `sessionId`、`userId`、`prompt`，设置调用监控上下文。
2. AiServices 根据 `sessionId` 使用消息窗口，记忆经 RedisChatMemoryStore 保存，最大 20 条。
3. pgvector（最低分 0.25）与 pg_search BM25 各召回最多 20 条，RRF（k=60）按文本去重融合，再由 ScoringModel 精排为最多 5 条；重排异常回退融合顺序。单路故障保留另一条，双路都故障明确报错。
4. 检索上下文、系统提示词、会话消息共同参与模型请求。
5. 普通接口返回 String；流式接口返回 Flux，客户端可用 SSE 接收文本片段。

以上为源码装配关系。`userId` 当前用于监控上下文，不构成身份认证；客户端传入的 `sessionId` 也不等于已实现租户隔离或知识访问权限。

## 工具与观测

TimeTool 在核心装配中提供时间查询。邮件、搜索 MCP 和知识写入通过条件配置与 ObjectProvider 按需注入；默认关闭外部工具和知识写入。可选 Bean 存在与缺省的装配已在离线测试覆盖，外部工具执行未验证。

模型 Listener 调用 Micrometer 记录请求数、错误数、响应时间和 Token。Actuator 默认只开放 health、info；虽然有 Prometheus registry 依赖，默认并未暴露 prometheus HTTP 端点。当前 user/session/error 标签的基数、流式上下文跨线程传递仍需评估，不能描述为完整生产观测平台。

## 实现边界

- 新检索器链已通过离线断言，见[混合检索配置](HYBRID_RETRIEVAL.md)。索引、中文召回质量与模型效果仍需真实数据库/模型联调。
- 输入 Guardrail 仅做少量关键词匹配，不是完整内容安全体系。
- 文件追加与向量写入是顺序操作，没有跨存储事务；后一步失败可能出现部分成功。
- 当前未实现鉴权、租户/文档权限、调用限额及检索质量评测基线。
- 不声明生产就绪、压测吞吐、回答准确率或在线 Demo。

## 增量写入

HTTP 和 RagTool 共用 KnowledgeWriteService.append：校验知识目录内的 Markdown 文件名，追加 UTF-8 问答，再通过同一个 EmbeddingStoreIngestor 增量写入向量表。文件失败时不调用 Embedding；文件成功但向量写入失败时返回明确的部分成功，不向用户回显供应商异常明细。

BM25 索引直接建在该表的 text 列上；索引存在时，新增向量记录由数据库索引机制处理，无需应用双写独立 BM25 存储。文件/数据库不是跨存储事务，向量批次失败也不承诺自动回滚已插入记录。
