package com.nangfang.adminmodule.vo;


public class AdminSimilarQuestionVO {

    private Long id;

    /**
     * 相似问题
     */
    private String question;

    /**
     * 向量嵌入状态：0未生成，1已生成
     */
    private Integer embedStatus;

    /**
     * 状态 0禁用 1启用
     */
    private Integer status;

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

    public Integer getEmbedStatus() {
        return embedStatus;
    }

    public void setEmbedStatus(Integer embedStatus) {
        this.embedStatus = embedStatus;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }
}
