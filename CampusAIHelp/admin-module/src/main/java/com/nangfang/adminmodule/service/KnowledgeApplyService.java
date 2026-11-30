package com.nangfang.adminmodule.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.nangfang.adminmodule.dto.KnowledgeApplyAcceptDTO;
import com.nangfang.adminmodule.dto.KnowledgeApplyAddDTO;
import com.nangfang.adminmodule.dto.KnowledgeApplyRejectDTO;
import com.nangfang.adminmodule.dto.KnowledgeApplyUpdateDTO;
import com.nangfang.adminmodule.entity.KnowledgeLog;
import com.nangfang.adminmodule.mapper.KnowledgeApplyMapper;
import com.nangfang.adminmodule.mapper.KnowledgeLogMapper;
import com.nangfang.adminmodule.mapper.ServiceTicketMapper;
import com.nangfang.adminmodule.vo.KnowledgeApplyVO;
import com.nangfang.commonmodule.entity.Category;
import com.nangfang.commonmodule.entity.Knowledge;
import com.nangfang.commonmodule.entity.UserServiceTicket;
import com.nangfang.commonmodule.exception.ServiceException;
import com.nangfang.commonmodule.mapper.AdminCategoryMapper;
import com.nangfang.commonmodule.mapper.AdminKnowledgeMapper;
import com.nangfang.commonmodule.result.ResultCode;
import com.nangfang.commonmodule.security.LoginUser;
import com.nangfang.commonmodule.service.EmbeddingService;
import com.nangfang.commonmodule.utils.SecurityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 【新增】知识入库申请：把客服处理完的真实工单沉淀成知识库条目。
 *
 * 为什么不建新表（这是和用户确认过的口径）：
 *   申请本体直接就是 sys_knowledge_base 里的一行，只填 question + answer，
 *   分类/关键词/优先级留给管理员在审批时补全；审批痕迹记在已有的 sys_knowledge_log。
 *   于是三个状态复用主表 status 一列：
 *     status = 2 待审核（新引入的值，只有申请会用）
 *     status = 1 已入库（管理员审核通过，正式参与 RAG 召回）
 *     status = 0 已停用 / 已驳回（驳回时落回 0，内容保留可追溯）
 *   检索侧天然安全：AdminKnowledgeMapper.xml 与 SimilarQuestionMapper.xml 的向量召回
 *   都带 status = 1 AND embed_status = 1，未审核的条目不可能污染回答。
 *
 * 向量化延后到「入库」这一步才做：待审核阶段不调嵌入模型，
 * 一是省掉被驳回条目的无用调用，二是避免上游限流（429）时把客服的提交动作带崩。
 */
@Service
public class KnowledgeApplyService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeApplyService.class);

    /** 主表状态：2=待审核（申请队列专用），1=已入库，0=停用/已驳回 */
    public static final int KB_STATUS_PENDING = 2;
    public static final int KB_STATUS_ONLINE = 1;
    public static final int KB_STATUS_DISABLED = 0;

    /** 日志类型：申请 / 审核通过入库 / 驳回 / 修改待审核内容 */
    private static final String LOG_APPLY = "APPLY";
    private static final String LOG_ACCEPT = "APPLY_ACCEPT";
    private static final String LOG_REJECT = "APPLY_REJECT";
    private static final String LOG_EDIT = "APPLY_EDIT";

    private static final int QUESTION_MAX_LENGTH = 200;
    private static final int ANSWER_MAX_LENGTH = 5000;

    @Autowired
    private AdminKnowledgeMapper adminKnowledgeMapper;
    @Autowired
    private KnowledgeLogMapper knowledgeLogMapper;
    @Autowired
    private KnowledgeApplyMapper knowledgeApplyMapper;
    @Autowired
    private ServiceTicketMapper serviceTicketMapper;
    @Autowired
    private AdminCategoryMapper adminCategoryMapper;
    @Autowired
    private EmbeddingService embeddingService;

    // ==================== 客服：提交申请 ====================

    /**
     * 客服把「工单里学生的真实问题 + 自己给出的答案」提交成一条待审核知识。
     * 只有已回复完结（2）或已关闭（3）的工单才允许提交：没结论的工单沉淀不出知识。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long submit(KnowledgeApplyAddDTO dto) {
        LoginUser staff = currentStaff();
        String question = trim(dto.question());
        String answer = trim(dto.answer());
        requireText(question, "标准问题不能为空");
        requireText(answer, "标准答案不能为空");
        requireLength(question, QUESTION_MAX_LENGTH, "标准问题");
        requireLength(answer, ANSWER_MAX_LENGTH, "标准答案");

        if (dto.ticketId() == null) {
            throw new ServiceException(ResultCode.PARAM_ERROR.getCode(), "缺少来源工单");
        }
        UserServiceTicket ticket = serviceTicketMapper.selectById(dto.ticketId());
        if (ticket == null) {
            throw new ServiceException(ResultCode.TICKET_NOT_FOUND.getCode(), "工单不存在");
        }
        Integer ticketStatus = ticket.getStatus();
        if (ticketStatus == null
                || (ticketStatus != ServiceTicketService.STATUS_RESOLVED
                && ticketStatus != ServiceTicketService.STATUS_CLOSED)) {
            throw new ServiceException(ResultCode.TICKET_STATUS_ERROR.getCode(),
                    "工单尚未处理完成，先把工单回复完结再提交知识申请");
        }

        // 同题查重：待审核队列里、知识库里的都拦掉，免得管理员收到一堆重复条目
        if (knowledgeApplyMapper.countPendingByQuestion(question) > 0) {
            throw new ServiceException(ResultCode.REPEAT_SUBMIT.getCode(),
                    "该问题已经在待审核队列里，请勿重复提交");
        }
        Long duplicated = adminKnowledgeMapper.selectCount(Wrappers.<Knowledge>lambdaQuery()
                .eq(Knowledge::getQuestion, question)
                .in(Knowledge::getStatus, KB_STATUS_ONLINE, KB_STATUS_PENDING));
        if (duplicated != null && duplicated > 0) {
            throw new ServiceException(ResultCode.KNOWLEDGE_DUPLICATE.getCode(),
                    "知识库里已存在相同的标准问题，请直接编辑那条知识而不是重复提交");
        }

        // 【新增 2026-11-08 防臃肿方案A】同一个问题被驳回后重新提交时，直接复活旧行而不是新建一行：
        // 每道题在知识表里历史最多占一行，反复驳回也不会让表膨胀；完整流水都在日志表里。
        // 只复活「最后一步是驳回」的行：管理员在知识库里主动停用的在线知识不算，那种情况走下面的新行。
        Long rejectedId = knowledgeApplyMapper.selectRejectedByQuestion(question);
        if (rejectedId != null) {
            adminKnowledgeMapper.update(null, Wrappers.<Knowledge>lambdaUpdate()
                    .eq(Knowledge::getId, rejectedId)
                    .set(Knowledge::getQuestion, question)
                    .set(Knowledge::getAnswer, answer)
                    // 分类/关键词/优先级是管理员入库时再定的，重提等于一份新申请，旧审批字段清掉
                    .set(Knowledge::getCategoryId, null)
                    .set(Knowledge::getKeywords, null)
                    .set(Knowledge::getPriority, 0)
                    .set(Knowledge::getStatus, KB_STATUS_PENDING)
                    .set(Knowledge::getUpdateBy, staff.getUserId())
                    .set(Knowledge::getUpdateTime, LocalDateTime.now()));
            // 内容写「重新提交」，列表解析工单号的正则（工单#(\d+)）不受影响
            writeLog(rejectedId, LOG_APPLY, staff.getUserId(),
                    "工单#" + ticket.getId() + " 申请入库（重新提交）");
            log.info("驳回行复活重提，知识条目id：{}，来源工单id：{}", rejectedId, ticket.getId());
            return rejectedId;
        }

        Knowledge knowledge = new Knowledge();
        knowledge.setQuestion(question);
        knowledge.setAnswer(answer);
        // 分类、关键词、优先级都留空：管理员审批时补全，这是这个功能的分工
        knowledge.setCategoryId(null);
        knowledge.setKeywords(null);
        knowledge.setPriority(0);
        knowledge.setStatus(KB_STATUS_PENDING);
        knowledge.setEmbedStatus(0);
        knowledge.setHitCount(0L);
        knowledge.setCreateBy(staff.getUserId());
        knowledge.setUpdateBy(staff.getUserId());
        adminKnowledgeMapper.insert(knowledge);

        // 来源工单号写在日志文字里（格式固定为「工单#<id> 申请入库」），列表查询时再解析出来，
        // 这样不用给 sys_knowledge_base 加一列 ticket_id。
        writeLog(knowledge.getId(), LOG_APPLY, staff.getUserId(),
                "工单#" + ticket.getId() + " 申请入库");
        log.info("客服提交知识入库申请成功，知识条目id：{}，来源工单id：{}", knowledge.getId(), ticket.getId());
        return knowledge.getId();
    }

    /**
     * 修改待审核内容：客服只能改自己提交的，管理员可以改任意一条
     * （管理员通常就是在这里把分类、关键词补好，再点入库）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateDraft(KnowledgeApplyUpdateDTO dto) {
        LoginUser staff = currentStaff();
        Knowledge knowledge = requirePendingKnowledge(dto.knowledgeId());

        boolean isAdmin = "ADMIN".equals(staff.getRoleCode());
        if (!isAdmin && !staff.getUserId().equals(knowledge.getCreateBy())) {
            throw new ServiceException(ResultCode.USER_PERMISSION_DENIED.getCode(), "只能修改自己提交的入库申请");
        }

        String question = trim(dto.question());
        String answer = trim(dto.answer());
        requireText(question, "标准问题不能为空");
        requireText(answer, "标准答案不能为空");
        requireLength(question, QUESTION_MAX_LENGTH, "标准问题");
        requireLength(answer, ANSWER_MAX_LENGTH, "标准答案");

        if (!question.equals(knowledge.getQuestion())
                && knowledgeApplyMapper.countPendingByQuestion(question) > 0) {
            throw new ServiceException(ResultCode.REPEAT_SUBMIT.getCode(), "待审核队列里已有相同的标准问题");
        }
        if (dto.categoryId() != null && adminCategoryMapper.selectById(dto.categoryId()) == null) {
            throw new ServiceException(ResultCode.KNOWLEDGE_CATEGORY_NOT_FOUND.getCode(), "所选知识分类不存在");
        }

        Knowledge update = new Knowledge();
        update.setId(knowledge.getId());
        update.setQuestion(question);
        update.setAnswer(answer);
        update.setCategoryId(dto.categoryId());
        update.setKeywords(trim(dto.keywords()));
        update.setUpdateBy(staff.getUserId());
        // 说明：MyBatis-Plus 的 updateById 默认忽略 null 字段，所以这里不会把已填的分类清空
        adminKnowledgeMapper.updateById(update);

        writeLog(knowledge.getId(), LOG_EDIT, staff.getUserId(), "修改待审核的入库申请内容");
    }

    // ==================== 管理员：入库 / 驳回 ====================

    /**
     * 审核通过并正式入库：补全分类/关键词 → 生成向量 → status 置 1（此刻起参与 RAG 召回）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void accept(KnowledgeApplyAcceptDTO dto) {
        LoginUser admin = currentStaff();
        Knowledge knowledge = requirePendingKnowledge(dto.knowledgeId());

        if (dto.categoryId() == null) {
            throw new ServiceException(ResultCode.PARAM_ERROR.getCode(), "入库前必须先选择知识分类");
        }
        Category category = adminCategoryMapper.selectById(dto.categoryId());
        if (category == null) {
            throw new ServiceException(ResultCode.KNOWLEDGE_CATEGORY_NOT_FOUND.getCode(), "所选知识分类不存在");
        }

        // 【新增 2026-11-08】关键词也必填：RagRetrieveService 的综合得分里关键词分占 0.2 权重，
        // 留空等于白丢这部分信号；前端已把「确认入库」按钮禁用，这里做后端兜底
        String keywords = trim(dto.keywords());
        if (keywords == null || keywords.isEmpty()) {
            throw new ServiceException(ResultCode.PARAM_ERROR.getCode(), "入库前必须填写关键词");
        }

        List<Double> vector;
        try {
            float[] embedding = embeddingService.getEmbedding(knowledge.getQuestion());
            if (embedding == null || embedding.length == 0) {
                throw new IllegalStateException("嵌入模型返回空向量");
            }
            vector = new ArrayList<>(embedding.length);
            for (float value : embedding) {
                vector.add((double) value);
            }
        } catch (Exception e) {
            // 向量化失败不入库，条目留在待审核队列里，管理员稍后重试即可
            log.warn("知识入库申请向量化失败，知识条目id：{}", knowledge.getId(), e);
            throw new ServiceException(ResultCode.AI_EMBEDDING_ERROR.getCode(),
                    "向量化失败，该申请仍留在待审核队列中，请稍后重试");
        }

        Knowledge update = new Knowledge();
        update.setId(knowledge.getId());
        update.setCategoryId(dto.categoryId());
        update.setKeywords(keywords);
        update.setPriority(dto.priority() == null ? 0 : dto.priority());
        update.setEmbedding(vector);
        update.setEmbedStatus(1);
        update.setStatus(KB_STATUS_ONLINE);
        update.setUpdateBy(admin.getUserId());
        adminKnowledgeMapper.updateById(update);

        writeLog(knowledge.getId(), LOG_ACCEPT, admin.getUserId(),
                "审核通过，正式入库：" + knowledge.getQuestion());
        log.info("知识入库申请审核通过，知识条目id：{}", knowledge.getId());
    }

    /**
     * 驳回：内容保留但主表状态落回 0（停用），理由写进日志给客服看。
     */
    @Transactional(rollbackFor = Exception.class)
    public void reject(KnowledgeApplyRejectDTO dto) {
        LoginUser admin = currentStaff();
        Knowledge knowledge = requirePendingKnowledge(dto.knowledgeId());

        String reason = trim(dto.reason());
        requireText(reason, "驳回理由不能为空");
        requireLength(reason, 500, "驳回理由");

        Knowledge update = new Knowledge();
        update.setId(knowledge.getId());
        update.setStatus(KB_STATUS_DISABLED);
        update.setUpdateBy(admin.getUserId());
        adminKnowledgeMapper.updateById(update);

        writeLog(knowledge.getId(), LOG_REJECT, admin.getUserId(), "驳回理由：" + reason);
        log.info("知识入库申请被驳回，知识条目id：{}", knowledge.getId());
    }

    // ==================== 查询 ====================

    /**
     * @param state       0 待审核 / 1 已入库 / 2 已驳回，null = 全部
     * @param applyUserId 只看某个人提交的申请（客服端传自己），null = 全部
     */
    public IPage<KnowledgeApplyVO> list(Integer state, String keyword, Long applyUserId,
                                        Integer pageNum, Integer pageSize) {
        int num = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int size = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 50);
        int offset = (num - 1) * size;
        String trimmed = trim(keyword);

        Page<KnowledgeApplyVO> page = new Page<>(num, size);
        page.setRecords(knowledgeApplyMapper.selectApplyPage(state, trimmed, applyUserId, offset, size));
        page.setTotal(knowledgeApplyMapper.countApply(state, trimmed, applyUserId));
        return page;
    }

    // ==================== 私有辅助 ====================

    /** 取知识条目并校验它还在待审核状态：已入库/已驳回/被删除的都拦下 */
    private Knowledge requirePendingKnowledge(Long knowledgeId) {
        if (knowledgeId == null) {
            throw new ServiceException(ResultCode.PARAM_ERROR.getCode(), "缺少知识条目id");
        }
        Knowledge knowledge = adminKnowledgeMapper.selectById(knowledgeId);
        if (knowledge == null) {
            throw new ServiceException(ResultCode.KNOWLEDGE_NOT_FOUND.getCode(), "该入库申请不存在");
        }
        if (knowledge.getStatus() == null || knowledge.getStatus() != KB_STATUS_PENDING) {
            String reason = knowledge.getStatus() != null && knowledge.getStatus() == KB_STATUS_ONLINE
                    ? "该申请已入库，请直接到知识库管理里编辑"
                    : "该申请已被驳回或已出队，无需再处理";
            throw new ServiceException(ResultCode.OPERATION_FAILED.getCode(), reason);
        }
        return knowledge;
    }

    private void writeLog(Long knowledgeId, String operateType, Long operatorId, String content) {
        KnowledgeLog log = new KnowledgeLog();
        log.setKnowledgeId(knowledgeId);
        log.setOperateType(operateType);
        log.setOperatorId(operatorId);
        log.setOperateContent(content);
        knowledgeLogMapper.insert(log);
    }

    /** 角色门禁在 Controller 的 @PreAuthorize 上，这里只取登录人，拿不到就按未登录处理 */
    private LoginUser currentStaff() {
        LoginUser loginUser = SecurityUtils.getLoginUserOrNull();
        if (loginUser == null) {
            throw new ServiceException(ResultCode.UNAUTHORIZED.getCode(), "请先登录");
        }
        return loginUser;
    }

    private String trim(String text) {
        return text == null ? null : text.trim();
    }

    private void requireText(String value, String message) {
        if (value == null || value.isEmpty()) {
            throw new ServiceException(ResultCode.PARAM_ERROR.getCode(), message);
        }
    }

    private void requireLength(String value, int maxLength, String field) {
        if (value.length() > maxLength) {
            throw new ServiceException(ResultCode.PARAM_ERROR.getCode(),
                    field + "不能超过 " + maxLength + " 个字符");
        }
    }
}
