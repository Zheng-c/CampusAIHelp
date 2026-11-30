package com.nangfang.usermodule.dto;

import lombok.Data;

@Data
public class ChatSessionCreateDTO {
    /**
     * 游客传入：前端生成UUID；登录用户该字段为null
     */
    private String visitorSessionId;
}
