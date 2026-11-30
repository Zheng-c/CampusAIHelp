package com.nangfang.commonmodule.dto;

import lombok.Data;

import java.math.BigDecimal;


/**
 * RAG单条召回结果
 */
public class RagItemDTO {
    /**
     * 知识库主表id
     */
    private Long kbBaseId;
    /**
     * 来源问题文本（标准问题 / 相似问）
     */
    private String sourceQuestion;
    /**
     * 知识库标准答案
     */
    private String answer;
    /**
     * 关键词
     */
    private String keywords;
    /**
     * 优先级
     */
    private Integer priority;
    /**
     * 向量相似度 [0‑1]
     */
    private BigDecimal vectorScore;
    /**
     * 关键词得分 [0‑1]
     */
    private BigDecimal keywordScore;
    /**
     * 最终综合得分
     */
    private BigDecimal finalScore;

    public RagItemDTO() {
    }

    public RagItemDTO(Long kbBaseId, String sourceQuestion, String answer, String keywords, Integer priority, BigDecimal vectorScore, BigDecimal keywordScore, BigDecimal finalScore) {
        this.kbBaseId = kbBaseId;
        this.sourceQuestion = sourceQuestion;
        this.answer = answer;
        this.keywords = keywords;
        this.priority = priority;
        this.vectorScore = vectorScore;
        this.keywordScore = keywordScore;
        this.finalScore = finalScore;
    }

    public Long getKbBaseId() {
        return kbBaseId;
    }

    public void setKbBaseId(Long kbBaseId) {
        this.kbBaseId = kbBaseId;
    }

    public String getSourceQuestion() {
        return sourceQuestion;
    }

    public void setSourceQuestion(String sourceQuestion) {
        this.sourceQuestion = sourceQuestion;
    }

    public String getAnswer() {
        return answer;
    }

    public void setAnswer(String answer) {
        this.answer = answer;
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

    public BigDecimal getVectorScore() {
        return vectorScore;
    }

    public void setVectorScore(BigDecimal vectorScore) {
        this.vectorScore = vectorScore;
    }

    public BigDecimal getKeywordScore() {
        return keywordScore;
    }

    public void setKeywordScore(BigDecimal keywordScore) {
        this.keywordScore = keywordScore;
    }

    public BigDecimal getFinalScore() {
        return finalScore;
    }

    public void setFinalScore(BigDecimal finalScore) {
        this.finalScore = finalScore;
    }
}
