package com.nangfang.commonmodule.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ChatMessageVO {
    /**
     * 登录用户消息id，游客返回null
     */
    private Long id;
    /**
     * 消息下标（游客模式）
     */
    private Long msgIndex;
    /**
     * 发送者类型：1用户 2AI 3人工客服
     */
    private Integer senderType;
    /**
     * 消息内容
     */
    private String content;
    /**
     * 用户反馈 1有用 2无用 null无反馈
     */
    private Integer feedback;
    /**
     * 命中知识库id
     */
    private Long knowledgeBaseId;
    private LocalDateTime createTime;
}
