package com.nangfang.service;

import com.nangfang.adminmodule.controller.ServiceTicketController;
import com.nangfang.adminmodule.service.ServiceTicketService;
import com.nangfang.adminmodule.vo.ServiceTicketVO;
import com.nangfang.commonmodule.dto.TicketFormDTO;
import com.nangfang.commonmodule.entity.UserServiceTicket;
import com.nangfang.commonmodule.exception.ServiceException;
import com.nangfang.commonmodule.mapper.UserServiceTicketMapper;
import com.nangfang.commonmodule.result.Result;
import com.nangfang.commonmodule.security.LoginUser;
import com.nangfang.commonmodule.service.TicketService;
import com.nangfang.startmodule.StartModuleApplication;
import com.baomidou.mybatisplus.core.metadata.IPage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 客服端工单接口验证（Service 层直调，理由同 TicketUserEditTest：JWT 过滤器要 Redis，本机没有）。
 *
 * 数据卫生：本测试自建的工单（草稿/待处理）全部在 tearDown 里删除；
 * 对库里原有数据只做只读断言（统计总量时用相对比较，不写死绝对数）。
 */
@SpringBootTest(classes = StartModuleApplication.class)
public class ServiceTicketApiTest {

    private static final long TEST_USER = 990101L;
    private static final long STAFF_ID = 990201L;

    @Autowired
    private ServiceTicketService serviceTicketService;
    @Autowired
    private ServiceTicketController serviceTicketController;
    @Autowired
    private TicketService ticketService;
    @Autowired
    private UserServiceTicketMapper ticketMapper;
    @Autowired
    private RequestMappingInfoHandlerMapping requestMappingHandlerMapping;

    private final List<Long> createdIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long id : createdIds) {
            ticketMapper.deleteById(id);
        }
        createdIds.clear();
        SecurityContextHolder.clearContext();
    }

    private void loginAs(long userId, String roleCode) {
        LoginUser loginUser = new LoginUser(userId, "t-" + userId, null, roleCode);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(loginUser, null, loginUser.getAuthorities()));
    }

    private void logout() {
        SecurityContextHolder.clearContext();
    }

    private TicketFormDTO form(String title, String content) {
        TicketFormDTO dto = new TicketFormDTO();
        dto.setTitle(title);
        dto.setQuestionContent(content);
        return dto;
    }

    /** 用学生身份建一张草稿并登记清理 */
    private UserServiceTicket newDraft() {
        loginAs(TEST_USER, "USER");
        UserServiceTicket draft = ticketService.createDraft("测试草稿", "这是测试草稿内容");
        createdIds.add(draft.getId());
        return draft;
    }

    /** 用学生身份直接建一张「待处理」工单并登记清理 */
    private UserServiceTicket newPending(String title) {
        loginAs(TEST_USER, "USER");
        Long id = ticketService.createTicketByUser(form(title, "这是测试工单内容"));
        createdIds.add(id);
        return ticketMapper.selectById(id);
    }

    // ============ 1. 角色门禁（经 Controller 代理触发 @PreAuthorize，不经过 HTTP） ============
    @Test
    void guestIsRejectedByMethodSecurity() {
        logout();
        // 未登录：不同 Spring Security 版本抛的异常类型略有差别（AuthenticationCredentialsNotFoundException
        // 或 AccessDeniedException），统一断言"被方法级安全拦下"
        RuntimeException ex = assertThrows(RuntimeException.class, () -> serviceTicketController.list(1, 10, null));
        String msg = String.valueOf(ex.getMessage());
        assertTrue(msg.toLowerCase().contains("denied") || msg.contains("Authentication"),
                "游客应被方法级安全拦截，实际异常：" + ex.getClass().getName() + ": " + msg);
    }

    @Test
    void studentIsRejectedByMethodSecurity() {
        loginAs(TEST_USER, "USER");
        org.springframework.security.access.AccessDeniedException ex = assertThrows(
                org.springframework.security.access.AccessDeniedException.class,
                () -> serviceTicketController.list(1, 10, null));
        assertTrue(String.valueOf(ex.getMessage()).toLowerCase().contains("denied"));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> serviceTicketController.reply(1L, new com.nangfang.adminmodule.dto.TicketReplyDTO()));
        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> serviceTicketController.close(1L));
    }

    @Test
    void staffPassesMethodSecurity() {
        // Controller 方法返回 Result<IPage<...>>，这里只验证门禁放行、结果非空
        loginAs(STAFF_ID, "CUSTOMER");
        Result<IPage<ServiceTicketVO>> customerResult = serviceTicketController.list(1, 10, null);
        assertNotNull(customerResult);
        assertNotNull(customerResult.getData());
        loginAs(STAFF_ID, "ADMIN");
        Result<IPage<ServiceTicketVO>> adminResult = serviceTicketController.list(1, 10, null);
        assertNotNull(adminResult);
        assertNotNull(adminResult.getData());
    }

    // ============ 2. 列表：排除草稿 + 状态过滤 + 真实分页 ============
    @Test
    void listExcludesDraftsAndSupportsStatusFilter() {
        UserServiceTicket draft = newDraft();
        UserServiceTicket pending = newPending("客服列表测试-待处理");

        loginAs(STAFF_ID, "CUSTOMER");

        // 全量（不含草稿）
        IPage<ServiceTicketVO> all = serviceTicketService.listTickets(1, 50, null);
        assertNotNull(all.getRecords());
        assertTrue(all.getTotal() >= 1, "total 必须真实（手写 count），不能恒为 0");
        List<Long> ids = new ArrayList<>();
        for (ServiceTicketVO v : all.getRecords()) {
            ids.add(v.getId());
            assertFalse(v.getStatus() == null || v.getStatus() == -1, "客服列表绝不能出现草稿");
        }
        assertFalse(ids.contains(draft.getId()), "草稿不出现在客服列表");
        assertTrue(ids.contains(pending.getId()), "刚提交的待处理工单必须出现");

        // 只看待处理
        IPage<ServiceTicketVO> pendingPage = serviceTicketService.listTickets(1, 50, ServiceTicketService.STATUS_PENDING);
        assertTrue(pendingPage.getTotal() >= 1);
        for (ServiceTicketVO v : pendingPage.getRecords()) {
            assertEquals(ServiceTicketService.STATUS_PENDING, v.getStatus().intValue());
        }

        // 分页边界：每页 1 条，第一页应该只有 1 条
        IPage<ServiceTicketVO> first = serviceTicketService.listTickets(1, 1, null);
        assertEquals(1, first.getRecords().size(), "LIMIT 1 只返回 1 条");
        assertEquals(all.getTotal(), first.getTotal(), "翻页时 total 保持一致");
    }

    // ============ 3. 回复：推进到已完结并落库 ============
    @Test
    void replyResolvesTicketAndWritesReply() {
        UserServiceTicket pending = newPending("回复测试单");
        loginAs(STAFF_ID, "CUSTOMER");

        serviceTicketService.reply(pending.getId(), " 同学你好，已联系后勤处理，预计今天下午上门。 ");

        UserServiceTicket after = ticketMapper.selectById(pending.getId());
        assertEquals(ServiceTicketService.STATUS_RESOLVED, after.getStatus().intValue());
        assertEquals("同学你好，已联系后勤处理，预计今天下午上门。", after.getAdminReply(), "回复内容应 trim 后存库");
        assertEquals(STAFF_ID, after.getHandleAdminId().longValue(), "记录是谁回复的");
        assertNotNull(after.getReplyTime(), "回复时间必须落库");
    }

    @Test
    void replyIsRejectedOnDraft() {
        UserServiceTicket draft = newDraft();
        loginAs(STAFF_ID, "CUSTOMER");
        ServiceException ex = assertThrows(ServiceException.class, () -> serviceTicketService.reply(draft.getId(), "回复"));
        assertEquals(3002, ex.getCode().intValue());
        assertTrue(ex.getMessage().contains("草稿"));
    }

    @Test
    void replyIsRejectedOnClosedTicket() {
        UserServiceTicket pending = newPending("先关再回测试");
        loginAs(STAFF_ID, "CUSTOMER");
        serviceTicketService.close(pending.getId());
        ServiceException ex = assertThrows(ServiceException.class, () -> serviceTicketService.reply(pending.getId(), "回复"));
        assertEquals(3002, ex.getCode().intValue());
        assertTrue(ex.getMessage().contains("已关闭"));
    }

    // ============ 4. 关闭：待处理可关，已完结不可关 ============
    @Test
    void closeTransitionsAndRejectsResolved() {
        UserServiceTicket a = newPending("关闭测试A");
        UserServiceTicket b = newPending("关闭测试B");
        loginAs(STAFF_ID, "CUSTOMER");

        serviceTicketService.close(a.getId());
        assertEquals(ServiceTicketService.STATUS_CLOSED, ticketMapper.selectById(a.getId()).getStatus().intValue());

        serviceTicketService.reply(b.getId(), "已处理");
        ServiceException ex = assertThrows(ServiceException.class, () -> serviceTicketService.close(b.getId()));
        assertEquals(3002, ex.getCode().intValue());
        assertTrue(ex.getMessage().contains("已完结"));
    }

    @Test
    void replyOnMissingTicketIsNotFound() {
        loginAs(STAFF_ID, "ADMIN");
        ServiceException ex = assertThrows(ServiceException.class, () -> serviceTicketService.reply(999_999_999L, "回复"));
        assertEquals(3001, ex.getCode().intValue());
        assertEquals("工单不存在", ex.getMessage());
    }

    // ============ 5. 路由注册 ============
    @Test
    void checkMappingsRegistered() {
        Set<String> all = new HashSet<>();
        requestMappingHandlerMapping.getHandlerMethods().forEach((info, method) ->
                all.add(method.getBeanType().getSimpleName() + "#" + method.getMethod().getName() + " " + info));
        List<String> service = new ArrayList<>();
        for (String m : all) {
            if (m.contains("/api/service/ticket")) service.add(m);
        }
        System.out.println("=== /api/service/ticket 已注册路由 ===");
        service.forEach(System.out::println);

        assertTrue(service.stream().anyMatch(m -> m.contains("/api/service/ticket/list") && m.contains("GET")), "缺少 GET /list");
        assertTrue(service.stream().anyMatch(m -> m.contains("/api/service/ticket/{ticketId}/reply") && m.contains("POST")), "缺少 POST /reply");
        assertTrue(service.stream().anyMatch(m -> m.contains("/api/service/ticket/{ticketId}/close") && m.contains("POST")), "缺少 POST /close");
    }
}
