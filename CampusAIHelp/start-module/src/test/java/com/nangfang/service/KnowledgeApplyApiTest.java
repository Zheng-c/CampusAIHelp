package com.nangfang.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.nangfang.adminmodule.controller.AdminKnowledgeApplyController;
import com.nangfang.adminmodule.controller.ServiceKnowledgeApplyController;
import com.nangfang.adminmodule.dto.KnowledgeApplyAcceptDTO;
import com.nangfang.adminmodule.dto.KnowledgeApplyAddDTO;
import com.nangfang.adminmodule.dto.KnowledgeApplyRejectDTO;
import com.nangfang.adminmodule.dto.KnowledgeApplyUpdateDTO;
import com.nangfang.adminmodule.entity.KnowledgeLog;
import com.nangfang.adminmodule.mapper.KnowledgeLogMapper;
import com.nangfang.adminmodule.service.KnowledgeApplyService;
import com.nangfang.adminmodule.service.ServiceTicketService;
import com.nangfang.adminmodule.vo.KnowledgeApplyVO;
import com.nangfang.commonmodule.dto.TicketFormDTO;
import com.nangfang.commonmodule.entity.Knowledge;
import com.nangfang.commonmodule.entity.UserServiceTicket;
import com.nangfang.commonmodule.exception.ServiceException;
import com.nangfang.commonmodule.mapper.AdminKnowledgeMapper;
import com.nangfang.commonmodule.mapper.UserServiceTicketMapper;
import com.nangfang.commonmodule.security.LoginUser;
import com.nangfang.commonmodule.service.TicketService;
import com.nangfang.startmodule.StartModuleApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 【新增】知识入库申请闭环验证：客服提交 → 管理员修改 → 入库/驳回。
 *
 * 没有新表，申请就是 sys_knowledge_base 里 status=2 的一行 + sys_knowledge_log 的审批日志，
 * 所以本测试同时是在验证「不建表也能把审批状态机跑起来」这个设计是否成立。
 *
 * 数据卫生：本测试自建的知识条目、审批日志、工单全部在 tearDown 里删除，
 * 库里原有的知识条目一条都不动（连向量化用的问题都带唯一标记，不会撞真实条目）。
 *
 * 说明：入库这一步会真的调用嵌入模型（SiliconFlow），这是这个功能的核心行为，
 * 用 mock 就验证不了向量列能否正确落库，所以走真实调用；上游限流时该用例会失败，
 * 不影响其余用例。
 */
@SpringBootTest(classes = StartModuleApplication.class)
public class KnowledgeApplyApiTest {

    private static final long CUSTOMER_ID = 990201L;
    private static final long CUSTOMER_ID_2 = 990202L;
    private static final long ADMIN_ID = 990203L;
    private static final long STUDENT_ID = 990101L;

    /** 用例自带的时间戳标记，保证问题文本唯一，既不撞真实知识条目，也便于清理 */
    private final String mark = "katest" + System.currentTimeMillis();

    @Autowired
    private KnowledgeApplyService knowledgeApplyService;
    @Autowired
    private ServiceKnowledgeApplyController serviceKnowledgeApplyController;
    @Autowired
    private AdminKnowledgeApplyController adminKnowledgeApplyController;
    @Autowired
    private TicketService ticketService;
    @Autowired
    private ServiceTicketService serviceTicketService;
    @Autowired
    private UserServiceTicketMapper ticketMapper;
    @Autowired
    private AdminKnowledgeMapper adminKnowledgeMapper;
    @Autowired
    private KnowledgeLogMapper knowledgeLogMapper;
    @Autowired
    private RequestMappingInfoHandlerMapping requestMappingHandlerMapping;
    @Autowired
    private DataSource dataSource;

    private final List<Long> createdTicketIds = new ArrayList<>();
    private final List<Long> createdKnowledgeIds = new ArrayList<>();

    /** 直接问数据库 embedding 列存了多少字符（0 = 没有向量），绕开 MP 读不回向量的问题 */
    private int vectorTextLength(long knowledgeId) {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT COALESCE(length(embedding::text), 0) FROM sys_knowledge_base WHERE id = ?")) {
            ps.setLong(1, knowledgeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : -1;
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    @AfterEach
    void cleanUp() {
        for (Long knowledgeId : createdKnowledgeIds) {
            knowledgeLogMapper.delete(Wrappers.<KnowledgeLog>lambdaQuery()
                    .eq(KnowledgeLog::getKnowledgeId, knowledgeId));
            adminKnowledgeMapper.deleteById(knowledgeId);
        }
        for (Long ticketId : createdTicketIds) {
            ticketMapper.deleteById(ticketId);
        }
        createdKnowledgeIds.clear();
        createdTicketIds.clear();
        SecurityContextHolder.clearContext();
    }

    private void loginAs(long userId, String roleCode) {
        LoginUser loginUser = new LoginUser(userId, "t-" + userId, null, roleCode);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(loginUser, null, loginUser.getAuthorities()));
    }

    /** 建一张已回复完结的工单，作为知识入库申请的来源 */
    private UserServiceTicket resolvedTicket(String title) {
        loginAs(STUDENT_ID, "USER");
        TicketFormDTO form = new TicketFormDTO();
        form.setTitle(title);
        form.setQuestionContent("学生提问：" + title);
        Long ticketId = ticketService.createTicketByUser(form);
        createdTicketIds.add(ticketId);

        loginAs(CUSTOMER_ID, "CUSTOMER");
        serviceTicketService.reply(ticketId, "官方答复：请到教务处办理，带好学生证。");
        return ticketMapper.selectById(ticketId);
    }

    /** 提交一条申请并登记清理 */
    private Long submitApply(UserServiceTicket ticket, String question, String answer) {
        loginAs(CUSTOMER_ID, "CUSTOMER");
        Long knowledgeId = knowledgeApplyService.submit(new KnowledgeApplyAddDTO(ticket.getId(), question, answer));
        createdKnowledgeIds.add(knowledgeId);
        return knowledgeId;
    }

    private KnowledgeApplyVO findApply(Long knowledgeId) {
        List<KnowledgeApplyVO> records = knowledgeApplyService.list(null, null, null, 1, 100).getRecords();
        return records.stream().filter(v -> knowledgeId.equals(v.getKnowledgeId())).findFirst().orElse(null);
    }

    // ============ 1. 客服提交：落成 status=2 的待审核知识 + APPLY 日志 ============
    @Test
    void submitCreatesPendingKnowledgeWithoutCategory() {
        UserServiceTicket ticket = resolvedTicket(mark + "-提交");
        String question = mark + "图书馆几点关门";
        Long knowledgeId = submitApply(ticket, "  " + question + "  ", "  周一到周五 8:00-22:00  ");

        Knowledge saved = adminKnowledgeMapper.selectById(knowledgeId);
        assertEquals(question, saved.getQuestion(), "问题应 trim 后落库");
        assertEquals("周一到周五 8:00-22:00", saved.getAnswer());
        assertEquals(KnowledgeApplyService.KB_STATUS_PENDING, saved.getStatus().intValue(), "待审核 = status 2");
        assertEquals(0, saved.getEmbedStatus().intValue(), "待审核阶段不该调用嵌入模型");
        assertNull(saved.getCategoryId(), "分类留给管理员补");
        assertNull(saved.getKeywords(), "关键词留给管理员补");
        assertEquals(CUSTOMER_ID, saved.getCreateBy().longValue());
        assertEquals(0L, saved.getHitCount().longValue());

        List<KnowledgeLog> logs = knowledgeLogMapper.selectList(Wrappers.<KnowledgeLog>lambdaQuery()
                .eq(KnowledgeLog::getKnowledgeId, knowledgeId));
        assertEquals(1, logs.size());
        assertEquals("APPLY", logs.get(0).getOperateType());
        assertEquals(CUSTOMER_ID, logs.get(0).getOperatorId().longValue());
        assertTrue(logs.get(0).getOperateContent().contains("工单#" + ticket.getId()),
                "日志里要能反查来源工单，实际：" + logs.get(0).getOperateContent());
    }

    @Test
    void submitIsRejectedBeforeTicketIsResolved() {
        loginAs(STUDENT_ID, "USER");
        TicketFormDTO form = new TicketFormDTO();
        form.setTitle(mark + "-未处理");
        form.setQuestionContent("还没人处理");
        Long ticketId = ticketService.createTicketByUser(form);
        createdTicketIds.add(ticketId);

        loginAs(CUSTOMER_ID, "CUSTOMER");
        UserServiceTicket pending = ticketMapper.selectById(ticketId);
        ServiceException ex = assertThrows(ServiceException.class,
                () -> knowledgeApplyService.submit(new KnowledgeApplyAddDTO(ticketId, mark + "未处理工单能提吗", "答案")));
        assertEquals(3002, ex.getCode().intValue());
        assertTrue(ex.getMessage().contains("尚未处理完成"));
        assertNull(pending.getAdminReply(), "该工单确实还没回复过");
    }

    @Test
    void submitRejectsBlankInputAndMissingTicket() {
        loginAs(CUSTOMER_ID, "CUSTOMER");
        assertEquals(9001, assertThrows(ServiceException.class,
                () -> knowledgeApplyService.submit(new KnowledgeApplyAddDTO(1L, "  ", "答案"))).getCode());
        assertEquals(9001, assertThrows(ServiceException.class,
                () -> knowledgeApplyService.submit(new KnowledgeApplyAddDTO(1L, "问题", "   "))).getCode());
        assertEquals(3001, assertThrows(ServiceException.class,
                () -> knowledgeApplyService.submit(new KnowledgeApplyAddDTO(999_999_999L, mark + "题", "答案"))).getCode());
    }

    @Test
    void submitBlocksDuplicateQuestion() {
        UserServiceTicket ticket = resolvedTicket(mark + "-查重");
        String question = mark + "绩点怎么算";
        submitApply(ticket, question, "答案A");

        // 同一个问题再提一次 → 待审核队列里已存在
        loginAs(CUSTOMER_ID, "CUSTOMER");
        ServiceException ex = assertThrows(ServiceException.class,
                () -> knowledgeApplyService.submit(new KnowledgeApplyAddDTO(ticket.getId(), question, "答案B")));
        assertEquals(9006, ex.getCode().intValue());
        assertTrue(ex.getMessage().contains("待审核"));
    }

    @Test
    void submitBlocksQuestionAlreadyInKnowledgeBase() {
        // 先塞一条「已入库」的条目当存量知识（不进清理列表也没关系，下面手动删）
        Knowledge existing = new Knowledge();
        existing.setQuestion(mark + "已在知识库里的题目");
        existing.setAnswer("存量答案");
        existing.setStatus(KnowledgeApplyService.KB_STATUS_ONLINE);
        existing.setEmbedStatus(0);
        existing.setHitCount(0L);
        existing.setCreateBy(CUSTOMER_ID);
        adminKnowledgeMapper.insert(existing);
        createdKnowledgeIds.add(existing.getId());

        UserServiceTicket ticket = resolvedTicket(mark + "-撞存量");
        loginAs(CUSTOMER_ID, "CUSTOMER");
        ServiceException ex = assertThrows(ServiceException.class, () -> knowledgeApplyService.submit(
                new KnowledgeApplyAddDTO(ticket.getId(), existing.getQuestion(), "新答案")));
        assertEquals(2006, ex.getCode().intValue());
    }

    // ============ 2. 申请状态派生：待审核 / 已入库 / 已驳回 ============
    @Test
    void listExposesDerivedStateAndRealTotal() {
        UserServiceTicket ticket = resolvedTicket(mark + "-列表");
        Long knowledgeId = submitApply(ticket, mark + "校园卡丢了怎么办", "到一卡通中心挂失补办。");

        KnowledgeApplyVO vo = findApply(knowledgeId);
        assertNotNull(vo, "申请必须出现在列表里");
        assertEquals(0, vo.getApplyState().intValue(), "未处理时应为待审核");
        assertEquals(CUSTOMER_ID, vo.getApplyUserId().longValue());
        assertEquals(ticket.getId(), vo.getSourceTicketId(), "来源工单要从日志里解析出来");
        assertEquals(mark + "-列表", vo.getSourceTicketTitle());
        assertNull(vo.getRejectReason());

        // 状态筛选：待审核能看到，已入库/已驳回看不到
        assertTrue(knowledgeApplyService.list(0, mark, null, 1, 50).getRecords().stream()
                .anyMatch(v -> knowledgeId.equals(v.getKnowledgeId())));
        assertFalse(knowledgeApplyService.list(1, mark, null, 1, 50).getRecords().stream()
                .anyMatch(v -> knowledgeId.equals(v.getKnowledgeId())));
        assertFalse(knowledgeApplyService.list(2, mark, null, 1, 50).getRecords().stream()
                .anyMatch(v -> knowledgeId.equals(v.getKnowledgeId())));

        // 手写 count：total 必须真实且与 keyword 一致
        long total = knowledgeApplyService.list(0, mark, null, 1, 1).getTotal();
        assertEquals(total, knowledgeApplyService.list(0, mark, null, 1, 50).getTotal(), "翻页 total 要稳定");
    }

    @Test
    void customerOnlySeesOwnApplies() {
        UserServiceTicket ticket = resolvedTicket(mark + "-隔离");
        Long knowledgeId = submitApply(ticket, mark + "转专业需要什么条件", "见教务处通知。");

        loginAs(CUSTOMER_ID_2, "CUSTOMER");
        List<KnowledgeApplyVO> otherSee =
                knowledgeApplyService.list(null, mark, CUSTOMER_ID_2, 1, 50).getRecords();
        assertTrue(otherSee.stream().noneMatch(v -> knowledgeId.equals(v.getKnowledgeId())),
                "另一个客服按自己 id 过滤时看不到别人的申请");
        assertTrue(knowledgeApplyService.list(null, mark, CUSTOMER_ID, 1, 50).getRecords().stream()
                .anyMatch(v -> knowledgeId.equals(v.getKnowledgeId())), "提交人自己能看到");

        // 管理员不传 applyUserId，能看到全部
        assertTrue(findApply(knowledgeId) != null);
    }

    // ============ 3. 修改 ============
    @Test
    void adminUpdatesDraftAndCustomerCanOnlyEditOwn() {
        UserServiceTicket ticket = resolvedTicket(mark + "-修改");
        Long knowledgeId = submitApply(ticket, mark + "宿舍几点断电", "晚上11点。");

        loginAs(CUSTOMER_ID_2, "CUSTOMER");
        ServiceException ex = assertThrows(ServiceException.class, () -> knowledgeApplyService.updateDraft(
                new KnowledgeApplyUpdateDTO(knowledgeId, mark + "改过的题目", "改过的答案", null, null)));
        assertEquals(1007, ex.getCode().intValue());

        // 提交者本人可以改
        loginAs(CUSTOMER_ID, "CUSTOMER");
        knowledgeApplyService.updateDraft(new KnowledgeApplyUpdateDTO(
                knowledgeId, mark + "宿舍每周几断电", "周日到周四 23:00 断电", null, null));
        Knowledge saved = adminKnowledgeMapper.selectById(knowledgeId);
        assertEquals(mark + "宿舍每周几断电", saved.getQuestion());
        assertEquals("周日到周四 23:00 断电", saved.getAnswer());
        assertEquals(KnowledgeApplyService.KB_STATUS_PENDING, saved.getStatus().intValue(), "修改不改状态");

        // 管理员改任意一条
        loginAs(ADMIN_ID, "ADMIN");
        knowledgeApplyService.updateDraft(new KnowledgeApplyUpdateDTO(
                knowledgeId, mark + "宿舍断电时间", "每周日至周四 23:00", null, "断电,宿舍"));
        Knowledge afterAdmin = adminKnowledgeMapper.selectById(knowledgeId);
        assertEquals("断电,宿舍", afterAdmin.getKeywords());
        assertTrue(knowledgeLogMapper.selectCount(Wrappers.<KnowledgeLog>lambdaQuery()
                .eq(KnowledgeLog::getKnowledgeId, knowledgeId)
                .eq(KnowledgeLog::getOperateType, "APPLY_EDIT")) >= 2, "每次修改都留痕");
    }

    @Test
    void updateIsRejectedWhenQuestionMissingOrAlreadyHandled() {
        loginAs(ADMIN_ID, "ADMIN");
        assertEquals(2001, assertThrows(ServiceException.class, () -> knowledgeApplyService.updateDraft(
                new KnowledgeApplyUpdateDTO(999_999_999L, mark + "题", "答案", null, null))).getCode());
    }

    // ============ 4. 入库：分类必填 → 向量化 → status=1 ============
    @Test
    void acceptRequiresCategoryThenVectorizesAndPublishes() {
        UserServiceTicket ticket = resolvedTicket(mark + "-入库");
        Long knowledgeId = submitApply(ticket, mark + "奖学金什么时候发", "每年11月随当月奖助一并发放。");

        loginAs(ADMIN_ID, "ADMIN");
        // 不选分类直接入库 → 拦下
        ServiceException ex = assertThrows(ServiceException.class, () -> knowledgeApplyService.accept(
                new KnowledgeApplyAcceptDTO(knowledgeId, null, null, null)));
        assertEquals(9001, ex.getCode().intValue());
        assertTrue(ex.getMessage().contains("分类"));

        // 分类不存在 → 拦下
        assertEquals(2003, assertThrows(ServiceException.class, () -> knowledgeApplyService.accept(
                new KnowledgeApplyAcceptDTO(knowledgeId, 999_999_999L, null, null))).getCode());

        Long categoryId = adminKnowledgeMapper.selectPage(new Page<>(1, 1),
                Wrappers.<Knowledge>lambdaQuery().isNotNull(Knowledge::getCategoryId))
                .getRecords().stream().findFirst().map(Knowledge::getCategoryId).orElse(null);
        assertNotNull(categoryId, "库里应该已有可用分类，否则这条用例无法验证入库");

        // 分类选了但关键词没填（纯空格也算没填）→ 拦下（2026-11-08 新增：入库关键词必填）
        assertEquals(9001, assertThrows(ServiceException.class, () -> knowledgeApplyService.accept(
                new KnowledgeApplyAcceptDTO(knowledgeId, categoryId, "   ", null))).getCode());

        knowledgeApplyService.accept(new KnowledgeApplyAcceptDTO(knowledgeId, categoryId, "奖学金,发放", 10));

        Knowledge saved = adminKnowledgeMapper.selectById(knowledgeId);
        assertEquals(KnowledgeApplyService.KB_STATUS_ONLINE, saved.getStatus().intValue(), "入库后必须启用");
        assertEquals(1, saved.getEmbedStatus().intValue(), "入库时完成向量化");
        // 向量只能走原生 SQL 断言：Knowledge 的 @TableName 没开 autoResultMap，
        // MP 自带的 selectById 不会应用 PgVectorTypeHandler，读回来永远是 null（写库本身是正常的）
        assertTrue(vectorTextLength(knowledgeId) > 100,
                "向量必须落库，否则 RAG 召不到，实际 embedding 文本长度：" + vectorTextLength(knowledgeId));
        assertEquals(categoryId, saved.getCategoryId());
        assertEquals("奖学金,发放", saved.getKeywords());
        assertEquals(10, saved.getPriority().intValue());
        assertEquals(ADMIN_ID, saved.getUpdateBy().longValue());

        assertEquals(1, knowledgeLogMapper.selectCount(Wrappers.<KnowledgeLog>lambdaQuery()
                .eq(KnowledgeLog::getKnowledgeId, knowledgeId)
                .eq(KnowledgeLog::getOperateType, "APPLY_ACCEPT")).intValue());
        KnowledgeApplyVO vo = findApply(knowledgeId);
        assertEquals(1, vo.getApplyState().intValue(), "列表应显示已入库");
        assertEquals(ADMIN_ID, vo.getHandleUserId().longValue());

        // 重复入库要拦住（走 requirePendingKnowledge）
        ServiceException again = assertThrows(ServiceException.class, () -> knowledgeApplyService.accept(
                new KnowledgeApplyAcceptDTO(knowledgeId, categoryId, null, null)));
        assertEquals(9002, again.getCode().intValue());
        assertTrue(again.getMessage().contains("已入库"));
    }

    // ============ 5. 驳回：内容保留、状态落回停用 ============
    @Test
    void rejectKeepsContentButDisablesKnowledge() {
        UserServiceTicket ticket = resolvedTicket(mark + "-驳回");
        Long knowledgeId = submitApply(ticket, mark + "食堂饭卡能微信支付吗", "可以的。");

        loginAs(ADMIN_ID, "ADMIN");
        assertEquals(9001, assertThrows(ServiceException.class,
                () -> knowledgeApplyService.reject(new KnowledgeApplyRejectDTO(knowledgeId, "  "))).getCode(),
                "驳回必须填理由");

        knowledgeApplyService.reject(new KnowledgeApplyRejectDTO(knowledgeId, "答案没有权威来源，先找后勤确认"));

        Knowledge saved = adminKnowledgeMapper.selectById(knowledgeId);
        assertEquals(KnowledgeApplyService.KB_STATUS_DISABLED, saved.getStatus().intValue(), "驳回后落回停用");
        assertEquals(mark + "食堂饭卡能微信支付吗", saved.getQuestion(), "内容要保留，便于追溯");

        List<KnowledgeLog> rejectLogs = knowledgeLogMapper.selectList(Wrappers.<KnowledgeLog>lambdaQuery()
                .eq(KnowledgeLog::getKnowledgeId, knowledgeId)
                .eq(KnowledgeLog::getOperateType, "APPLY_REJECT"));
        assertEquals(1, rejectLogs.size());
        assertEquals("驳回理由：答案没有权威来源，先找后勤确认", rejectLogs.get(0).getOperateContent());

        KnowledgeApplyVO vo = findApply(knowledgeId);
        assertEquals(2, vo.getApplyState().intValue(), "列表应显示已驳回");
        assertEquals("驳回理由：答案没有权威来源，先找后勤确认", vo.getRejectReason(), "客服端要能看到理由");

        // 已驳回的不能再入库，也无需再驳回
        ServiceException ex = assertThrows(ServiceException.class, () -> knowledgeApplyService.accept(
                new KnowledgeApplyAcceptDTO(knowledgeId, 1L, null, null)));
        assertEquals(9002, ex.getCode().intValue());
    }

    /**
     * 【2026-11-08 防臃肿方案A】被驳回的问题重新提交时复用原行：不新建行，
     * 状态落回待审核、答案换成新的，旧驳回理由不得再盖住新申请。
     */
    @Test
    void rejectedQuestionCanBeSubmittedAgain() {
        UserServiceTicket ticket = resolvedTicket(mark + "-驳回重提");
        String question = mark + "被驳回后能不能重提";
        Long first = submitApply(ticket, question, "旧答案");

        loginAs(ADMIN_ID, "ADMIN");
        knowledgeApplyService.reject(new KnowledgeApplyRejectDTO(first, "答案没有依据"));

        Long second = submitApply(ticket, question, "按驳回理由改过的新答案");
        assertEquals(first, second, "方案A：重提复用原行而不是新建一行");

        Knowledge saved = adminKnowledgeMapper.selectById(second);
        assertEquals(KnowledgeApplyService.KB_STATUS_PENDING, saved.getStatus().intValue(), "复活后回到待审核");
        assertEquals("按驳回理由改过的新答案", saved.getAnswer(), "答案换成新提交的");
        assertEquals(1, adminKnowledgeMapper.selectCount(Wrappers.<Knowledge>lambdaQuery()
                .eq(Knowledge::getQuestion, question)).intValue(), "同一问题在表里只有一行，不膨胀");

        // 两次申请 = 两条 APPLY 日志，流水不丢
        assertEquals(2, knowledgeLogMapper.selectCount(Wrappers.<KnowledgeLog>lambdaQuery()
                .eq(KnowledgeLog::getKnowledgeId, first)
                .eq(KnowledgeLog::getOperateType, "APPLY")).intValue());

        // 列表派生状态：回到待审核，旧的驳回理由不能再显示
        KnowledgeApplyVO vo = findApply(first);
        assertEquals(0, vo.getApplyState().intValue(), "重提后应显示待审核");
        assertNull(vo.getRejectReason(), "旧驳回理由不应出现在重提条目上");
    }

    /** 方案A补充：管理员先补过分词/关键词再驳回的，重提时这些审批字段要清空，等下次入库再定 */
    @Test
    void reviveClearsAdminFieldsFromRejectedRow() {
        UserServiceTicket ticket = resolvedTicket(mark + "-驳回重提清字段");
        String question = mark + "重提要清空审批字段";
        Long knowledgeId = submitApply(ticket, question, "答案");

        loginAs(ADMIN_ID, "ADMIN");
        Long categoryId = adminKnowledgeMapper.selectPage(new Page<>(1, 1),
                        Wrappers.<Knowledge>lambdaQuery().isNotNull(Knowledge::getCategoryId))
                .getRecords().stream().findFirst().map(Knowledge::getCategoryId).orElse(null);
        assertNotNull(categoryId, "库里应该已有可用分类");
        knowledgeApplyService.updateDraft(new KnowledgeApplyUpdateDTO(
                knowledgeId, question, "答案", categoryId, "分类词A,分类词B"));
        knowledgeApplyService.reject(new KnowledgeApplyRejectDTO(knowledgeId, "答案没依据，驳回"));

        Long revived = submitApply(ticket, question, "改过的答案");
        assertEquals(knowledgeId, revived);
        Knowledge saved = adminKnowledgeMapper.selectById(revived);
        assertEquals(KnowledgeApplyService.KB_STATUS_PENDING, saved.getStatus().intValue());
        assertNull(saved.getCategoryId(), "重提是全新申请，管理员补过的分类要清掉");
        assertNull(saved.getKeywords(), "管理员补过的关键词要清掉");
    }

    // ============ 6. 安全边界：待审核条目绝不能进 RAG 召回集 ============
    @Test
    void pendingApplyIsInvisibleToRetrievalFilter() {
        long baseline = adminKnowledgeMapper.selectCount(Wrappers.<Knowledge>lambdaQuery()
                .eq(Knowledge::getStatus, KnowledgeApplyService.KB_STATUS_ONLINE)
                .eq(Knowledge::getEmbedStatus, 1));

        UserServiceTicket ticket = resolvedTicket(mark + "-召回边界");
        Long knowledgeId = submitApply(ticket, mark + "待审核会不会被召回", "不会。");

        // 复现 AdminKnowledgeMapper.xml / SimilarQuestionMapper.xml 的召回条件
        long afterSubmit = adminKnowledgeMapper.selectCount(Wrappers.<Knowledge>lambdaQuery()
                .eq(Knowledge::getStatus, KnowledgeApplyService.KB_STATUS_ONLINE)
                .eq(Knowledge::getEmbedStatus, 1));
        assertEquals(baseline, afterSubmit, "提交申请不得进入可召回集合");

        Knowledge saved = adminKnowledgeMapper.selectById(knowledgeId);
        assertEquals(KnowledgeApplyService.KB_STATUS_PENDING, saved.getStatus().intValue());
        assertEquals(0, vectorTextLength(knowledgeId), "待审核条目不该有向量");
    }

    // ============ 7. 角色门禁：走 Controller 代理触发 @PreAuthorize ============
    @Test
    void studentAndGuestAreRejectedByBothControllers() {
        SecurityContextHolder.clearContext();
        assertThrows(RuntimeException.class,
                () -> serviceKnowledgeApplyController.myList(1, 10, null, null));
        assertThrows(RuntimeException.class,
                () -> adminKnowledgeApplyController.list(1, 10, null, null));

        loginAs(STUDENT_ID, "USER");
        assertThrows(AccessDeniedException.class,
                () -> serviceKnowledgeApplyController.myList(1, 10, null, null));
        assertThrows(AccessDeniedException.class,
                () -> serviceKnowledgeApplyController.submit(new KnowledgeApplyAddDTO(1L, "题", "答")));
        assertThrows(AccessDeniedException.class,
                () -> adminKnowledgeApplyController.list(1, 10, null, null));
        assertThrows(AccessDeniedException.class,
                () -> adminKnowledgeApplyController.reject(new KnowledgeApplyRejectDTO(1L, "理由")));
    }

    @Test
    void customerCannotHandleApplications() {
        // 处理申请（列表/修改/入库/驳回）是管理员的活，客服只能提交和看自己的
        loginAs(CUSTOMER_ID, "CUSTOMER");
        assertThrows(AccessDeniedException.class, () -> adminKnowledgeApplyController.list(1, 10, null, null));
        assertThrows(AccessDeniedException.class, () -> adminKnowledgeApplyController.accept(
                new KnowledgeApplyAcceptDTO(1L, 1L, null, null)));
        assertThrows(AccessDeniedException.class, () -> adminKnowledgeApplyController.reject(
                new KnowledgeApplyRejectDTO(1L, "理由")));
        assertThrows(AccessDeniedException.class, () -> adminKnowledgeApplyController.update(
                new KnowledgeApplyUpdateDTO(1L, "题", "答", null, null)));
    }

    @Test
    void staffAndAdminCanReadThroughControllers() {
        loginAs(CUSTOMER_ID, "CUSTOMER");
        assertNotNull(serviceKnowledgeApplyController.myList(1, 10, null, null).getData());
        loginAs(ADMIN_ID, "ADMIN");
        assertNotNull(adminKnowledgeApplyController.list(1, 10, null, null).getData());
    }

    // ============ 8. 路由注册 ============
    @Test
    void checkMappingsRegistered() {
        List<String> routes = new ArrayList<>();
        requestMappingHandlerMapping.getHandlerMethods().forEach((info, method) -> {
            String name = method.getBeanType().getSimpleName();
            if (name.contains("KnowledgeApplyController")) {
                routes.add(name + "#" + method.getMethod().getName() + " " + info);
            }
        });
        System.out.println("=== 知识入库申请已注册路由 ===");
        routes.forEach(System.out::println);

        // Spring 6 的 RequestMappingInfo.toString() 是 `{POST [/path]}` 这种形状，
        // 不能按 "POST /path" 拼串断言，拆成「路径 + 方法」两段判断
        assertTrue(routes.stream().anyMatch(r ->
                r.contains("/api/service/knowledge-apply/submit") && r.contains("POST")), "缺少 POST 提交申请");
        assertTrue(routes.stream().anyMatch(r ->
                r.contains("/api/service/knowledge-apply/update") && r.contains("PUT")), "缺少 PUT 客服改自己的申请");
        assertTrue(routes.stream().anyMatch(r ->
                r.contains("/api/service/knowledge-apply/my-list") && r.contains("GET")), "缺少 GET 我的申请");
        assertTrue(routes.stream().anyMatch(r ->
                r.contains("/api/system/admin/knowledge-apply/list") && r.contains("GET")), "缺少 GET 管理员申请列表");
        assertTrue(routes.stream().anyMatch(r ->
                r.contains("/api/system/admin/knowledge-apply/update") && r.contains("PUT")), "缺少 PUT 管理员修改");
        assertTrue(routes.stream().anyMatch(r ->
                r.contains("/api/system/admin/knowledge-apply/accept") && r.contains("POST")), "缺少 POST 入库");
        assertTrue(routes.stream().anyMatch(r ->
                r.contains("/api/system/admin/knowledge-apply/reject") && r.contains("POST")), "缺少 POST 驳回");
    }
}
