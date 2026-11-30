package com.nangfang.commonmodule.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.Content;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 【新增 2026-11-26】Java 侧的 MCP 客户端，连接 Python FastMCP 服务（campus-ai-tools）。
 *
 * <p>为什么不用 Spring AI 自动装配的 MCP 客户端：建单工具需要"按请求"携带当前用户的 JWT，
 * 而自动装配的连接是全局静态请求头，无法做到每个用户不同。这里手工构建一个共享的
 * streamable-http 客户端，用 thread-local + McpTransportContext 在每次调用时注入
 * Authorization，既复用连接握手，又能按请求透传身份。</p>
 *
 * <p>线程模型：MCP 同步客户端会阻塞当前线程，工具/检索调用本身也是同步的，
 * 所以 thread-local 在设置与调用之间不会被切线程，使用安全。</p>
 *
 * <p>失败语义：连接不上/握手失败抛 {@link McpUnavailableException}，调用方可以降级到本地实现；
 * 工具本身报错（如缺登录凭证）抛 {@link McpToolErrorException}，调用方应把它当作业务结果展示。</p>
 */
@Slf4j
@Component
public class CampusMcpClient {

    private static final String AUTH_CONTEXT_KEY = "authorization";
    private static final long RETRY_AFTER_MILLIS = 30_000L;

    public static final String TOOL_RAG_SEARCH = "rag_search";
    public static final String TOOL_CREATE_TICKET_DRAFT = "create_ticket_draft";

    @Value("${campus.mcp.enabled:true}")
    private boolean enabled;

    @Value("${campus.mcp.server-url:http://127.0.0.1:8765}")
    private String serverUrl;

    @Value("${campus.mcp.endpoint:/mcp}")
    private String endpoint;

    @Value("${campus.mcp.request-timeout-seconds:60}")
    private long requestTimeoutSeconds;

    private final ObjectMapper objectMapper;

    /** 当前线程正在处理的请求所带的 Authorization（含 "Bearer " 前缀）；为空表示匿名调用。 */
    private final ThreadLocal<String> currentAuthorization = new ThreadLocal<>();

    private volatile McpSyncClient client;

    /** 连接失败后的冷却截止时间，避免 MCP 服务没启动时每轮对话都等一次连接超时。 */
    private volatile long retryAfterMillis;

    public CampusMcpClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 校园知识库检索（rag_search）。该工具允许匿名，不需要 JWT。
     *
     * @return 后端返回的 {count, items, context}
     */
    public Map<String, Object> searchKnowledge(String query, Integer topN) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("query", query);
        if (topN != null) {
            arguments.put("top_n", topN);
        }
        return callTool(TOOL_RAG_SEARCH, arguments, null);
    }

    /**
     * 创建工单草稿（create_ticket_draft）。必须有登录用户，authorization 形如 "Bearer xxx"。
     *
     * @return 后端返回的 {ticketId, message}
     */
    public Map<String, Object> createTicketDraft(String title, String content, String authorization) {
        if (authorization == null || authorization.isBlank()) {
            throw new McpToolErrorException("缺少登录凭证：无法创建工单");
        }
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("title", title);
        arguments.put("content", content);
        return callTool(TOOL_CREATE_TICKET_DRAFT, arguments, authorization);
    }

    private Map<String, Object> callTool(String toolName, Map<String, Object> arguments, String authorization) {
        McpSyncClient mcp = getClient();
        if (authorization != null && !authorization.isBlank()) {
            currentAuthorization.set(authorization);
        }
        try {
            CallToolResult result = mcp.callTool(new CallToolRequest(toolName, arguments));
            return parseResult(toolName, result);
        } catch (McpUnavailableException e) {
            // 连接已失效（服务重启/断开）：丢掉旧客户端，冷却后下次调用重新握手
            resetClient();
            throw e;
        } catch (McpToolErrorException e) {
            throw e;
        } catch (RuntimeException e) {
            // JSON-RPC / 网络层面的异常统一视为"服务不可用"，交给调用方降级
            resetClient();
            throw new McpUnavailableException("调用 MCP 工具 " + toolName + " 失败：" + e.getMessage(), e);
        } finally {
            currentAuthorization.remove();
        }
    }

    private McpSyncClient getClient() {
        if (!enabled) {
            throw new McpUnavailableException("MCP 客户端未启用");
        }
        if (System.currentTimeMillis() < retryAfterMillis) {
            throw new McpUnavailableException("MCP 服务暂不可用（冷却中）");
        }
        McpSyncClient local = client;
        if (local != null) {
            return local;
        }
        synchronized (this) {
            if (client != null) {
                return client;
            }
            try {
                McpSyncClient built = buildClient();
                built.initialize();
                client = built;
                log.info("MCP 客户端已连接：{}{}", serverUrl, endpoint);
                return built;
            } catch (Exception e) {
                retryAfterMillis = System.currentTimeMillis() + RETRY_AFTER_MILLIS;
                log.warn("MCP 服务不可用，{}s 内降级本地实现：{}", RETRY_AFTER_MILLIS / 1000, e.toString());
                throw new McpUnavailableException("MCP 服务不可用：" + e.getMessage(), e);
            }
        }
    }

    /** 连接失效时丢弃旧客户端，并进入冷却期，避免每轮对话都直接撞已断的连接。 */
    private synchronized void resetClient() {
        McpSyncClient local = client;
        client = null;
        retryAfterMillis = System.currentTimeMillis() + RETRY_AFTER_MILLIS;
        if (local != null) {
            try {
                local.closeGracefully();
            } catch (Exception ignored) {
                // 连接已经坏了，关闭失败无需处理
            }
        }
    }

    private McpSyncClient buildClient() {        McpSyncHttpClientRequestCustomizer headerCustomizer =
                (requestBuilder, method, uri, body, transportContext) -> {
                    Object authorization = transportContext == null
                            ? null : transportContext.get(AUTH_CONTEXT_KEY);
                    if (authorization != null && !authorization.toString().isBlank()) {
                        requestBuilder.header("Authorization", authorization.toString());
                    }
                };

        HttpClientStreamableHttpTransport transport = HttpClientStreamableHttpTransport
                .builder(serverUrl)
                .endpoint(endpoint)
                .connectTimeout(Duration.ofSeconds(5))
                .httpRequestCustomizer(headerCustomizer)
                .build();

        return McpClient.sync(transport)
                .requestTimeout(Duration.ofSeconds(requestTimeoutSeconds))
                .initializationTimeout(Duration.ofSeconds(10))
                // 每次调用时读取 thread-local，把当前请求的 JWT 放进本次 HTTP 请求头
                .transportContextProvider(() -> {
                    String authorization = currentAuthorization.get();
                    return authorization == null || authorization.isBlank()
                            ? McpTransportContext.EMPTY
                            : McpTransportContext.create(Map.of(AUTH_CONTEXT_KEY, authorization));
                })
                .build();
    }

    private Map<String, Object> parseResult(String toolName, CallToolResult result) {
        String text = extractText(result);
        if (Boolean.TRUE.equals(result.isError())) {
            throw new McpToolErrorException(text.isBlank() ? "MCP 工具执行失败：" + toolName : text);
        }
        Object structured = result.structuredContent();
        if (structured instanceof Map<?, ?> map) {
            return toStringKeyMap(map);
        }
        if (text != null && !text.isBlank()) {
            try {
                return objectMapper.readValue(text, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
            } catch (Exception e) {
                log.debug("MCP 工具 {} 返回非 JSON 文本，按纯文本处理", toolName);
                return Map.of("text", text);
            }
        }
        return Collections.emptyMap();
    }

    private String extractText(CallToolResult result) {
        List<Content> contents = result.content();
        if (contents == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Content content : contents) {
            if (content instanceof TextContent textContent && textContent.text() != null) {
                if (!sb.isEmpty()) {
                    sb.append('\n');
                }
                sb.append(textContent.text());
            }
        }
        return sb.toString();
    }

    private Map<String, Object> toStringKeyMap(Map<?, ?> map) {
        Map<String, Object> result = new LinkedHashMap<>();
        map.forEach((key, value) -> result.put(String.valueOf(key), value));
        return result;
    }

    @PreDestroy
    public void close() {
        McpSyncClient local = client;
        if (local != null) {
            try {
                local.closeGracefully();
            } catch (Exception e) {
                log.debug("关闭 MCP 客户端时出错：{}", e.getMessage());
            }
        }
    }

    /** MCP 服务连接/握手层面不可用，调用方应降级。 */
    public static class McpUnavailableException extends RuntimeException {
        public McpUnavailableException(String message) {
            super(message);
        }

        public McpUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** MCP 工具正常返回了业务错误（如缺登录凭证），调用方应按业务失败处理。 */
    public static class McpToolErrorException extends RuntimeException {
        public McpToolErrorException(String message) {
            super(message);
        }
    }
}
