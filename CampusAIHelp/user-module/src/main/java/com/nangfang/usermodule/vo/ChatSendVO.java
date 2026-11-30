package com.nangfang.usermodule.vo;

import lombok.Data;

@Data
public class ChatSendVO {
    /**
     * 登录用户消息id；游客为null
     */
    private Long messageId;
    /**
     * 游客消息下标；登录用户为null
     */
    private Long visitorMessageIndex;
    /**
     * AI回答文本
     */
    private String aiAnswer;
    /**
     * 命中知识库id
     */
    private Long knowledgeBaseId;
}