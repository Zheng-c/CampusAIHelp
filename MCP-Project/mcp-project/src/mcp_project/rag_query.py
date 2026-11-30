"""校园知识库检索（Python 端自实现）。

与 Java 的 RagRetrieveService 保持同一口径，便于两边结果对齐：
1. 调 SiliconFlow 的 OpenAI 兼容接口，把 query 转成向量；
2. PostgreSQL 两路向量召回（主知识库 + 相似问法），各取前 10；
3. finalScore = 0.7 * 向量分 + 0.2 * 关键词分 + 0.1 * 优先级分；
4. 按知识库主表 id 去重保留高分，降序后丢弃低于 0.4 的条目，取 topN；
5. 返回 {count, items, context}，字段与 Java 的 RagItemDTO 一致。

本模块只读知识库；唯一的写操作是命中后 hit_count + 1（统计口径与 Java 原实现一致）。
知识条目的新增 / 入库仍然只在 Java 管理端完成。
"""

import logging
from decimal import ROUND_HALF_UP, Decimal

import httpx
import psycopg
from psycopg.rows import dict_row

from mcp_project.config import EmbeddingSettings, PgSettings, embedding_settings, pg_settings

logger = logging.getLogger("campus_ai_mcp.rag")

EMBEDDING_TIMEOUT_SECONDS = 30.0
DB_CONNECT_TIMEOUT_SECONDS = 5

WEIGHT_VECTOR = 0.7
WEIGHT_KEYWORD = 0.2
WEIGHT_PRIORITY = 0.1
MIN_SCORE_THRESHOLD = 0.4
MAX_PRIORITY = 10
RECALL_LIMIT_PER_SOURCE = 10
MAX_TOP_N = 20

_SCORE_QUANT = Decimal("0.0001")

_BASE_SQL = """
SELECT
    id AS kb_base_id,
    question AS source_question,
    answer,
    keywords,
    priority,
    (1 - (embedding <=> %s::vector)) AS vector_score
FROM sys_knowledge_base
WHERE status = 1 AND embed_status = 1
ORDER BY embedding <=> %s::vector
LIMIT 10
"""

_SIMILAR_SQL = """
SELECT
    b.id AS kb_base_id,
    q.question AS source_question,
    b.answer,
    b.keywords,
    b.priority,
    (1 - (q.embedding <=> %s::vector)) AS vector_score
FROM sys_knowledge_question q
         INNER JOIN sys_knowledge_base b ON q.kb_id = b.id
WHERE q.status = 1 AND q.embed_status = 1
  AND b.status = 1 AND b.embed_status = 1
ORDER BY q.embedding <=> %s::vector
LIMIT 10
"""

_HIT_COUNT_SQL = "UPDATE sys_knowledge_base SET hit_count = hit_count + 1 WHERE id = %s"


class RagQueryError(RuntimeError):
    """检索失败（配置、模型调用、数据库任一环节），消息中不含密钥/连接串。"""


def _vector_literal(vector: list[float]) -> str:
    return "[" + ",".join(repr(value) for value in vector) + "]"


def _round4(value: float) -> Decimal:
    return Decimal(str(value)).quantize(_SCORE_QUANT, rounding=ROUND_HALF_UP)


def embed_query(text: str, settings: EmbeddingSettings) -> list[float]:
    url = settings.base_url + "/v1/embeddings"
    payload = {"model": settings.model, "input": text, "encoding_format": "float"}
    headers = {"Authorization": f"Bearer {settings.api_key}"}

    try:
        with httpx.Client(timeout=EMBEDDING_TIMEOUT_SECONDS) as client:
            response = client.post(url, json=payload, headers=headers)
    except httpx.HTTPError as exc:
        raise RagQueryError(f"调用向量模型失败（{exc.__class__.__name__}）") from exc

    if response.status_code != 200:
        # 不打响应体，避免把鉴权信息带进日志
        raise RagQueryError(f"向量模型返回异常（HTTP {response.status_code}）")

    try:
        body = response.json()
        return [float(item) for item in body["data"][0]["embedding"]]
    except (ValueError, KeyError, IndexError, TypeError) as exc:
        raise RagQueryError("向量模型返回格式异常") from exc


def _keyword_score(query: str, keywords: str | None) -> Decimal:
    if not keywords or not keywords.strip():
        return _round4(0.0)

    parts = keywords.split(",")
    hit = sum(1 for keyword in parts if keyword.strip() in query)
    score = 0.3 + 0.7 * (hit / len(parts)) if hit > 0 else 0.0
    return _round4(score)


def _priority_score(priority: int | None) -> Decimal:
    value = priority or 1
    return _round4(min(value, MAX_PRIORITY) / MAX_PRIORITY)


def _score_item(query: str, row: dict) -> dict:
    vector_score = float(row["vector_score"])
    keyword_score = _keyword_score(query, row["keywords"])
    priority_score = _priority_score(row["priority"])

    final_score = (
        WEIGHT_VECTOR * vector_score
        + WEIGHT_KEYWORD * float(keyword_score)
        + WEIGHT_PRIORITY * float(priority_score)
    )

    return {
        "kbBaseId": row["kb_base_id"],
        "sourceQuestion": row["source_question"],
        "answer": row["answer"],
        "keywords": row["keywords"],
        "priority": row["priority"],
        "vectorScore": round(vector_score, 6),
        "keywordScore": float(keyword_score),
        "finalScore": float(_round4(final_score)),
    }


def _connect(settings: PgSettings) -> psycopg.Connection:
    return psycopg.connect(
        host=settings.host,
        port=settings.port,
        dbname=settings.dbname,
        user=settings.user,
        password=settings.password,
        connect_timeout=DB_CONNECT_TIMEOUT_SECONDS,
        row_factory=dict_row,
    )


def _increment_hit_count(conn: psycopg.Connection, items: list[dict]) -> None:
    """命中统计；失败只记日志，不影响检索结果（与 Java 原实现一致）。"""
    try:
        with conn.cursor() as cursor:
            for item in items:
                cursor.execute(_HIT_COUNT_SQL, (item["kbBaseId"],))
        conn.commit()
    except psycopg.Error:
        conn.rollback()
        logger.warning("更新知识命中次数失败，已跳过统计")


def build_context(items: list[dict]) -> str:
    if not items:
        return ""

    fragments = []
    for index, item in enumerate(items, start=1):
        answer = item["answer"] if item["answer"] is not None else ""
        fragments.append(f"【片段{index}】\n问题：{item['sourceQuestion']}\n答案：{answer}\n\n")
    return "".join(fragments)


def search(query: str, top_n: int = 5) -> dict:
    query = (query or "").strip()
    if not query:
        raise RagQueryError("检索问题不能为空")
    top_n = max(1, min(int(top_n), MAX_TOP_N))

    try:
        embedding_settings_value = embedding_settings()
        db_settings = pg_settings()
    except Exception as exc:  # RagConfigError
        raise RagQueryError(str(exc)) from exc

    vector = _vector_literal(embed_query(query, embedding_settings_value))

    try:
        with _connect(db_settings) as conn:
            with conn.cursor() as cursor:
                cursor.execute(_BASE_SQL, (vector, vector))
                base_rows = cursor.fetchall()
                cursor.execute(_SIMILAR_SQL, (vector, vector))
                similar_rows = cursor.fetchall()

            scored = [_score_item(query, row) for row in base_rows + similar_rows]

            best_by_kb: dict[int, dict] = {}
            for item in scored:
                current = best_by_kb.get(item["kbBaseId"])
                if current is None or item["finalScore"] > current["finalScore"]:
                    best_by_kb[item["kbBaseId"]] = item

            ranked = sorted(best_by_kb.values(), key=lambda item: item["finalScore"], reverse=True)
            filtered = [item for item in ranked if item["finalScore"] >= MIN_SCORE_THRESHOLD][:top_n]

            if filtered:
                _increment_hit_count(conn, filtered)
    except psycopg.Error as exc:
        raise RagQueryError(f"知识库连接或查询失败（{exc.__class__.__name__}）") from exc

    logger.info(
        "RAG 召回完成：query=%r 候选=%s 命中=%s 最高分=%s",
        query,
        len(scored),
        len(filtered),
        filtered[0]["finalScore"] if filtered else "无",
    )
    return {"count": len(filtered), "items": filtered, "context": build_context(filtered)}
