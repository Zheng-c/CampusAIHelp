package com.nangfang.commonmodule.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

@TableName("sys_knowledge_question")
public class SimilarQuestion {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 关联知识库主表id，数据库列 kb_id
     */
    private Long kbId;

    private String question;

    /**
     * 向量字段，double数组，配合TypeHandler
     */
    private double[] embedding;

    private Integer embedStatus;

    private Integer status;

    private LocalDateTime createTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getKbId() {
        return kbId;
    }

    public void setKbId(Long kbId) {
        this.kbId = kbId;
    }

    public String getQuestion() {
        return question;
    }

    public void setQuestion(String question) {
        this.question = question;
    }

    public double[] getEmbedding() {
        return embedding;
    }

    public void setEmbedding(double[] embedding) {
        this.embedding = embedding;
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

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    // 如果表里没有update_by、update_time就直接删掉这两个属性！
//    private Long updateBy;
//    private LocalDateTime updateTime;
}
