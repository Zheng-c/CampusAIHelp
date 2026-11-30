package com.nangfang.adminmodule.vo;

import java.util.List;

public class AdminKnowledgeDetailVO {

    private Long id;

    /**
     * 主问题
     */
    private String question;

    /**
     * 回答内容
     */
    private String answer;

    /**
     * 分类id
     */
    private Long categoryId;

    /**
     * 分类名称
     */
    private String category;

    /**
     * 关键词，逗号分隔
     */
    private String keywords;

    /**
     * 优先级
     */
    private Integer priority;

    /**
     * 向量嵌入状态
     */
    private Integer embedStatus;

    /**
     * 点击命中次数
     */
    private Integer hitCount;

    /**
     * 状态
     */
    private Integer status;

    /**
     * 关联全部相似问法列表
     */
    private List<AdminSimilarQuestionVO> similarQuestionList;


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

    public Integer getHitCount() {
        return hitCount;
    }

    public void setHitCount(Integer hitCount) {
        this.hitCount = hitCount;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public List<AdminSimilarQuestionVO> getSimilarQuestionList() {
        return similarQuestionList;
    }

    public void setSimilarQuestionList(List<AdminSimilarQuestionVO> similarQuestionList) {
        this.similarQuestionList = similarQuestionList;
    }
}
