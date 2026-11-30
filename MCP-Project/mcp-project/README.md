# campus-ai-tools（Python FastMCP 服务）

把校园智能客服的两项能力封装成 MCP 工具，供 Java 后端或其他 MCP 客户端调用。

| 工具 | 由谁执行 | 是否需要登录 |
| --- | --- | --- |
| `rag_search` | **本服务自己**：query 向量化 + PostgreSQL 向量召回 | 否，匿名可用 |
| `create_ticket_draft` | Java 后端 `/api/user/ai-tools/ticket-draft` | 是，请求头需带 `Authorization: Bearer <JWT>` |

知识库的**新增 / 入库仍然只在 Java 端完成**，Python 只负责查询（唯一的写操作是命中后 `hit_count + 1`，与 Java 原检索口径一致）。

## 运行

```bash
uv sync
uv run mcp-project
```

默认监听 `http://127.0.0.1:8765/mcp`（streamable-http），可用 `MCP_HOST` / `MCP_PORT` 覆盖。

依赖：PostgreSQL（知识库表使用 pgvector）、SiliconFlow 的 OpenAI 兼容 embedding 接口。

## 配置

优先级：**环境变量 > Java 后端的 `application.yml` / `application-<profile>.yml`**。

默认直接复用 `CampusAIHelp/start-module/src/main/resources` 下的现有配置，不在本仓库复制密钥；配置值只驻留内存，不打印、不落盘。

| 环境变量 | 对应 Java 配置 | 默认 |
| --- | --- | --- |
| `CAMPUS_MCP_EMBEDDING_BASE_URL` | `spring.ai.openai.base-url` | `https://api.siliconflow.cn` |
| `CAMPUS_MCP_EMBEDDING_API_KEY` | `spring.ai.openai.api-key` | 无，必填 |
| `CAMPUS_MCP_EMBEDDING_MODEL` | `spring.ai.openai.embedding.options.model` | `BAAI/bge-large-zh-v1.5` |
| `CAMPUS_MCP_PG_HOST` / `_PORT` / `_DB` | `spring.datasource.url` | `localhost` / `5432` / `campusaihelp` |
| `CAMPUS_MCP_PG_USER` / `_PASSWORD` | `spring.datasource.username` / `.password` | 跟随 profile 配置 |
| `CAMPUS_JAVA_RESOURCES_DIR` | Java `resources` 目录 | 相对本仓库自动定位 |
| `CAMPUS_JAVA_BASE_URL` | Java 后端地址（建单用） | `http://127.0.0.1:8080` |

Python 侧没有安装 Java 后端、或想独立部署时，把上表环境变量配齐即可，不必提供 Java 配置文件。

## 检索口径（与 Java `RagRetrieveService` 对齐）

1. 主知识库与相似问法两路向量召回，各取前 10；
2. `finalScore = 0.7 * 向量分 + 0.2 * 关键词分 + 0.1 * 优先级分`；
3. 按知识库主表 id 去重保留最高分，降序后丢弃低于 `0.4` 的条目，取 `top_n`（默认 5，最大 20）；
4. 返回 `{count, items, context}`，字段与 `RagItemDTO` 一致，`context` 形如：

```
【片段1】
问题：……
答案：……
```

Java 端的 `UserChatServiceImpl` 在 MCP 不可用时会自动回退本地检索，因此本服务没启动时聊天仍可用。

## 鉴权

`create_ticket_draft` 从 MCP 请求头取 `Authorization` 原样转发给 Java，本服务不解析、不保存、不打印 token。
