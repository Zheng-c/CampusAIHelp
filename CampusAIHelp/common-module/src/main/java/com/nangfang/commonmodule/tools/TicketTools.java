package com.nangfang.commonmodule.tools;

import com.nangfang.commonmodule.entity.UserServiceTicket;
import com.nangfang.commonmodule.exception.BusinessException;
import com.nangfang.commonmodule.mcp.CampusMcpClient;
import com.nangfang.commonmodule.service.TicketService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component
public class TicketTools {

    @Autowired
    private TicketService ticketService;

    // 【新增 2026-11-26】MCP 客户端：建单动作优先交给 Python MCP 服务执行
    @Autowired
    private CampusMcpClient campusMcpClient;

    /**
     * ⭐ 创建工单草稿
     * 注意返回值里的措辞：引导 AI 告诉用户"工单号"+"请确认后提交"
     */
    @Tool(description = "当用户的问题在知识库中找不到答案，且用户明确同意创建工单时，调用此工具为用户准备一份工单草稿。注意：1）必须在用户明确表示同意后（如'好的'、'麻烦你'、'可以'）才可调用；2）调用后请告知用户工单号，并提醒用户'请在工单界面确认后提交'。")
    public String createTicketDraft(
            @ToolParam(description = "工单标题，用一句话概括用户的问题，例如：宿舍热水器故障") String title,
            @ToolParam(description = "工单详细内容，包含用户描述的具体问题、地点、时间等细节") String content
    ) {
        // 【MCP 集成 2026-11-26】优先把建单动作交给 Python MCP 服务（create_ticket_draft 工具）。
        // 当前用户的原始 JWT 由 JwtAuthenticationFilter 挂在 Authentication.details 上，
        // 这里原样透传给 MCP，再由 MCP 带回首部去调 Java 的 /api/user/ai-tools/ticket-draft。
        // 游客（无 token）或 MCP 服务不可用时，自动走下面的本地原链路，行为与之前完全一致。
        String authorization = currentAuthorization();
        if (authorization != null && campusMcpClient != null && campusMcpClient.isEnabled()) {
            try {
                Map<String, Object> data = campusMcpClient.createTicketDraft(title, content, authorization);
                Object ticketId = data.get("ticketId");
                log.info("MCP create_ticket_draft 成功, ticketId={}", ticketId);
                return String.format(
                        "工单草稿已创建成功。工单号：%s。请在回复中明确告诉用户这个工单号，并提醒用户'请在工单列表确认后提交'。",
                        ticketId
                );
            } catch (CampusMcpClient.McpToolErrorException e) {
                // 工具本身明确报错（如登录状态失效），不再回退，避免重复建单
                return "工单创建失败：" + e.getMessage();
            } catch (CampusMcpClient.McpUnavailableException e) {
                log.warn("MCP 建单不可用，回退本地 TicketService：{}", e.getMessage());
            }
        }

        // 【原链路保留】MCP 未启用 / 游客 / 服务不可用时的本地直接建单
        try {
            UserServiceTicket ticket = ticketService.createDraft(title, content);
            // ⭐ 返回值会被 AI 转述给用户，所以措辞要让 AI 容易理解
            return String.format(
                    "工单草稿已创建成功。工单号：%d。请在回复中明确告诉用户这个工单号，并提醒用户'请在工单列表确认后提交'。",
                    ticket.getId()
            );
        } catch (BusinessException e) {
            return "工单创建失败：" + e.getMessage();
        } catch (Exception e) {
            log.error("AI 创建工单草稿失败", e);
            return "工单创建失败，请稍后重试。";
        }
    }

    /**
     * 【新增 2026-11-26】从 SecurityContext 取当前请求的原始 JWT，拼成 Authorization 头的形式。
     * 无登录态（游客）返回 null。
     */
    private String currentAuthorization() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        Object details = authentication == null ? null : authentication.getDetails();
        if (details instanceof String token && !token.isBlank()) {
            return "Bearer " + token;
        }
        return null;
    }
}