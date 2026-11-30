# 校园智能客服助手 - Web 前端

基于 RAG 的校园智能客服助手的前端项目，对接 `CampusAIHelp` Spring Boot 后端（端口 8080）。

## 技术栈

- Vue 3（Composition API + `<script setup>`）
- Vite 6（开发服务器内置 `/api` 代理，解决后端未配置 CORS 的问题）
- Vue Router 4（Hash 模式）+ Pinia
- Element Plus（管理后台与表单）
- marked + DOMPurify（AI 回答的 Markdown 渲染与 XSS 过滤）

## 启动方式

前置条件：后端 `CampusAIHelp` 已在 `localhost:8080` 启动（PostgreSQL、Redis 均已就绪）。

```bash
npm install
npm run dev
```

启动后访问 http://localhost:5173

生产构建：

```bash
npm run build     # 产物在 dist/
npm run preview
```

> 注意：生产部署时需要保证 `/api` 仍能转发到后端（如 Nginx 反向代理），因为后端没有开启 CORS。

## 功能说明

| 页面 | 路由 | 说明 |
| --- | --- | --- |
| 智能对话 | `#/chat` | 游客可直接提问（UUID 会话，历史保留 24h）；登录后多会话记录持久化、支持点赞/点踩反馈 |
| 登录/注册 | `#/login` | 账号密码登录、注册 |
| 我的工单 | `#/tickets` | 工单列表、草稿确认/取消（需登录） |
| 用户管理 | `#/admin/users` | 分页查询、新增、编辑、重置密码、启用/禁用（需管理员） |
| 知识分类 | `#/admin/categories` | 分类增删改（需管理员） |
| 知识库管理 | `#/admin/knowledge` | 筛选、增改、批量删除、启停、重新向量化、相似问法管理（需管理员） |

## 目录结构

```
src/
├── api/          # 后端接口对接层（request.js 为统一请求封装）
├── components/chat/   # 聊天页组件（消息气泡 / 输入框 / 欢迎页）
├── router/       # 路由与守卫
├── stores/       # Pinia 用户状态（localStorage 持久化）
├── styles/       # 全局样式与 Markdown 渲染样式
├── utils/        # Markdown 渲染、本地会话存储、时间格式化
└── views/        # 页面（含 admin/ 管理后台）
```

## 与后端对接的约定说明

- 后端所有响应均为 HTTP 200 + `{ code, msg, data }`，前端以 `code === 200` 判断成败；
- 登录态有效期约 2 小时（Redis TTL），过期后接口返回 `code: 401`，前端会自动清除登录态并跳转登录页；
- 对话改走流式接口 `POST /api/user/chat/send/stream`（SSE），见下节；旧的同步接口 `POST /api/user/chat/send` 后端仍保留，前端代码里也注释保留了，可随时回退；
- 会话列表后端暂无接口，前端在 localStorage 中按「游客 / 用户」分别维护会话列表；
- 发送消息后会重新拉取 `message/list`，以获取真实消息 id（用于点赞反馈）。

## 流式对话（SSE）说明

后端新增了 `POST /api/user/chat/send/stream`，前端用 `fetch` + `ReadableStream` 手工解析 SSE 帧（`EventSource` 不支持 POST，所以没用它）。

事件约定，`data` 一律是 JSON 字符串（避免回答里的换行破坏 SSE 的 `data:` 分帧）：

| 事件 | data | 前端行为 |
| --- | --- | --- |
| `delta` | `{"text":"增量文本"}` | 追加到当前会话的临时 AI 气泡，逐字生长 |
| `done` | `ChatSendVO` 的 JSON | 结束，重新拉取 `message/list` 补上真实消息 id |
| `error` | `{"msg":"错误提示"}` | 抛 `ApiError(500)`，弹出错误提示 |

中断：AI 生成中输入框右侧按钮变成「停止」，点击会 `AbortController.abort()` 关闭连接；后端的 `doOnCancel` 感知到取消后停止转发，大模型那侧的 HTTP 请求随之断开，并把「提问 + 已生成的部分回答」落库。

生成中可以随时点左侧其它会话切走，各会话的生成状态互相独立（`pending` 按会话 key 分别保存），不会被强制打断；侧边栏用一个小圆点标记正在生成的会话。

后端侧需要注意两点配置（已在 `application.yml` 中加好）：`spring.mvc.async.request-timeout` 要大于回答耗时，否则 SSE 会被 Tomcat 的 30 秒异步超时提前掐断。

### 多轮记忆与"创建工单"这一类工具轮次

- 游客（`visitorSessionId`）现在也带历史：后端从 Redis 的 `chat:visitor:msg:<vid>` 读最近 10 条注入，登录用户从 `user_chat_message` 读，所以"要不要建工单 → 用户说好"这种跨轮承接不会再失忆。
- 当某一轮模型决定调用 `createTicketDraft` 时，回答不是逐字吐的，而是**在流末尾一次性给出一整段 `delta`**（工具要真正执行、写库，前端无需关心，表现就是这一轮"想一会儿然后整段出现"）。
- 游客即使同意建单，工具也会返回"游客暂不支持提交人工工单"，模型会转述成"需要登录"，这是后端的既定行为；要演示完整建单流程请用登录账号。
- 纯应答（"好的"、"可以"）和承接上一轮的短消息（"宿舍维修"）不再触发知识库检索，避免无关片段把模型带偏。

### 游客会话列表的过期规则

侧边栏的会话列表只存在 localStorage 里（后端没有"会话列表"接口），而游客的对话内容存在 Redis 且 TTL 只有 24 小时，两边生命周期不同就会出问题：**数据已经过期，列表里却还留着标题，点进去是一片空白**。

现在按「和服务端同一套规则」处理：

- 游客会话在创建时写入 `expiresAt = 创建时间 + 24h`，每完成一轮对话（`touchSession`）就续期一次 —— 对应后端每轮 `rightPush` 之后重新 `expire(msgKey, 24, HOURS)`；
- `loadSessions` 读取时过滤掉已过期的会话并回写 localStorage，旧版本没写 `expiresAt` 的数据按 `updatedAt + 24h` 补算，所以上线前遗留的僵尸会话会被自动清掉；
- 登录用户的会话不写 `expiresAt`（数据在 MySQL 永久保留），不受影响；
- 恢复「上次选中的会话」前先用清理后的列表校验，不再无条件恢复；
- 兜底自愈：点进一个游客会话、侧边栏认为它有过往对话，但服务端返回空列表（Redis 过期、或后端重启没开持久化被清空），提示"记录已过期"并把这条会话移除。60 秒内的会话不算过期，避免误伤刚发第一条就被中断的情况。
