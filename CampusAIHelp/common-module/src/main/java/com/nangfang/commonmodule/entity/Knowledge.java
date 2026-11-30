package com.nangfang.commonmodule.entity;
//

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.nangfang.commonmodule.handler.PgVectorTypeHandler;

import java.time.LocalDateTime;
import java.util.List;

@TableName("sys_knowledge_base")
public class Knowledge {
    /**
     * 知识库主键ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 用户提问的标准问题
     */
    private String question;

    /**
     * 知识库标准答案
     */
    private String answer;

    /**
     * 分类ID，关联 sys_knowledge_category.id
     */
    private Long categoryId;

    /**
     * 知识分类冗余展示字段
     */
    private String category;

    /**
     * 关键词，逗号分隔，用于关键词召回
     */
    private String keywords;

    /**
     * 优先级，越大越优先，用于召回加权排序
     */
    private Integer priority;

    @TableField(typeHandler = PgVectorTypeHandler.class)
    private List<Double> embedding;

    /**
     * 0待向量化 1成功 2失败
     */
    private Integer embedStatus;

    /**
     * 知识被命中召回次数
     */
    private Long hitCount;

    /**
     * 状态：1启用 0禁用；禁用后RAG检索不会命中该条知识
     */
    private Integer status;

    /**
     * 创建人id，sys_user.id
     */
    @TableField(value = "create_by")
    private Long createBy;


    /**
     * 更新人id，sys_user.id
     */
    @TableField(value = "update_by")
    private Long updateBy;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;

    public Knowledge() {
    }

    public Knowledge(Long id, String question, String answer, Long categoryId, String category, String keywords, Integer priority, List<Double> embedding, Integer embedStatus, Long hitCount, Integer status, Long createBy, Long updateBy, LocalDateTime createTime, LocalDateTime updateTime) {
        this.id = id;
        this.question = question;
        this.answer = answer;
        this.categoryId = categoryId;
        this.category = category;
        this.keywords = keywords;
        this.priority = priority;
        this.embedding = embedding;
        this.embedStatus = embedStatus;
        this.hitCount = hitCount;
        this.status = status;
        this.createBy = createBy;
        this.updateBy = updateBy;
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

    public List<Double> getEmbedding() {
        return embedding;
    }

    public void setEmbedding(List<Double> embedding) {
        this.embedding = embedding;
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

    public Long getUpdateBy() {
        return updateBy;
    }

    public void setUpdateBy(Long updateBy) {
        this.updateBy = updateBy;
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
