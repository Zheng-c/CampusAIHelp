"""RAG 查询配置。

Python 端只负责「查询」：query 向量化 + 知识库召回；知识库写入仍在 Java。
因此这里只需要 embedding 与 PostgreSQL 两组配置。

取值优先级：
1. 环境变量（CAMPUS_MCP_EMBEDDING_* / CAMPUS_MCP_PG_*）；
2. 没设环境变量时，读取 Java 后端现有的 application.yml 与 application-<profile>.yml。

这样做是为了不在本仓库再复制一份密钥：SiliconFlow API Key 与数据库账号本来就在
CampusAIHelp 里维护，Python 运行时按需读取即可。配置值不会被打日志或写回文件。
"""

import os
import re
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path

# 配置文件所在的 Java 资源目录；可用 CAMPUS_JAVA_RESOURCES_DIR 覆盖
DEFAULT_JAVA_RESOURCES_DIR_NAME = Path("CampusAIHelp") / "start-module" / "src" / "main" / "resources"

_PLACEHOLDER = re.compile(r"\$\{([^}:]+)(?::([^}]*))?\}")
_JDBC_POSTGRES = re.compile(r"^jdbc:postgresql://(?P<host>[^/:?]+)(?::(?P<port>\d+))?/(?P<db>[^?]+)")


class RagConfigError(RuntimeError):
    """配置缺失或无法解析时抛出，错误信息里不包含任何密钥值。"""


@dataclass(frozen=True)
class EmbeddingSettings:
    base_url: str
    api_key: str
    model: str


@dataclass(frozen=True)
class PgSettings:
    host: str
    port: int
    dbname: str
    user: str
    password: str


def _project_root() -> Path:
    # src/mcp_project/config.py -> mcp-project 目录
    return Path(__file__).resolve().parents[2]


def _java_resources_dir() -> Path | None:
    override = os.getenv("CAMPUS_JAVA_RESOURCES_DIR")
    if override:
        path = Path(override)
        return path if path.is_dir() else None

    # mcp-project 与 CampusAIHelp 同在「代码」目录下
    code_root = _project_root().parent.parent
    path = code_root / DEFAULT_JAVA_RESOURCES_DIR_NAME
    return path if path.is_dir() else None


def _parse_scalars(text: str) -> dict[str, str]:
    """把 YAML 里的层级映射拍平成 "a.b.c" -> 标量，只处理本项目配置用到的形态。

    不处理列表、锚点、多行字符串；值里的行尾注释（空白 + #）会被去掉。
    """
    scalars: dict[str, str] = {}
    stack: list[tuple[int, str]] = []

    for raw in text.splitlines():
        stripped = raw.strip()
        if not stripped or stripped.startswith("#") or stripped.startswith("- "):
            continue
        if ":" not in stripped:
            continue

        indent = len(raw) - len(raw.lstrip(" "))
        key, _, value = stripped.partition(":")
        key = key.strip().strip("'\"")
        value = value.strip()

        while stack and stack[-1][0] >= indent:
            stack.pop()

        if value == "":
            stack.append((indent, key))
            continue

        if " #" in value:
            value = value.split(" #", 1)[0].rstrip()
        value = value.strip().strip("'\"")
        path = ".".join([k for _, k in stack] + [key])
        scalars[path] = value

    return scalars


def _resolve_placeholders(value: str, scalars: dict[str, str], depth: int = 0) -> str:
    """解析 Spring 风格的 ${key:default} 占位符。"""
    if depth > 5 or "${" not in value:
        return value

    def replace(match: re.Match[str]) -> str:
        resolved = scalars.get(match.group(1))
        if resolved is not None:
            return _resolve_placeholders(resolved, scalars, depth + 1)
        return match.group(2) or ""

    return _PLACEHOLDER.sub(replace, value)


@lru_cache(maxsize=1)
def _java_scalars() -> dict[str, str]:
    """读取 Java 后端配置；目录不存在时返回空字典，交给环境变量兜底。"""
    resources = _java_resources_dir()
    if resources is None:
        return {}

    merged: dict[str, str] = {}
    main_file = resources / "application.yml"
    if not main_file.is_file():
        return {}
    merged.update(_parse_scalars(main_file.read_text(encoding="utf-8")))

    # 与 Spring 一致：application-<active>.yml 覆盖主配置
    active = merged.get("spring.profiles.active", "")
    if active:
        profile_file = resources / f"application-{active.split(',')[0].strip()}.yml"
        if profile_file.is_file():
            merged.update(_parse_scalars(profile_file.read_text(encoding="utf-8")))

    return {key: _resolve_placeholders(value, merged) for key, value in merged.items()}


@lru_cache(maxsize=1)
def embedding_settings() -> EmbeddingSettings:
    java = _java_scalars()
    base_url = (
        os.getenv("CAMPUS_MCP_EMBEDDING_BASE_URL")
        or java.get("spring.ai.openai.base-url")
        or "https://api.siliconflow.cn"
    ).rstrip("/")
    api_key = os.getenv("CAMPUS_MCP_EMBEDDING_API_KEY") or java.get("spring.ai.openai.api-key", "")
    model = (
        os.getenv("CAMPUS_MCP_EMBEDDING_MODEL")
        or java.get("spring.ai.openai.embedding.options.model")
        or "BAAI/bge-large-zh-v1.5"
    )

    if not api_key:
        raise RagConfigError(
            "缺少 embedding API Key：请设置环境变量 CAMPUS_MCP_EMBEDDING_API_KEY，"
            "或确认 CampusAIHelp 的 application.yml 中配置了 spring.ai.openai.api-key"
        )
    return EmbeddingSettings(base_url=base_url, api_key=api_key, model=model)


@lru_cache(maxsize=1)
def pg_settings() -> PgSettings:
    java = _java_scalars()

    host = os.getenv("CAMPUS_MCP_PG_HOST")
    port = os.getenv("CAMPUS_MCP_PG_PORT")
    dbname = os.getenv("CAMPUS_MCP_PG_DB")
    user = os.getenv("CAMPUS_MCP_PG_USER")
    password = os.getenv("CAMPUS_MCP_PG_PASSWORD")

    jdbc_url = java.get("spring.datasource.url", "")
    if jdbc_url and not (host and dbname):
        match = _JDBC_POSTGRES.match(jdbc_url)
        if match:
            host = host or match.group("host")
            port = port or match.group("port") or "5432"
            dbname = dbname or match.group("db")

    user = user or java.get("spring.datasource.username")
    password = password if password is not None else java.get("spring.datasource.password")

    missing = [
        name
        for name, value in (
            ("host", host),
            ("dbname", dbname),
            ("user", user),
            ("password", password),
        )
        if not value
    ]
    if missing:
        raise RagConfigError(
            "缺少数据库配置（%s）：请通过 CAMPUS_MCP_PG_* 环境变量提供，"
            "或确认 CampusAIHelp 的 application.yml / application-<profile>.yml 配置完整"
            % ", ".join(missing)
        )

    return PgSettings(
        host=host,
        port=int(port or "5432"),
        dbname=dbname,
        user=user,
        password=password,
    )
