# 知枢 · 企业知识问答 Agent：混合检索

## 实现与版本

本次沿用配套教学文档中的 MarkdownHeadingSplitter、PgBm25ContentRetriever、HybridContentRetriever 和 RerankingContentRetriever 设计，修正了围栏识别、单路故障、重复候选、异常分数、索引删除与 Bean 选择问题。项目保持 Spring Boot 3.5.9、LangChain4j 1.1.0 / 集成组件 1.1.0-beta7，仅增加版本托管的 spring-jdbc。

原文档里的 QwenScoringModel 属于更新的社区版本，本版本未直接提供该类。DashScopeScoringModel 实现现有 ScoringModel 接口，通过 Java 17 HTTP Client 调用重排协议，按响应 index 将分数映射回输入位置，再交给 RerankingContentRetriever 排序。HTTPS、请求超时、禁止重定向、不完整/重复索引校验及异常回退均有实际控制逻辑。

## 链路与参数

- Markdown 三级标题切分：保留前言、四级子标题与来源元数据，不把代码围栏或无空格的 ###text 当标题。
- 超过 1500 字符的块递归细分为最大 1000 字符，重叠 100；这里均指字符而非 Token，上限针对切分正文，来源前缀在之后追加。
- pgvector 与 BM25 各召回 RAG_RECALL_TOP_N（默认 20），RAG_VECTOR_MIN_SCORE 默认 0.25。
- RRF 使用 RAG_RRF_K（默认 60）；同一条路线的重复文本只计分一次，跨路线累加倒数排名分，同分保持稳定顺序。
- Rerank 最终取 RAG_RERANK_TOP_K（默认 5），阈值 RAG_RERANK_MIN_SCORE 默认 0.2。全低于阈值时仍取精排最高分；HTTP、超时、JSON 或分数异常则回退为融合前 K 条。
- BM25 和向量任一路异常时用另一路；都异常则报错，不把故障误报成无匹配。
- AiChatService 注入的 contentRetriever 是最终 @Primary 出口。关闭精排时返回融合前 K 条，关闭 BM25 时使用向量结果。

## PostgreSQL 与索引

BM25 查询直接读取 pgvector 的同一表（默认 agent_embedding）的 embedding_id、text、metadata，不维护应用侧第二份索引。表由现有 PgVectorEmbeddingStore 建立，维度默认 1024，dropTableFirst 始终为 false。Embedding 实际输出维度仍需真实验证。

数据库须由维护者另行提供 vector 与 pg_search 扩展。本代码面向官方当前文档的 **ParadeDB/pg_search 0.28+ SQL API**：USING paradedb、pdb.chinese_compatible、text ||| 参数和 pdb.score。没有把 PostgreSQL ts_rank 伪装为 BM25，也没有安装扩展或连接外部数据库。

索引初始化默认 BM25_INITIALIZE_INDEX=false。显式开启后，PgBm25IndexInitializer 在表 Bean 初始化及 RagDataLoader（Order 10）之后运行（Order 20），核对扩展版本，再 CREATE INDEX IF NOT EXISTS。不会 DROP TABLE、DROP INDEX 或 CREATE EXTENSION；缺少扩展时明确失败。已有同名索引不会被修复或替换，需人工核对实际定义与 EXPLAIN。

可参考 [可选索引 SQL](../sql/bm25-index.sql)。表名配置限于简单小写标识符（最长 45 字符），同一个 PGVECTOR_TABLE 同时用于两路查询；定制表名时不要直接对错误目标运行示例脚本。SQL 参数绑定查询文本，BM25 返回时保留来源 metadata。中文分词器按 CJK 字符处理，不声明已验证中文业务召回率。

索引存在且可用时，HTTP/工具新增知识写入该表，数据库自然维护全文索引；不要求重新全量导入。RAG_LOAD_ON_STARTUP 仍为 false，显式导入会调用 Embedding API，当前未实现去重。

## 开关与外部 API

BM25_ENABLED 和 RERANK_ENABLED 默认 true。旧环境可分别关闭；关闭后不应宣称运行了完整双路/精排。RERANK_MODEL 默认 qwen3-rerank，RERANK_TIMEOUT_SECONDS 默认 15，RERANK_ENDPOINT 可按自己的地域/业务空间调整。

不设置 RERANK_API_KEY 时复用 DASHSCOPE_API_KEY；不把真实值写入示例或日志。重排失败回退不代表该 API 调用不收费；真实聊天可能同时产生 Embedding、Chat 与 Rerank 费用。本轮没有调用这些外部服务。

本机未检测到可用的 PostgreSQL/Redis 端口、Docker 引擎或 DashScope Key，未进行 pgvector/pg_search 集成或真实模型联调。当前证据是 Java 逻辑、SQL 参数/结果映射、Spring Bean、内存入库检索和本机 HTTP 协议测试，不是索引性能或模型质量结论。

## 官方协议参考

- [ParadeDB 建索引](https://docs.paradedb.com/documentation/indexing/create-index)
- [中文兼容分词器](https://docs.paradedb.com/documentation/tokenizers/available-tokenizers/chinese-compatible)
- [DashScope 文本重排协议](https://help.aliyun.com/zh/model-studio/text-rerank-api)
