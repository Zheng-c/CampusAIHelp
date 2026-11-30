package com.nangfang.usermodule.dto;

import lombok.Data;

@Data
public class ChatSendDTO {
    /**
     * 登录用户会话id(数据库主键)
     */
    private Long sessionId;
    /**
     * 游客会话UUID
     */
    private String visitorSessionId;
    /**
     * 用户提问问题
     */
    private String question;
}
