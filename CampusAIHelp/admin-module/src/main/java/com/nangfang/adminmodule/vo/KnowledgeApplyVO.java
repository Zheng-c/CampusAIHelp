package com.nangfang.adminmodule.vo;

import java.time.LocalDateTime;

/**
 * 【新增】知识入库申请列表行。
 *
 * 一条申请就是 sys_knowledge_base 里的一行 + sys_knowledge_log 里的审批痕迹，
 * 没有额外的申请表，所以这里的 id 直接就是知识条目 id。
 * （admin-module 没有 lombok 依赖，与 ServiceTicketVO 一样手写 getter/setter）
 */
public class KnowledgeApplyVO {

    /** sys_knowledge_base.id */
    private Long knowledgeId;

    /** 申请转正后的标准问题 */
    private String question;

    /** 申请转正后的标准答案 */
    private String answer;

    /** 分类：客服提交时可以为空，由管理员入库前补全 */
    private Long categoryId;
    private String categoryName;

    private String keywords;
    private Integer priority;

    /** 知识条目状态：2 待审核 / 1 已入库 / 0 已停用 / 3 已驳回 */
    private Integer status;

    /** 申请状态（由审批日志派生，前端只看这个）：0 待审核 / 1 已入库 / 2 已驳回 */
    private Integer applyState;

    /** 向量化状态：待审核阶段为 0（未向量化），入库时才生成向量 */
    private Integer embedStatus;

    /** 来源工单：谁提的工单、工单标题，让管理员知道这条知识是从哪个真实问题来的 */
    private Long sourceTicketId;
    private String sourceTicketTitle;

    /** 提交申请的客服 */
    private Long applyUserId;
    private String applyUserName;
    private LocalDateTime applyTime;

    /** 处理人（入库或驳回的管理员）与驳回理由 */
    private Long handleUserId;
    private String handleUserName;
    private LocalDateTime handleTime;
    private String rejectReason;

    public Long getKnowledgeId() { return knowledgeId; }
    public void setKnowledgeId(Long knowledgeId) { this.knowledgeId = knowledgeId; }
    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }
    public String getAnswer() { return answer; }
    public void setAnswer(String answer) { this.answer = answer; }
    public Long getCategoryId() { return categoryId; }
    public void setCategoryId(Long categoryId) { this.categoryId = categoryId; }
    public String getCategoryName() { return categoryName; }
    public void setCategoryName(String categoryName) { this.categoryName = categoryName; }
    public String getKeywords() { return keywords; }
    public void setKeywords(String keywords) { this.keywords = keywords; }
    public Integer getPriority() { return priority; }
    public void setPriority(Integer priority) { this.priority = priority; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public Integer getApplyState() { return applyState; }
    public void setApplyState(Integer applyState) { this.applyState = applyState; }
    public Integer getEmbedStatus() { return embedStatus; }
    public void setEmbedStatus(Integer embedStatus) { this.embedStatus = embedStatus; }
    public Long getSourceTicketId() { return sourceTicketId; }
    public void setSourceTicketId(Long sourceTicketId) { this.sourceTicketId = sourceTicketId; }
    public String getSourceTicketTitle() { return sourceTicketTitle; }
    public void setSourceTicketTitle(String sourceTicketTitle) { this.sourceTicketTitle = sourceTicketTitle; }
    public Long getApplyUserId() { return applyUserId; }
    public void setApplyUserId(Long applyUserId) { this.applyUserId = applyUserId; }
    public String getApplyUserName() { return applyUserName; }
    public void setApplyUserName(String applyUserName) { this.applyUserName = applyUserName; }
    public LocalDateTime getApplyTime() { return applyTime; }
    public void setApplyTime(LocalDateTime applyTime) { this.applyTime = applyTime; }
    public Long getHandleUserId() { return handleUserId; }
    public void setHandleUserId(Long handleUserId) { this.handleUserId = handleUserId; }
    public String getHandleUserName() { return handleUserName; }
    public void setHandleUserName(String handleUserName) { this.handleUserName = handleUserName; }
    public LocalDateTime getHandleTime() { return handleTime; }
    public void setHandleTime(LocalDateTime handleTime) { this.handleTime = handleTime; }
    public String getRejectReason() { return rejectReason; }
    public void setRejectReason(String rejectReason) { this.rejectReason = rejectReason; }
}
