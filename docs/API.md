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
