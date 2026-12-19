# 知枢 · 企业知识问答 Agent：本地运行与配置

## 1. 构建与离线测试

需要 JDK 17 与 Maven。本地验证工具为 Temurin 17、Maven 3.9.4，工程使用 UTF-8 和 Java 17 编译目标。

```powershell
mvn verify
```

也可使用工程提供的无账号 Maven 设置与独立缓存：

```powershell
mvn -B -ntp -s config/maven-settings.xml -gs config/maven-settings.xml "-Dmaven.repo.local=.local/m2" verify
```

首次解析依赖需要访问 Maven 仓库；缓存完整后可加 `-o` 离线运行。测试不需要模型凭据或真实中间件，不启动实际 HTTP 服务。构建生成 `target/InfiniteChat-Agent-0.0.1-SNAPSHOT.jar`；保留该 artifactId 以兼容现有构建。

## 2. 真实运行的依赖

- Redis：会话记忆；支持无密码配置，使用 ACL 时设置用户名和密码。
- PostgreSQL + pgvector：先准备数据库与 vector 扩展，并向应用账号授予必要权限。应用可创建向量表，但不会替代数据库/扩展初始化。
- DashScope：聊天和 Embedding 模型的实际访问权限、凭据与额度。模型名是源码默认值，真实可用性待联调。

服务端 Redis/PostgreSQL/pgvector 版本尚未通过端到端验证。Dockerfile 是容器构建材料，尚未验证完整容器运行，不作为一键部署承诺。

## 3. 环境变量

完整字段见[.env.example](../.env.example)。该文件是变量清单，Spring Boot 不会自动加载 `.env`；在终端或 IDE 运行配置中设置变量，避免把真实值写入代码或提交。

| 分组 | 变量 | 默认 / 要求 |
| --- | --- | --- |
| 应用 | `SPRING_PROFILES_ACTIVE` | 未指定时使用 dev |
| HTTP | `SERVER_ADDRESS`、`SERVER_PORT` | 127.0.0.1、10010；context path 为 /api |
| 聊天 | `DASHSCOPE_API_KEY`、`DASHSCOPE_CHAT_MODEL` | Key 必需；模型默认 qwen3-max |
| Embedding | `DASHSCOPE_EMBEDDING_MODEL` | text-embedding-v4 |
| Redis | `REDIS_HOST`、`REDIS_PORT`、`REDIS_USERNAME`、`REDIS_PASSWORD` | dev 默认为 127.0.0.1:6379、default 用户、空密码 |
| 记忆 | `REDIS_CHAT_TTL_SECONDS` | 3600 秒；消息窗口 20 条由源码配置 |
| 向量库 | `PGVECTOR_HOST`、`PGVECTOR_PORT` | dev 默认为 127.0.0.1:5432 |
| 数据库 | `PGVECTOR_DATABASE`、`PGVECTOR_USER`、`PGVECTOR_PASSWORD` | dev 库 rag_local、用户 rag_app；密码必需 |
| 向量表 | `PGVECTOR_TABLE`、`PGVECTOR_DIMENSION` | agent_embedding、1024；维度须核对 |
| 知识目录 | `RAG_DOCS_PATH` | dev 为 ./data/docs，相对启动工作目录解析 |
| 自动导入 | `RAG_LOAD_ON_STARTUP` | false |
| 知识写入 | `RAG_KNOWLEDGE_WRITE_ENABLED` | false |
| 可选工具 | `MCP_ENABLED`、`EMAIL_ENABLED` | false |

启用 MCP 需要 `BIGMODEL_API_KEY`；启用邮件需要 `SMTP_HOST/PORT/USERNAME/PASSWORD`。这两类外部服务不属于最小 RAG 联调范围，实际执行未验证。prod profile 要求显式提供 Redis 和数据库连接项，知识目录默认为 /data/docs。

## 4. 准备示例与启动

```powershell
New-Item -ItemType Directory -Force data/docs | Out-Null
Copy-Item src/main/resources/docs/*.md data/docs/
```

设置模型与数据库环境变量、确认连接目标后，首次向量化时显式设置 `RAG_LOAD_ON_STARTUP=true`。这会产生 Embedding 调用；当前没有导入去重，后续启动可恢复 false，使用已入库数据。

```powershell
java -jar target/InfiniteChat-Agent-0.0.1-SNAPSHOT.jar
```

启动后页面为 `http://127.0.0.1:10010/api/gpt.html`，另有 `/api/qwen.html`。默认只监听回环地址，不提供公开服务鉴权。

## 5. 最小联调顺序

1. 确认数据库、vector 扩展、应用账号与 Redis 可用。
2. 核对 Embedding 输出维度与 `PGVECTOR_DIMENSION`。
3. 按需启用导入，检查成功加载文档数及向量记录；仅看到应用启动日志不够。
4. 使用示例知识提问，区分通用模型回答与确实命中知识的回答。
5. 再验证流式响应、Redis 记忆及重启后的向量持久化。

本文件描述待执行的真实联调步骤；已完成验证见[测试说明](VERIFICATION.md)。写入路径、身份权限和额度控制完善前，不应开放知识写入或直接暴露到公网。

## 6. 混合检索与精排

升级后的完整检索还需要 pg_search/ParadeDB 0.28+ 和可调用的 Rerank 模型；详见[混合检索配置](HYBRID_RETRIEVAL.md)。不安装扩展、不发起收费调用也能执行全部 48 项自动化测试。默认启用检索路线，索引初始化仍须显式开启；已有旧环境可通过 BM25_ENABLED=false、RERANK_ENABLED=false 保留纯向量模式。

## 7. V1.2 单知识库文档管理

后端环境变量 `RAG_DOCUMENTS_ENABLED` 默认为 false。设为 true 并重启后允许上传及删除，首次访问自动创建当前向量表对应的 `<PGVECTOR_TABLE>_documents` 表，需要当前 schema 建表权限。原文以 bytea 保存，文档 UUID 写入向量 metadata.zhishu_id。不修改历史向量，不扫描 RAG_DOCS_PATH。关闭后保留现有目录只读访问和检索能力。无需调整 RAG_KNOWLEDGE_WRITE_ENABLED、启动导入或重建索引。

按单实例、本机演示设计。原文和向量需一起备份。向量化会向模型服务发送内容，勿提交未授权资料。上传的目录登记与模型请求不在同一事务，异常中断请检查记录及向量数。删除采用单条 PostgreSQL 语句处理目录和向量，不清理 Redis 或浏览器历史。通过新会话验证变化。
