package com.nangfang.ticket;

import com.nangfang.commonmodule.dto.TicketFormDTO;
import com.nangfang.commonmodule.entity.UserServiceTicket;
import com.nangfang.commonmodule.exception.ServiceException;
import com.nangfang.commonmodule.mapper.UserServiceTicketMapper;
import com.nangfang.commonmodule.security.LoginUser;
import com.nangfang.commonmodule.service.TicketService;
import com.nangfang.startmodule.StartModuleApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用户「手写工单 + 修改 AI 工单草稿」两个新接口的验证（走 Service 层，不发 HTTP）。
 *
 * 为什么不发 HTTP：JwtAuthenticationFilter 对 /api/user/ticket/** 强制校验 token，
 * 且要拿 Redis 里的 campus:user:token:{id} 做二次比对；本机没起 Redis，
 * MockMvc 请求会停在过滤器里返回 401，测不到业务分支。
 * 所以这里手动往 SecurityContextHolder 塞 LoginUser 来模拟登录态，
 * 路由是否注册成功交给 checkMappingsRegistered() 单独验证（它只读 Spring 的映射表，不碰 Redis）。
 *
 * 数据卫生：所有用例建的单都在 tearDown 里按 id 删掉，不给毕设库留脏数据。
 */
@SpringBootTest(classes = StartModuleApplication.class)
public class TicketUserEditTest {

    /** 只用于测试的假用户 id，跑完即删 */
    private static final long USER_A = 990001L;
    private static final long USER_B = 990002L;

    @Autowired
    private TicketService ticketService;
    @Autowired
    private UserServiceTicketMapper ticketMapper;
    @Autowired
    private RequestMappingInfoHandlerMapping requestMappingHandlerMapping;
    @Autowired
    private com.nangfang.usermodule.service.UserService userService;

    private final List<Long> createdTicketIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long id : createdTicketIds) {
            ticketMapper.deleteById(id);
        }
        createdTicketIds.clear();
        SecurityContextHolder.clearContext();
    }

    private void loginAs(long userId) {
        LoginUser loginUser = new LoginUser(userId, "test-user-" + userId, null, "USER");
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

    /** AI 建一张草稿，并登记待清理 */
    private UserServiceTicket newDraft(long userId) {
        loginAs(userId);
        UserServiceTicket draft = ticketService.createDraft("热水器坏了", "3 号楼 502 的热水器不出热水");
        createdTicketIds.add(draft.getId());
        return draft;
    }

    // ============ 1. 手动建单：落库即为「待处理」，且不需要用户传 userId ============
    @Test
    void createTicketByUser_insertsPendingTicket() {
        loginAs(USER_A);
        Long ticketId = ticketService.createTicketByUser(form(" 校园网认证总是掉线 ", " 每天下午都断，重启路由器也没用 "));
        createdTicketIds.add(ticketId);

        UserServiceTicket saved = ticketMapper.selectById(ticketId);
        assertNotNull(saved, "手动建的单必须能查回来");
        assertEquals(USER_A, saved.getUserId(), "userId 只能取自登录态，不是前端传的");
        assertEquals("校园网认证总是掉线", saved.getTitle(), "首尾空格应被 trim 掉");
        assertEquals("每天下午都断，重启路由器也没用", saved.getQuestionContent());
        assertEquals(TicketService.STATUS_PENDING, saved.getStatus(), "手写工单直接进人工队列");
    }

    // ============ 2. 游客禁止建单/改单 ============
    @Test
    void guestIsRejected() {
        logout();
        ServiceException createEx = assertThrows(ServiceException.class,
                () -> ticketService.createTicketByUser(form("标题", "内容")));
        assertEquals(401, createEx.getCode().intValue());
        assertEquals("游客暂不支持提交人工工单，请登录后重试", createEx.getMessage());

        ServiceException updateEx = assertThrows(ServiceException.class,
                () -> ticketService.updateDraft(1L, form("标题", "内容")));
        assertEquals(401, updateEx.getCode().intValue());
    }

    // ============ 3. 核心功能：改 AI 草稿的标题和描述，状态仍留在草稿 ============
    @Test
    void updateDraft_rewritesAiDraftAndStaysDraft() {
        UserServiceTicket draft = newDraft(USER_A);
        assertEquals(TicketService.STATUS_DRAFT, draft.getStatus());

        loginAs(USER_A);
        ticketService.updateDraft(draft.getId(), form("3 号楼热水器彻底没热水", "补充：冷水也不出，宿管说要报修平台，麻烦帮我走人工"));

        UserServiceTicket after = ticketMapper.selectById(draft.getId());
        assertEquals("3 号楼热水器彻底没热水", after.getTitle());
        assertEquals("补充：冷水也不出，宿管说要报修平台，麻烦帮我走人工", after.getQuestionContent());
        assertEquals(TicketService.STATUS_DRAFT, after.getStatus(), "改完必须还是草稿，不能悄悄提交");
        assertEquals(USER_A, after.getUserId(), "改内容不能把归属人改掉");
        assertNull(after.getAdminReply(), "草稿不该有客服回复");
    }

    // ============ 4. IDOR：换个人拿同一个 ticketId 改不动 ============
    @Test
    void updateDraft_rejectsOtherUsersTicket() {
        UserServiceTicket draft = newDraft(USER_A);

        loginAs(USER_B);
        ServiceException ex = assertThrows(ServiceException.class,
                () -> ticketService.updateDraft(draft.getId(), form("我想篡改别人的工单", "越权内容")));
        assertEquals(3003, ex.getCode().intValue(), "工单模块用 3003 无权限码");
        assertEquals("无权修改该工单", ex.getMessage(), "文案要能直接弹给用户");

        UserServiceTicket untouched = ticketMapper.selectById(draft.getId());
        assertEquals("热水器坏了", untouched.getTitle(), "越权请求不能让原单有任何变化");
    }

    // ============ 5. 已确认提交的单不再允许修改 ============
    @Test
    void updateDraft_rejectsConfirmedTicket() {
        UserServiceTicket draft = newDraft(USER_A);
        loginAs(USER_A);
        ticketService.confirmDraft(draft.getId());

        ServiceException ex = assertThrows(ServiceException.class,
                () -> ticketService.updateDraft(draft.getId(), form("提交之后又想改", "客服可能已经在处理了")));
        assertEquals(3002, ex.getCode().intValue());

        UserServiceTicket after = ticketMapper.selectById(draft.getId());
        assertEquals(TicketService.STATUS_PENDING, after.getStatus());
        assertEquals("热水器坏了", after.getTitle(), "已提交的单内容保持原样");
    }

    // ============ 6. 工单不存在 ============
    @Test
    void updateDraft_rejectsMissingTicket() {
        loginAs(USER_A);
        ServiceException ex = assertThrows(ServiceException.class,
                () -> ticketService.updateDraft(999_999_999L, form("标题", "内容")));
        assertEquals(3001, ex.getCode().intValue(), "工单模块用 3001 不存在码");
        assertEquals("工单不存在", ex.getMessage());
    }

    // ============ 7. 列表接口能否返回记录：前端「编辑」按钮挂在列表行上，列表空转等于功能不可见 ============
    @Test
    void listReturnsRowsForLoggedInUser() {
        UserServiceTicket draft = newDraft(USER_A);
        loginAs(USER_A);
        com.nangfang.usermodule.dto.TicketDTO query = new com.nangfang.usermodule.dto.TicketDTO();
        query.setPageNum(1);
        query.setPageSize(10);
        com.baomidou.mybatisplus.core.metadata.IPage<com.nangfang.commonmodule.vo.TicketVO> page =
                userService.TicketList(query);
        assertNotNull(page, "list 接口不能返回 null，前端会当成空数据");
        assertNotNull(page.getRecords(), "records 不能为 null");
        assertTrue(page.getRecords().stream().anyMatch(t -> draft.getId().equals(t.getId())),
                "刚建的草稿必须出现在自己的列表里");
        System.out.println("=== 列表返回 " + page.getRecords().size() + " 条，total=" + page.getTotal() + " ===");
    }

    // ============ 8. 路由注册：新接口的 method + path 必须真的挂上了 ============
    @Test
    void checkMappingsRegistered() {
        Set<String> all = new java.util.HashSet<>();
        requestMappingHandlerMapping.getHandlerMethods().forEach((info, method) -> {
            // RequestMappingInfo 直接拼进字符串会带上路径和 method，比调 API 更稳（不同 Spring 版本条件取法不一样）
            String key = method.getBeanType().getSimpleName() + "#" + method.getMethod().getName() + " " + info;
            all.add(key);
        });
        List<String> ticketMappings = new ArrayList<>();
        for (String m : all) {
            if (m.contains("/api/user/ticket")) {
                ticketMappings.add(m);
            }
        }
        System.out.println("=== /api/user/ticket 已注册路由 ===");
        ticketMappings.forEach(System.out::println);

        assertTrue(ticketMappings.stream().anyMatch(m -> m.contains("/api/user/ticket/create") && m.contains("POST")),
                "缺少 POST /api/user/ticket/create");
        assertTrue(ticketMappings.stream().anyMatch(m -> m.contains("/api/user/ticket/{ticketId}/update") && m.contains("POST")),
                "缺少 POST /api/user/ticket/{ticketId}/update");
        // 原有接口不能被顶掉
        assertTrue(ticketMappings.stream().anyMatch(m -> m.contains("/confirm")), "原有 confirm 接口丢失");
        assertTrue(ticketMappings.stream().anyMatch(m -> m.contains("/cancel")), "原有 cancel 接口丢失");
        assertTrue(ticketMappings.stream().anyMatch(m -> m.contains("/list")), "原有 list 接口丢失");
    }
}
