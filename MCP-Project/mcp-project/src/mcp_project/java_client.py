"""Java 后端 HTTP 客户端。

目前只用于 create_ticket_draft：工单属于写操作，必须由 Java 按登录用户身份落库，
所以这里把 MCP 请求头里的 Authorization 原样转发过去，不在本地解析、不落盘、不打印 token。

RAG 检索已于 2026-11-26 迁到 Python 本地（见 rag_query.py），不再是 Java 的 HTTP 回环；
本模块保留 search_knowledge() 仅用于回退/对比调试。

约定：Java 后端统一响应 {code, msg, data}，HTTP 状态恒为 200，成败看 code == 200。
"""

import os

import httpx

DEFAULT_JAVA_BASE_URL = "http://127.0.0.1:8080"
RAG_TIMEOUT_SECONDS = 90.0  # 检索要先调嵌入模型，留足余量
TICKET_TIMEOUT_SECONDS = 15.0


class JavaApiError(Exception):
    """Java 后端返回业务失败或不可达时抛出，由 tool 层转成 ToolError。"""


def _base_url() -> str:
    # 每次调用时读取，便于测试/部署时用环境变量覆盖
    return os.getenv("CAMPUS_JAVA_BASE_URL", DEFAULT_JAVA_BASE_URL).rstrip("/")


async def _post_json(
    path: str, payload: dict, authorization: str | None, timeout: float
) -> dict:
    url = _base_url() + path
    # 匿名接口（rag-search）不传 Authorization 头；有 token 时原样透传
    headers = {"Authorization": authorization} if authorization else {}
    try:
        async with httpx.AsyncClient(timeout=timeout) as client:
            response = await client.post(url, json=payload, headers=headers)
    except httpx.HTTPError as exc:
        # 不打印 headers，避免 token 落日志
        raise JavaApiError(f"无法连接 Java 后端（{url}）：{exc.__class__.__name__}") from exc

    if response.status_code in (401, 403):
        raise JavaApiError("登录已失效或无权访问，请重新登录后重试（JWT 无效或已过期）")

    try:
        body = response.json()
    except ValueError as exc:
        raise JavaApiError(f"Java 后端返回了非 JSON 响应（HTTP {response.status_code}）") from exc

    if not isinstance(body, dict) or body.get("code") != 200:
        message = body.get("msg") if isinstance(body, dict) else None
        raise JavaApiError(message or f"Java 后端返回失败（HTTP {response.status_code}）")

    data = body.get("data")
    return data if isinstance(data, dict) else {}


async def search_knowledge(query: str, top_n: int, authorization: str | None = None) -> dict:
    """【已停用 2026-11-26】RAG 检索改由 rag_query.py 本地完成，rag_search 不再调用本函数。

    保留仅用于需要与 Java 原链路对比、或临时回退时手动调用。
    该接口允许匿名；带了 Authorization 会透传（有效 token 时后端仍会识别登录用户）。
    """
    return await _post_json(
        "/api/user/ai-tools/rag-search",
        {"query": query, "topN": top_n},
        authorization,
        RAG_TIMEOUT_SECONDS,
    )


async def create_ticket_draft(title: str, content: str, authorization: str) -> dict:
    """调 /api/user/ai-tools/ticket-draft，返回 {ticketId}。"""
    return await _post_json(
        "/api/user/ai-tools/ticket-draft",
        {"title": title, "content": content},
        authorization,
        TICKET_TIMEOUT_SECONDS,
    )
