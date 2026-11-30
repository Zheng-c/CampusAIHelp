def main() -> None:
    """项目入口：启动 MCP 服务（uv run mcp-project）。"""
    from mcp_project.server import main as run_mcp_server

    run_mcp_server()
