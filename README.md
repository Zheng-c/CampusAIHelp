[README.md](https://github.com/user-attachments/files/35734826/README.md)
# 基于 RAG 的校园智能客服系统（CampusAIHelp）

一个面向高校场景的智能客服全栈项目：学生可以用自然语言咨询教务、奖助、宿舍、网络等校园事务，系统先检索知识库、再由大模型组织回答；知识库覆盖不到且用户同意时，AI 可以生成工单草稿转人工。项目同时提供管理后台与人工客服工作台，并把 RAG 检索与工单能力封装成了 **MCP（Model Context Protocol）工具**。

> 技术栈：Spring Boot 3.5 + Spring AI 1.1 + PostgreSQL/pgvector + Redis + Vue 3 + Python FastMCP
>
> 仓库包含：Java 后端、Vue 前端、Python MCP 服务，以及一套 RAG 评测与消融实验工程。

---

## 目录

- [核心功能](#核心功能)
- [系统架构](#系统架构)
- [技术栈](#技术栈)
- [目录结构](#目录结构)
- [快速开始](#快速开始)
- [配置说明](#配置说明)
- [核心链路](#核心链路)
- [MCP 集成](#mcp-集成)
- [接口概览](#接口概览)
- [RAG 评测与消融](#rag-评测与消融)
- [测试与构建](#测试与构建)
- [注意事项与常见问题](#注意事项与常见问题)

---

## 核心功能

### 按角色划分

| 角色 | 能力 |
| --- | --- |
| 游客（免登录） | 直接提问；通过浏览器本地 UUID 标识会话，历史存 Redis 保留 24 小时；可查看/继续本地会话列表 |
| 学生用户 | 注册登录；多会话聊天记录持久化；对 AI 回答点赞/点踩；查看工单、确认/取消 AI 生成的草稿、手写工单、补充修改未受理的工单 |
| 人工客服（`CUSTOMER`） | 客服工作台：查看待处理工单、回复、关闭；对已解决/已关闭工单提交知识入库申请 |
| 管理员（`ADMIN`） | 用户管理（增改、重置密码、启停）；知识分类与知识库管理（增删改查、批量删除、启停、重新向量化、相似问法维护）；审批客服提交的知识入库申请；只读查看全部工单 |

### 技术亮点

- **RAG 检索增强**：自定义向量召回 + 关键词 + 优先级加权打分，低于阈值直接拒答，避免给大模型“投毒”。
- **SSE 流式对话**：回答逐 token 下发，用户可随时“停止生成”，取消信号会一路传回大模型 HTTP 请求，真正停止计费。
- **多轮记忆**：登录用户读 MySQL、游客读 Redis，最近 10 条历史注入提示词；“好的/可以”这类承接语不会误触发知识检索。
- **Function Calling**：AI 判断知识库无解且用户同意时，调用 `createTicketDraft` 生成工单草稿（写入数据库，等待用户确认）。
- **MCP 工具化**：RAG 检索与建单被封装成标准 MCP 工具，Java（Spring AI）作为 MCP 客户端接入；Python 端可直接完成 query 向量化与 pgvector 召回，Java 端保留本地降级链路。
- **可复现评测**：80 条人工标注评测集 + 4 组实验（检索基线、阈值扫描、多轮拼接消融、三条件对话消融），全部产物落盘为 JSON/CSV。

---

## 系统架构

```
┌─────────────────┐    HTTP / SSE     ┌──────────────────────────────────┐
│  Vue 3 前端      │ ────────────────► │  Spring Boot 后端  :8080          │
│  Vite :5173      │ ◄──────────────── │  user / admin / common / start   │
│  （/api 代理）    │                   └──────┬──────────────┬────────────┘
└─────────────────┘                          │              │
                                    MyBatis-Plus        Spring AI
                                             │              │
                            ┌────────────────▼───┐   ┌──────▼──────────────────┐
                            │ PostgreSQL 17       │   │ SiliconFlow（OpenAI 兼容）│
                            │ + pgvector 向量列    │   │ 对话模型 + Embedding 模型 │
                            └────────────────────┘   └─────────────────────────┘
                            ┌────────────────────┐
                            │ Redis               │  登录 token、游客会话与历史
                            └────────────────────┘

        Spring AI MCP Client ── streamable-http ──►  FastMCP :8765
                                                      ├─ rag_search
                                                      │    Python 自己：
                                                      │    query 向量化 + pgvector 召回 + 打分
                                                      └─ create_ticket_draft
                                                           带 JWT 回调 Java 建草稿
```

几个关键设计：

1. **前端不直连后端以外的东西**：Vite 开发服务器把 `/api` 代理到 `localhost:8080`，规避后端未开启 CORS 的问题；生产部署需用 Nginx 保持同样的反向代理。
2. **写操作与鉴权留在 Java**：登录、工单落库、知识库入库、权限控制全部由 Spring Boot 负责；Python MCP 只负责“查询类”能力。
3. **可降级**：MCP 服务没启动或调用失败时，Java 自动回退到进程内的 `RagRetrieveService`，聊天功能不受影响。

---

## 技术栈

| 层 | 技术 |
| --- | --- |
| 前端 | Vue 3（Composition API + `<script setup>`）、Vite 6、Vue Router 4（Hash 模式）、Pinia、Element Plus 2.9、marked + DOMPurify（Markdown 渲染与 XSS 过滤） |
| 后端 | Java 17、Spring Boot 3.5.6、Spring Security + JWT（jjwt）、Spring AI 1.1.6（OpenAI 兼容）、MyBatis-Plus、Spring Data Redis、Hutool、Lombok |
| 数据 | PostgreSQL 17 + pgvector（`vector` 列与 `<=>` 余弦距离）、Redis（token / 游客会话） |
| 模型 | SiliconFlow：对话 `Qwen/Qwen2.5-32B-Instruct`，向量 `BAAI/bge-large-zh-v1.5`（均可在配置中更换） |
| Python | Python ≥ 3.13、uv、FastMCP 4.2.5、httpx、psycopg 3 |
| 评测 | JUnit 5（评测代码位于后端 `src/test`，不改主代码）+ 自定义跑分脚本 |

---

## 目录结构

```
代码/
├── CampusAIHelp/                     # Spring Boot 多模块后端
│   ├── common-module/                # 公共模块：安全/JWT、RAG、AI 对话、工单、MCP 客户端
│   ├── user-module/                  # 用户端：登录注册、聊天（同步 + SSE）、我的工单
│   ├── admin-module/                 # 管理端 + 人工客服端
│   ├── start-module/                 # 启动模块：application.yml、测试
│   └── pom.xml                       # 父 POM（Spring Boot 3.5.6 / Spring AI 1.1.6）
│
├── campus-ai-web/                    # Vue 3 前端
│   ├── src/api/                      # 接口层（request.js 统一封装）
│   ├── src/components/chat/          # 聊天气泡、输入框、欢迎页
│   ├── src/router/                   # 路由与角色守卫
│   ├── src/stores/                   # Pinia 用户状态
│   ├── src/utils/                    # Markdown 渲染、本地会话存储、时间格式化
│   └── src/views/                    # 聊天/登录/工单 + admin/ + service/
│
├── MCP-Project/mcp-project/          # Python FastMCP 服务
│   └── src/mcp_project/
│       ├── server.py                 # 工具定义（rag_search / create_ticket_draft）
│       ├── rag_query.py              # query 向量化 + pgvector 召回 + 打分
│       ├── config.py                 # 配置读取（环境变量 / Java application*.yml）
│       └── java_client.py            # 建单时回调 Java（透传 JWT）
│
├── campus-ai-eval/                   # RAG 评测集与消融实验
│   ├── dataset/                      # 评测集 + 知识库快照
│   ├── results/                      # 每次实验产物
│   ├── tools/                        # 知识库导出 / hit_count 还原
│   └── 实验报告.md                   # 数字、结论与论文草稿
│
└── 一键启动.bat                      # Windows 一键拉起 Redis + 后端 + 前端
```

---

## 快速开始

### 1. 前置依赖

| 依赖 | 版本 / 说明 |
| --- | --- |
| JDK | **必须 17**。更高版本（如 25）会导致 Lombok 注解处理失效，编译报大量“找不到符号” |
| Maven | 3.9+ |
| Node.js | 18+（项目在 Node 24 下开发） |
| PostgreSQL | 17，需启用 `pgvector` 扩展，库名 `campusaihelp` |
| Redis | 6+，需设置密码（后端配置中读取） |
| uv | 0.13+，用于 Python MCP 服务（可选，不启动则走 Java 本地降级） |
| API Key | 一个 SiliconFlow（或任意 OpenAI 兼容）账号的 Key，用于对话与向量化 |

数据库库表 `sys_user`、`sys_role`、`sys_knowledge_base`、`sys_knowledge_category`、`sys_knowledge_question`、`sys_knowledge_log`、`user_chat_session`、`user_chat_message`、`user_service_ticket` 需预先存在（本仓库不含建库脚本，按现有环境准备）。

### 2. 启动（Windows 一键）

双击根目录的 `一键启动.bat`，脚本会依次：

1. 检查 Redis(6379)、后端(8080)、前端(5173) 端口，已启动的跳过；
2. 依次拉起 Redis → 编译并启动后端 → 启动 Vite；
3. 打开 http://localhost:5173。

> 脚本里硬编码了本机的 Redis / Maven / Node / JDK17 路径，换机器时改开头几行 `set` 即可。
> 一键启动 **不包含** Python MCP 服务，需要时单独启动（见下）。

### 3. 手动启动

```bash
# ① Redis（本机安装路径示例）
cd D:/software/Redis-8.6.3-Windows-x64-msys2-with-Service/Redis-8.6.3-Windows-x64-msys2-with-Service
./redis-server.exe redis.conf

# ② 后端（必须 JDK 17）
cd CampusAIHelp
set JAVA_HOME=D:\develop\jdk          # Windows CMD；bash 用 export JAVA_HOME=...
mvn -o -q -DskipTests install          # 先 install 各模块，start-module 依赖本地仓库 jar
mvn -o -pl start-module spring-boot:run

# ③ Python MCP 服务（可选）
cd MCP-Project/mcp-project
uv sync
uv run mcp-project                     # http://127.0.0.1:8765/mcp

# ④ 前端
cd campus-ai-web
npm install
npm run dev                            # http://localhost:5173
```

启动顺序建议：**PostgreSQL → Redis → 后端 → MCP（可选）→ 前端**。MCP 晚于后端启动也没关系，Java 首次调用时会自动连接；连不上则走本地检索。

### 4. 体验路径

1. 打开 `#/login` 注册一个学生账号 → 自动进入聊天页；
2. 问一个知识库覆盖的问题（如“补考报名时间是什么时候？”），观察流式回答；
3. 问一个知识库没有的问题，AI 询问是否建单 → 同意 → 在“我的工单”确认草稿；
4. 用管理员账号登录 → 管理后台维护知识库；用客服账号登录 → 工作台回复工单、提交知识入库申请。

---

## 配置说明

后端配置位于 `CampusAIHelp/start-module/src/main/resources/`：

- `application.yml`：主配置（端口、数据源、Redis、Spring AI、SSE 超时等）；
- `application-dev.yml`：本地敏感配置（数据库账号密码、Redis 密码、JWT 密钥），**已被 `.gitignore` 忽略，不随仓库分发**。

主要配置项（不列具体值）：

| 配置键 | 说明 |
| --- | --- |
| `server.port` | 后端端口，默认 8080 |
| `spring.datasource.url / username / password` | PostgreSQL 连接（账号密码通过 `zzs.datasource.*` 变量引用） |
| `spring.data.redis.host / port / password / database` | Redis 连接（本项目使用 **database 12**） |
| `zzs.jwt.secret` | JWT 签名密钥（`application-dev.yml`） |
| `spring.ai.openai.base-url / api-key` | OpenAI 兼容服务地址与密钥（SiliconFlow） |
| `spring.ai.openai.chat.options.model` | 对话模型 |
| `spring.ai.openai.embedding.options.model` | 向量模型 |
| `spring.mvc.async.request-timeout` | SSE 异步超时（当前 300000ms，需大于最长回答耗时） |
| `campus.mcp.enabled` | 是否启用 MCP 客户端（默认 true） |
| `campus.mcp.server-url / endpoint` | MCP 地址（默认 `http://127.0.0.1:8765`、`/mcp`） |
| `campus.mcp.request-timeout-seconds` | MCP 调用超时（默认 60s） |

前端配置：`campus-ai-web/vite.config.js` 中 `/api` 默认代理到 `http://localhost:8080`，可用环境变量 `VITE_API_TARGET` 临时改指向。

Python 配置：优先读环境变量 `CAMPUS_MCP_*`，缺省时运行时读取 Java 的 `application*.yml`，不复制密钥。详见 [MCP-Project README](MCP-Project/mcp-project/README.md)。

---

## 核心链路

### 1. 登录与鉴权

- `POST /api/system/login` 校验账号密码 → 生成 JWT，同时写入 Redis `campus:user:token:<userId>`（约 2 小时 TTL）；
- 前端把 token 存 localStorage，之后每个请求带 `Authorization: Bearer <token>`；
- `JwtAuthenticationFilter` 校验签名与 Redis 中的 token；`/api/user/chat/**`、`/api/user/ai-tools/rag-search`、登录注册接口放行（游客可用），其余接口默认要求登录；
- 管理端接口额外用 `@PreAuthorize("hasRole('ADMIN')")` 限制，客服端限制 `CUSTOMER`；
- 角色码：`ADMIN`（管理员）、`CUSTOMER`（人工客服），其余视为普通学生。前端按角色决定落地页：管理员 → 管理后台，客服 → 工作台，学生 → 聊天页。

### 2. RAG 检索

完整流程：

1. **召回**：对用户问题做向量化，分别从主知识库表 `sys_knowledge_base` 和相似问法表 `sys_knowledge_question` 各取余弦距离最近的 10 条（`1 - (embedding <=> query)` 即向量分）；
2. **打分**：`finalScore = 0.7 × 向量分 + 0.2 × 关键词分 + 0.1 × 优先级分`
   - 关键词分：命中关键词占比，命中即保底 0.3，最高 1.0；
   - 优先级分：`min(priority, 10) / 10`，为空或 0 按 1 处理；
3. **去重排序**：按知识主表 id 去重保留最高分，降序；
4. **阈值过滤**：丢弃低于 `0.4` 的结果，取 `topN`（聊天链路 10、MCP 工具默认 5、上限 20）；
5. **上下文拼装**：命中条目拼成 `【片段1】\n问题：...\n答案：...` 注入系统提示词；同时把命中的知识 id 记到消息上，并把 `hit_count + 1`。

检索有两条等价路径：

- **MCP 路径（优先）**：Java 调 Python `rag_search`，Python 自己完成向量化与查库；
- **本地路径（降级）**：MCP 不可用时，Java 进程内 `RagRetrieveService` 用同一套 SQL、权重与阈值计算。

两条路径的口径经过逐条比对，条目、得分与上下文完全一致。

### 3. SSE 流式对话

`POST /api/user/chat/send/stream` 返回 `text/event-stream`，`data` 一律为 JSON 字符串（避免回答换行破坏分帧）：

| 事件 | data | 含义 |
| --- | --- | --- |
| `delta` | `{"text":"增量文本"}` | 增量回答，前端逐字追加 |
| `done` | `ChatSendVO` JSON | 本轮结束，含落库后的 messageId / 游客消息下标 |
| `error` | `{"msg":"错误提示"}` | 本轮失败，不会有 `done` |

要点：

- 前端用 `fetch + ReadableStream` 读取（`EventSource` 不支持 POST），点击“停止生成”触发 `AbortController.abort()`；
- 连接断开后，Java 的 `doOnCancel` 取消对上游大模型的订阅，停止生成，并把“提问 + 已生成部分”落库；
- 生成中输入框按钮变为“停止”；切换会话不会中断其它会话的生成。

### 4. 工单生命周期

```
AI/用户创建草稿(-1) ──用户确认──► 待处理(0) ──客服回复──► 处理中(1) ──客服完结──► 已解决(2) ──► 已关闭(3)
        └──用户取消──► 删除
```

- 用户手写工单直接进入 `0`（待处理）；
- AI 工具只创建 `-1` 草稿，必须由用户在“我的工单”确认后才进入人工队列；
- 已提交或客服已回复的工单不允许用户再改内容；
- 客服回复/关闭、管理员只读列表分别走 `/api/service/ticket/**` 与 `/api/system/...` 下的管理接口。

### 5. 知识入库申请

1. 人工客服在工单 `已解决/已关闭` 后，可把处理经验整理成知识入库申请提交；
2. 申请先写入知识库表，状态为 `2`（待审核），不会参与检索；
3. 管理员在管理后台审批：
   - **通过** → 执行向量化（知识 + 相似问），状态置 `1`（上线），立即参与检索；
   - **驳回** → 保留理由，状态回退；
   - 也可修改内容后再入库。

---

## MCP 集成

Python 服务位于 `MCP-Project/mcp-project`，通过 streamable-http 暴露两个工具：

| 工具 | 执行方 | 鉴权 |
| --- | --- | --- |
| `rag_search` | **Python 自己**：调 SiliconFlow embedding → 直连 PostgreSQL/pgvector 召回 → 本地打分 | 无需登录 |
| `create_ticket_draft` | **Java**：`POST /api/user/ai-tools/ticket-draft` | 必须带 `Authorization: Bearer <JWT>` |

调用关系：

- Java 聊天链路 → MCP `rag_search` → Python 查库返回 `{count, items, context}`；
- LLM 决定建单 → Java 本地 `@Tool createTicketDraft` → MCP `create_ticket_draft` → 带同一个 JWT 回调 Java → `TicketService.createDraft`（透传文案，不允许匿名）；
- MCP 不可用：RAG 回退 Java 本地检索；建单回退 Java 本地 `TicketService`。

实现要点：

- Java 侧自建 `CampusMcpClient`（未用 Spring AI 自动装配），因为自动装配的请求头是全局静态的，无法按用户透传 JWT；这里用 ThreadLocal + `transportContextProvider` 把当前请求的 Authorization 注入本次 MCP HTTP 请求头；
- 连接失败进入 30 秒冷却并自动重连，避免 MCP 未启动时每轮对话都等超时；
- Python 侧 `rag_search` 是同步函数，FastMCP 会放到线程池执行，避免阻塞事件循环；
- Python 控制台会打印每次工具调用：`[工具] rag_search 开始/完成 命中=N 耗时=xxms`，便于确认走的是哪条链路。

配置与独立部署方式见 [MCP-Project/mcp-project/README.md](MCP-Project/mcp-project/README.md)。

---

## 接口概览

所有接口统一响应 `{ code, msg, data }`，HTTP 状态恒为 200，以 `code === 200` 判断成功（`9001` 参数错误、`401` 未登录/登录失效）。

### 认证

| 方法 | 路径 | 说明 | 鉴权 |
| --- | --- | --- | --- |
| POST | `/api/system/register` | 注册 | 匿名 |
| POST | `/api/system/login` | 登录，返回 token 与角色 | 匿名 |
| POST | `/api/system/logout` | 退出登录 | 登录 |

### 用户端 · 聊天

| 方法 | 路径 | 说明 | 鉴权 |
| --- | --- | --- | --- |
| POST | `/api/user/chat/session/create` | 新建会话（登录写库 / 游客返回 UUID） | 游客/登录 |
| POST | `/api/user/chat/send` | 同步问答（保留，便于调试/回退） | 游客/登录 |
| POST | `/api/user/chat/send/stream` | SSE 流式问答 | 游客/登录 |
| GET | `/api/user/chat/message/list` | 会话历史消息 | 游客/登录 |
| PUT | `/api/user/chat/message/feedback` | 消息点赞/点踩 | 游客/登录 |

### 用户端 · 工单

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/user/ticket/create` | 用户手写并提交工单 |
| GET | `/api/user/ticket/list` | 我的工单列表 |
| POST | `/api/user/ticket/{ticketId}/confirm` | 确认 AI 草稿 |
| POST | `/api/user/ticket/{ticketId}/cancel` | 取消草稿 |
| POST | `/api/user/ticket/{ticketId}/update` | 修改未受理工单 |

### 管理端（均需 `ADMIN`）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/system/admin/list` | 用户列表 |
| POST | `/api/system/admin/add` | 新增用户 |
| PUT | `/api/system/admin/update` | 编辑用户 |
| PUT | `/api/system/admin/resetPwd/{userId}` | 重置密码 |
| PUT | `/api/system/admin/status/{userId}/{status}` | 启用/禁用 |
| GET | `/api/system/admin/knowledge/category/list` | 分类列表 |
| GET | `/api/system/admin/knowledge/category/options` | 分类下拉选项 |
| POST | `/api/system/admin/knowledge/category/add` | 新增分类 |
| PUT | `/api/system/admin/knowledge/category/update` | 更新分类 |
| DELETE | `/api/system/admin/knowledge/delete/{id}` | 删除分类 |
| POST | `/api/system/admin/knowledge/add` | 新增知识（做向量化） |
| GET | `/api/system/admin/knowledge/list` | 知识列表（筛选/分页） |
| GET | `/api/system/admin/knowledge/{id}` | 知识详情 |
| PUT | `/api/system/admin/knowledge/update` | 更新知识 |
| DELETE | `/api/system/admin/knowledge/{id}` | 删除知识 |
| DELETE | `/api/system/admin/knowledge/batch` | 批量删除 |
| PUT | `/api/system/admin/knowledge/status/{id}/{status}` | 启用/停用 |
| PUT | `/api/system/admin/knowledge/reEmbed/{id}` | 重新向量化 |
| POST/PUT/DELETE | `/api/system/admin/knowledge/similar/**` | 相似问法增改删 |
| GET | `/api/system/admin/knowledge-apply/list` | 入库申请列表 |
| PUT | `/api/system/admin/knowledge-apply/update` | 修改申请内容 |
| POST | `/api/system/admin/knowledge-apply/accept` | 通过并入库 |
| POST | `/api/system/admin/knowledge-apply/reject` | 驳回 |

### 客服端（需 `CUSTOMER`）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/service/ticket/list` | 工单列表 |
| POST | `/api/service/ticket/{ticketId}/reply` | 回复工单 |
| POST | `/api/service/ticket/{ticketId}/close` | 关闭工单 |
| POST | `/api/service/knowledge-apply/submit` | 提交知识入库申请 |
| PUT | `/api/service/knowledge-apply/update` | 修改本人申请 |
| GET | `/api/service/knowledge-apply/my-list` | 我的申请列表 |

### AI 工具（给 MCP 用）

| 方法 | 路径 | 说明 | 鉴权 |
| --- | --- | --- | --- |
| POST | `/api/user/ai-tools/rag-search` | 走 Java 本地 RAG（Python 已不调用，保留对比/调试） | 匿名 |
| POST | `/api/user/ai-tools/ticket-draft` | 创建工单草稿（status=-1） | JWT |

---

## RAG 评测与消融

`campus-ai-eval/` 是一套独立的评测工程，评测代码全部位于后端 `src/test` 下，不修改任何生产代码。

- **数据集**：80 条人工标注问题（40 条可答 / 22 条无覆盖 / 10 条多轮 / 8 条多轮+知识组合），附知识库只读快照；
- **实验 1 · 检索基线**：recall@k、MRR、误召回，不调用大模型；
- **实验 2 · 参数消融**：阈值扫描（0.40~0.70）、多轮问题拼接对照；
- **实验 3 · 对话消融**：无 RAG / 有 RAG / 有 RAG+多轮记忆三条件，调用真实大模型；
- 产物统一写入 `campus-ai-eval/results/`，结论见 `实验报告.md`。

运行示例（需 JDK 17，在 `CampusAIHelp` 目录执行）：

```bash
mvn -o -pl start-module -am test -Dtest=RagEvalTest -Dsurefire.failIfNoSpecifiedTests=false
mvn -o -pl start-module -am test -Dtest=RagTuneEvalTest -Dsurefire.failIfNoSpecifiedTests=false
mvn -o -pl start-module -am test -Dtest=RagAblationEvalTest -Dsurefire.failIfNoSpecifiedTests=false -Deval.limit=1
```

> 检索实验会累加 `hit_count`，跑完请用 `tools/RestoreHitCount.java` 按快照还原。

---

## 测试与构建

```bash
# 后端全量安装 + 单元/接口测试（需 JDK 17）
cd CampusAIHelp
mvn -o -DskipTests install
mvn -o test -Dtest='!RagEvalTest,!RagTuneEvalTest,!RagAblationEvalTest,!SimilarQuestionSeederTest'

# 前端生产构建
cd campus-ai-web
npm run build        # 产物 dist/
```

当前回归测试覆盖注册登录、知识入库审批闭环、工单用户编辑、应用启动等场景（约 37 个用例，不含评测类测试）。

---

## 注意事项与常见问题

- **必须用 JDK 17**：默认 `JAVA_HOME` 若指向 JDK 21/25，Lombok 可能失效，编译报“找不到符号”；启动脚本已强制指定。
- **后端未开启 CORS**：开发靠 Vite 代理，生产请用 Nginx 把 `/api` 反代到后端。
- **GET 接口带 JSON body**：部分列表接口沿用 GET + body，前端统一用 `XMLHttpRequest` 发送（`fetch` 不允许 GET 带 body）。
- **控制台中文乱码**：Windows CMD 默认 GBK，用 UTF-8 终端打开日志，或 `iconv -f GBK -t UTF-8` 转换。
- **Redis 使用 database 12**：清理游客会话时记得 `-n 12`，否则 `DEL` 看不到 key。
- **MCP 为可选组件**：不启动时 Java 自动降级，功能不受影响；启动后 `rag_search` 走 Python，控制台会打印 `[工具] rag_search ...` 日志。
- **MCP 检索会写 `hit_count`**：Python 命中后 `hit_count + 1`，与 Java 原逻辑一致，用于管理端统计。
- **敏感配置不入库**：`application-dev.yml`、`.env` 已被 `.gitignore` 忽略；仓库里只保留配置键名，不要提交任何真实密钥。
- **端口占用**：8080 后端 / 5173 前端 / 8765 MCP / 6379 Redis / 5432 PostgreSQL，冲突时先查 `netstat -ano | findstr :端口`。

---

## License

本项目为个人毕业设计，仅供学习与交流使用。
