package com.nangfang.commonmodule.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("user_chat_message")
public class UserChatMessage {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 关联会话id user_chat_session.id
     */
    private Long sessionId;

    /**
     * 发送者类型：1 用户发送，2 AI回复，3人工客服回复
     */
    private Integer senderType;

    /**
     * 消息文本内容
     */
    private String content;

    /**
     * 用户反馈：1有用，2无用，null未反馈
     */
    private Integer feedback;

    /**
     * AI回答命中的知识库主表id
     */
    private Long knowledgeBaseId;

    private LocalDateTime createTime;
}
