package com.nangfang.adminmodule.vo;

import java.time.LocalDateTime;

/**
 * 【新增】客服工作台工单列表行。
 * 在工单字段基础上多带出提交人 username/nickname，客服回单时知道是谁提的。
 * （admin-module 没有 lombok 依赖，与 UserVO 一样手写 getter/setter）
 */
public class ServiceTicketVO {
    private Long id;
    private Long userId;
    private String username;
    private String nickname;
    private String title;
    private String questionContent;
    private Integer status;
    private String adminReply;
    private Long handleAdminId;
    private LocalDateTime createTime;
    private LocalDateTime replyTime;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getNickname() { return nickname; }
    public void setNickname(String nickname) { this.nickname = nickname; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getQuestionContent() { return questionContent; }
    public void setQuestionContent(String questionContent) { this.questionContent = questionContent; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public String getAdminReply() { return adminReply; }
    public void setAdminReply(String adminReply) { this.adminReply = adminReply; }
    public Long getHandleAdminId() { return handleAdminId; }
    public void setHandleAdminId(Long handleAdminId) { this.handleAdminId = handleAdminId; }
    public LocalDateTime getCreateTime() { return createTime; }
    public void setCreateTime(LocalDateTime createTime) { this.createTime = createTime; }
    public LocalDateTime getReplyTime() { return replyTime; }
    public void setReplyTime(LocalDateTime replyTime) { this.replyTime = replyTime; }
}
