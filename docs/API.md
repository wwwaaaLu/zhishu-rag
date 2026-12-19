# 知枢 · 企业知识问答 Agent：API 接口

基础地址：`http://127.0.0.1:10010/api`。以下为接口协议与格式示例，不是已执行的真实模型调用记录。

## 普通聊天

`POST /chat`，`Content-Type: application/json`。

```json
{"sessionId": 1001, "userId": 1, "prompt": "项目使用什么 Java 版本？"}
```

| 字段 | 类型 | 当前含义 |
| --- | --- | --- |
| sessionId | Long | 会话记忆标识；由客户端提供 |
| userId | Long | 监控上下文标识；不承担鉴权 |
| prompt | String | 用户问题 |

正常响应为模型输出文本。Controller 当前未声明完整的请求约束校验，调用方应提交有效字段；不承诺所有无效输入均有统一 HTTP 错误码。

## 流式聊天

`POST /streamChat`，请求体与普通聊天一致，增加 `Accept: text/event-stream`。

```http
POST /api/streamChat HTTP/1.1
Content-Type: application/json
Accept: text/event-stream

{"sessionId":1001,"userId":1,"prompt":"项目使用什么 Java 版本？"}
```

通过 Flux 返回文本片段。协议格式示意：

```text
data:片段一

data:片段二

```

SSE 接口已用 MockMvc 和模拟模型验证；真实流式模型、代理超时及断线行为待验证。当前不是 WebSocket 接口，也没有定义 token 级引用或独立终止事件协议。

## 知识追加

`POST /insert`，默认 `RAG_KNOWLEDGE_WRITE_ENABLED=false`，返回 HTTP 403，不执行文件或向量写入。

启用后的请求格式：

```json
{"question":"项目使用什么 Java 版本？","answer":"Java 17","sourceName":"demo.md"}
```

HTTP 和工具统一使用 KnowledgeWriteService：先追加文件，再向量化。sourceName 可省略，默认 InfiniteChat.md；无后缀时补 .md。仅允许知识目录中的文件名，拒绝目录穿越、绝对路径及符号链接目标。问题、答案不得为空。知识写入仍默认禁用，身份与知识权限尚未完善。

文件成功、向量化失败时会返回部分成功文本；当前没有跨存储事务或自动补偿。该接口与 RagTool 的追加能力都不等于完整的文档管理或文件上传系统。

## 错误与访问边界

- 被禁用的知识写入通过 ResponseStatusException 保留 HTTP 403。
- 部分业务异常和运行时异常由统一处理器返回 BaseResponse，HTTP 状态可能仍为 200；客户端需检查 Content-Type 与响应体。
- 输入 Guardrail 仅做少量关键词检查，不是完整审核服务。
- 当前没有登录、租户隔离或会话所有权验证。不要把 userId/sessionId 描述为已验证的权限体系。

实现入口：[AiChatController](../src/main/java/com/shanyangcode/infinitechatagent/controller/AiChatController.java)、[异常处理](../src/main/java/com/shanyangcode/infinitechatagent/Exception/GlobalExceptionHandler.java)。

## V1.2 本地文档管理

仅限回环访问，所有请求带 `X-Zhishu-Local: 1`，浏览器 Origin 限 http://127.0.0.1 或 localhost 加端口。该限制不提供用户身份认证。不要公开代理这些接口。

| 请求 | 成功响应 |
| --- | --- |
| GET /api/documents | 200，返回 enabled 和 items。每项有 id、name、bytes、chunks、status、created（毫秒） |
| POST /api/documents | multipart/form-data，单个 file 字段。201 表示实际向量数与切分数一致，返回文档项 |
| DELETE /api/documents/{id} | 按 UUID 删除本目录记录和关联向量，成功为 204，无响应体 |

状态 ready 表示向量化完成，processing 表示当前实例正在处理，failed 表示失败、中断或片段数不符，legacy 为旧索引中按 file_name 汇总的历史来源。历史来源 ID、原文大小和日期为空，不允许删除。

上传只接受 UTF-8 的 .md 或 .txt，最大 65536 字节、32 个片段，名称主体最长 120 字符。单实例同步处理，不支持覆盖。400 输入无效，403 未开启或访问受限，404 无对应记录，409 同名或处理中，413 文件过大，502 入库失败。仍应检查 JSON code，原统一异常处理器有时返回 HTTP 200。失败记录保留原文，核对列表后删除再上传。请求超时不表示后端已取消，勿自动重试。

## V1.3 带检索记录的问答

请求体沿用 /chat，访问规则与本机文档接口相同，需带 X-Zhishu-Local: 1。原 /chat 和 /streamChat 继续提供旧格式。

- POST /api/answer 返回 JSON，answer 为完整回答，trace 为本次记录。
- POST /api/streamAnswer 使用 text/event-stream，每个 data 为 JSON。文本帧包含 answer 字符串，末帧包含 trace。两者均空表示生成失败，缺少末帧按中断处理。不要因流中断自动重发聊天。
- trace.rows 的 file、index、text 表示文件名、从零起的原始片段序号、片段文本。入选片段来自 LangChain4j 的 sources 或 onRetrieved，未入选内容只保留前 140 个码点的预览。来源不等于逐句引用。
- vectorRank 和 bm25Rank 是各路去重后的名次，rrf 按实际 k 值融合，fusionRank 为截断后的融合排名。score 为精排原始分数，selected 为最终入选次序。排名从 1 起，无数据时为 null。
- vector 与 bm25 记录 ok、disabled、failed 或 unavailable。rerank 为 applied、disabled、skipped、below 或 fallback，分别表示正常筛选、关闭、候选不足、全部低于阈值后按分数取前 K、精排异常回退。tools 仅含已执行工具名称，省略参数和结果。

检索记录绑定单次问答，不按会话查询最近一次记录，不额外发起检索。响应可能包含知识库原文，限本机使用。
