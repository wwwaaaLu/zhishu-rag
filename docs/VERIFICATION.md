# 知枢 · 企业知识问答 Agent：测试与验证

2026-12-13，JDK 17.0.19 / Maven 3.9.4：**Maven verify BUILD SUCCESS，48 tests，0 failures，0 errors，0 skipped**。原有 9 项回归全部保留并通过，新增 39 项。

| 测试类 | 数量 | 范围 |
| --- | --- | --- |
| AiChatWiringTests | 2 | 原有可选工具装配 |
| InfiniteChatAgentApplicationTests | 4 | 原有普通/流式接口、写入默认禁用、页面 |
| RagPipelineTests | 3 | 原有加载、元数据和内存检索 |
| MarkdownHeadingSplitterTests | 4 | 标题、围栏、边界、长块、元数据 |
| HybridRetrievalTests | 12 | RRF 双路计分、去重、空结果、单/双路失败、重排与回退 |
| PgBm25Tests | 6 | SQL 参数绑定、来源映射、失败、非破坏性索引初始化 |
| DashScopeScoringTests | 4 | 本机 HTTP 协议、认证头、响应 index 映射、异常/不完整响应 |
| KnowledgeWriteTests | 6 | HTTP/工具统一写入、新知识可检索、部分成功、路径和文件异常 |
| HybridAiWiringTests | 1 | 真实 AiServices 装配，将精排后的双路上下文传入模型替身 |
| MonitorFailureTests | 5 | 普通/流式异常清理、空身份、Token/耗时/错误指标 |
| AgentToolTests | 1 | 邮件工具构造与发送器替身，不实际发送邮件 |

```powershell
mvn -B -ntp -s config/maven-settings.xml -gs config/maven-settings.xml "-Dmaven.repo.local=.local/m2" verify
```

全部测试有真实断言，没有空 contextLoads。聊天和 Embedding 使用 Mockito/合成向量，存储使用内存或 JdbcTemplate 替身；BM25 测试不执行真实 PostgreSQL 查询。HTTP 协议测试只访问本机回环服务器，不调用 DashScope，不能等同于真实模型集成。MockMvc 不启动实际 HTTP 服务。

Redis TTL 与 pgvector/pg_search 索引的实际行为、真实 Embedding 维度、Rerank 模型可用性与质量、SMTP 和 MCP 搜索仍待真实联调。已有 TTL 配置、20 条消息窗口和工具适配保留，但不把源码存在当成实测。未建立性能或答案准确率指标。

当前限制还包括批量导入去重、跨文件/数据库事务、身份/知识访问权限、监控标签基数及流式跨线程上下文传播。无在线 Demo 或生产就绪结论。
