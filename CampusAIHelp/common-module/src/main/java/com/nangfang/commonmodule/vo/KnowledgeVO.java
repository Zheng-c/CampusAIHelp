package com.nangfang.commonmodule.vo;

import com.baomidou.mybatisplus.annotation.TableField;

import java.time.LocalDateTime;

public class KnowledgeVO {

    private Long id;

    private String question;

    private String answer;

    private Long categoryId;

    private String category;

    private String keywords;

    private Integer priority;

    private Integer embedStatus;

    private Long hitCount;

    private Integer status;

    @TableField(value = "create_by")
    private Long createBy;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    public KnowledgeVO() {
    }

    public KnowledgeVO(Long id, String question, String answer, Long categoryId, String category, String keywords, Integer priority, Integer embedStatus, Long hitCount, Integer status, Long createBy, LocalDateTime createTime, LocalDateTime updateTime) {
        this.id = id;
        this.question = question;
        this.answer = answer;
        this.categoryId = categoryId;
        this.category = category;
        this.keywords = keywords;
        this.priority = priority;
        this.embedStatus = embedStatus;
        this.hitCount = hitCount;
        this.status = status;
        this.createBy = createBy;
        this.createTime = createTime;
        this.updateTime = updateTime;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getQuestion() {
        return question;
    }

    public void setQuestion(String question) {
        this.question = question;
    }

    public String getAnswer() {
        return answer;
    }

    public void setAnswer(String answer) {
        this.answer = answer;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getKeywords() {
        return keywords;
    }

    public void setKeywords(String keywords) {
        this.keywords = keywords;
    }

    public Integer getPriority() {
        return priority;
    }

    public void setPriority(Integer priority) {
        this.priority = priority;
    }

    public Integer getEmbedStatus() {
        return embedStatus;
    }

    public void setEmbedStatus(Integer embedStatus) {
        this.embedStatus = embedStatus;
    }

    public Long getHitCount() {
        return hitCount;
    }

    public void setHitCount(Long hitCount) {
        this.hitCount = hitCount;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public Long getCreateBy() {
        return createBy;
    }

    public void setCreateBy(Long createBy) {
        this.createBy = createBy;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    public LocalDateTime getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(LocalDateTime updateTime) {
        this.updateTime = updateTime;
    }
}
