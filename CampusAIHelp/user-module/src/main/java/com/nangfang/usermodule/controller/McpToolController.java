package com.nangfang.usermodule.controller;

import com.nangfang.commonmodule.dto.RagItemDTO;
import com.nangfang.commonmodule.dto.RagRetrieveDTO;
import com.nangfang.commonmodule.entity.UserServiceTicket;
import com.nangfang.commonmodule.exception.BusinessException;
import com.nangfang.commonmodule.exception.ServiceException;
import com.nangfang.commonmodule.result.Result;
import com.nangfang.commonmodule.result.ResultCode;
import com.nangfang.commonmodule.service.RagRetrieveService;
import com.nangfang.commonmodule.service.TicketService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 【新增 2026-11-26】MCP 工具专用接口。
 *
 * 背景：function calling 与 RAG 要迁到 Python 端 FastMCP 服务里做成 MCP 工具，
 * 但查库、写库、向量检索这些动作仍留在 Java 执行（鉴权与数据一致性都由后端把关，
 * 不把数据库直接放给 AI/MCP 进程）。所以这里把两项能力各开一个普通 REST 接口，
 * Python MCP 服务只做协议封装与转发，用户身份通过请求头里的 JWT 自然带入。
 *
 * 为什么新开一个类而不是改现有接口：
 *   1) /api/user/ticket/create 的语义是「用户手写并直接提交」（status=0 进人工队列），
 *      而 AI 工具需要的是「草稿态」（status=-1，等用户确认后再提交），两者不能混用；
 *   2) RagRetrieveService 目前只被聊天链路内部调用，没有对外暴露过 HTTP 接口。
 * 现有代码一行未改；Java 侧聊天链路（AiChatService 的本地工具注册 / RAG 调用）
 * 等后续接入 MCP 客户端时再按要求注释停用。
 *
 * 鉴权：本路径不在 CommonSecurityConfig 的 permitAll 列表里，
 * 走 anyRequest().authenticated()，未携带有效 JWT 的请求会在过滤器层被拒绝。
 */
@RestController
@RequestMapping("/api/user/ai-tools")
public class McpToolController {

    @Autowired
    private RagRetrieveService ragRetrieveService;

    @Autowired
    private TicketService ticketService;

    /** 知识库检索入参：query 必填，topN 可空（默认 5） */
    public record RagSearchRequest(String query, Integer topN) {
    }

    /** 工单草稿入参：title/content 均必填 */
    public record TicketDraftRequest(String title, String content) {
    }

    /**
     * 【新增】MCP 工具 rag_search：走线上同一套 RagRetrieveService，
     * 返回得分降序的召回条目 + 拼好的上下文文本，与 Java 聊天链路口径完全一致。
     */
    @PostMapping("/rag-search")
    public Result<Map<String, Object>> ragSearch(@RequestBody RagSearchRequest request) {
        String query = request.query() == null ? "" : request.query().trim();
        if (query.isEmpty()) {
            throw new ServiceException(ResultCode.PARAM_ERROR.getCode(), "检索问题不能为空");
        }

        RagRetrieveDTO dto = new RagRetrieveDTO();
        dto.setQueryText(query);
        // topN 限制在 1~20，避免 MCP 客户端传超大值把检索拖慢
        int topN = request.topN() == null ? 5 : Math.max(1, Math.min(request.topN(), 20));
        dto.setTopN(topN);

        List<RagItemDTO> items = ragRetrieveService.retrieve(dto);
        String context = ragRetrieveService.buildContext(items);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("count", items.size());
        data.put("items", items);
        data.put("context", context);
        return Result.success(data);
    }

    /**
     * 【新增】MCP 工具 create_ticket_draft：复用 TicketService.createDraft，
     * 草稿挂在当前登录用户名下（userId 由 SecurityContext 提供，不由调用方传）。
     */
    @PostMapping("/ticket-draft")
    public Result<Map<String, Object>> createTicketDraft(@RequestBody TicketDraftRequest request) {
        String title = request.title() == null ? "" : request.title().trim();
        String content = request.content() == null ? "" : request.content().trim();
        if (title.isEmpty()) {
            throw new ServiceException(ResultCode.PARAM_ERROR.getCode(), "工单标题不能为空");
        }
        if (content.isEmpty()) {
            throw new ServiceException(ResultCode.PARAM_ERROR.getCode(), "工单内容不能为空");
        }

        try {
            UserServiceTicket ticket = ticketService.createDraft(title, content);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("ticketId", ticket.getId());
            return Result.success(data);
        } catch (BusinessException e) {
            // BusinessException 的文案会被 GlobalExceptionHandler 吞成 500（见 TicketService 注释），
            // 这里转成 ServiceException 把真实原因透传给 MCP 客户端
            throw new ServiceException(e.getCode(), e.getMessage());
        }
    }
}
