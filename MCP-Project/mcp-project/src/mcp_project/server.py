"""校园 AI MCP 工具服务（FastMCP）。

把校园智能客服系统的两项能力封装成 MCP 工具，供任意 MCP 客户端调用：
- rag_search          校园知识库检索：本服务自行完成 query 向量化与 PostgreSQL 召回
- create_ticket_draft 为当前登录用户创建工单草稿：仍调 Java 后端，写入与鉴权留在 Java

身份传递：create_ticket_draft 依赖 MCP 的 HTTP 请求头 Authorization: Bearer <JWT>，
本服务把同一个头原样转发给 Java 后端，不在本地解析或保存 token。
rag_search 不读 token，匿名即可调用。

启动：
    uv run mcp-project                       # 等价于 python -m mcp_project
    MCP_HOST=127.0.0.1 MCP_PORT=8765 可覆盖监听地址
    CAMPUS_JAVA_BASE_URL=http://127.0.0.1:8080 可覆盖后端地址

RAG 配置（默认从 CampusAIHelp 的 application*.yml 运行时读取，不会打印密钥）：
    CAMPUS_MCP_EMBEDDING_BASE_URL / _API_KEY / _MODEL
    CAMPUS_MCP_PG_HOST / _PORT / _DB / _USER / _PASSWORD
    CAMPUS_JAVA_RESOURCES_DIR  指向 Java 的 resources 目录

MCP 端点：http://<host>:<port>/mcp（streamable-http）
"""

import logging
import os
import time

from fastmcp import FastMCP
from fastmcp.exceptions import ToolError
from fastmcp.server.dependencies import get_http_headers

from mcp_project import java_client, rag_query

logger = logging.getLogger("campus_ai_mcp")


def _configure_logging() -> None:
    """让本服务的日志在 uvicorn 控制台可见。

    uvicorn 只配置它自己的 logger，根 logger 默认是 WARNING，所以这里给
    campus_ai_mcp 单独挂 handler 并关闭向上传递，避免工具日志被吞掉或重复打印。
    """
    if logger.handlers:
        return
    logger.setLevel(logging.INFO)
    handler = logging.StreamHandler()
    handler.setFormatter(
        logging.Formatter("%(asctime)s %(levelname)s %(name)s - %(message)s", "%H:%M:%S")
    )
    logger.addHandler(handler)
    logger.propagate = False


_configure_logging()

mcp = FastMCP(
    name="campus-ai-tools",
    instructions=(
        "校园智能客服工具集。"
        "rag_search 由本服务直接完成向量化与知识库检索，无需登录、不依赖后端。"
        "create_ticket_draft 需要登录：MCP 请求头必须带 Authorization: Bearer <JWT>，"
        "由 Java 后端按该身份建草稿，匿名调用会报错。"
        "回答校园事务问题前先用 rag_search 检索知识库；"
        "检索不到答案且用户明确同意时，再用 create_ticket_draft 建工单草稿。"
    ),
)


def _require_authorization() -> str:
    """从当前 MCP HTTP 请求头取用户 JWT；stdio 或未携带时直接报错。"""
    headers = get_http_headers(include={"authorization"}) or {}
    authorization = headers.get("authorization")
    if not authorization:
        raise ToolError("缺少登录凭证：请在 MCP 请求头携带 Authorization: Bearer <JWT>")
    return authorization


@mcp.tool(
    name="rag_search",
    description=(
        "校园知识库检索。当需要回答学校政策、教务教学、奖助勤贷、宿舍后勤、财务缴费、"
        "网络信息化、就业升学等校园事务问题时调用，返回按相关度降序的标准问答条目，"
        "以及可直接引用的上下文文本。知识库没有命中时返回空列表，此时应如实告知用户。"
        "参数：query 为检索用问题（可把上文关键词一并带上）；top_n 为返回条数，默认 5，最大 20。"
        "该工具无需登录即可调用。"
    ),
    timeout=120,
)
def rag_search(query: str, top_n: int = 5) -> dict:
    query = (query or "").strip()
    if not query:
        raise ToolError("检索问题不能为空")

    started = time.perf_counter()
    logger.info("[工具] rag_search 开始 query=%r top_n=%s", query, top_n)
    try:
        data = rag_query.search(query, top_n)
    except rag_query.RagQueryError as exc:
        logger.warning(
            "[工具] rag_search 失败 耗时=%.0fms：%s",
            (time.perf_counter() - started) * 1000,
            exc,
        )
        raise ToolError(str(exc)) from exc

    logger.info(
        "[工具] rag_search 完成 命中=%s 耗时=%.0fms",
        data.get("count"),
        (time.perf_counter() - started) * 1000,
    )
    return data


@mcp.tool(
    name="create_ticket_draft",
    description=(
        "当知识库中找不到答案、且用户明确同意创建工单时，为用户准备一份工单草稿。"
        "必须在用户明确表示同意后（如“好的”“麻烦你”“可以”）才可调用，不要擅自调用。"
        "调用后请告知用户工单号，并提醒用户“请在工单列表确认后提交”。"
        "参数：title 用一句话概括问题（例如“宿舍热水器故障”）；"
        "content 汇总用户描述的现象、地点、时间等细节，信息不全也可先出草稿。"
        "该工具需要登录：MCP 请求头必须携带 Authorization: Bearer <JWT>。"
    ),
    timeout=30,
)
async def create_ticket_draft(title: str, content: str) -> dict:
    authorization = _require_authorization()
    title = (title or "").strip()
    content = (content or "").strip()
    if not title:
        raise ToolError("工单标题不能为空")
    if not content:
        raise ToolError("工单内容不能为空")

    started = time.perf_counter()
    logger.info("[工具] create_ticket_draft 开始 title=%r", title)
    try:
        data = await java_client.create_ticket_draft(title, content, authorization)
    except java_client.JavaApiError as exc:
        logger.warning(
            "[工具] create_ticket_draft 失败 耗时=%.0fms：%s",
            (time.perf_counter() - started) * 1000,
            exc,
        )
        raise ToolError(str(exc)) from exc

    ticket_id = data.get("ticketId")
    logger.info(
        "[工具] create_ticket_draft 成功 ticketId=%s 耗时=%.0fms",
        ticket_id,
        (time.perf_counter() - started) * 1000,
    )
    return {
        "ticketId": ticket_id,
        "message": f"工单草稿已创建成功，工单号：{ticket_id}。请提醒用户到工单列表确认后提交。",
    }


def main() -> None:
    host = os.getenv("MCP_HOST", "127.0.0.1")
    port = int(os.getenv("MCP_PORT", "8765"))
    logger.info("启动 campus-ai-tools MCP 服务，端点 http://%s:%s/mcp", host, port)
    mcp.run(transport="http", host=host, port=port)


if __name__ == "__main__":
    main()
