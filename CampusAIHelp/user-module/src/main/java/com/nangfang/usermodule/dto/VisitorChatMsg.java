package com.nangfang.usermodule.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class VisitorChatMsg {
    /** 1 用户；2 AI */
    private Integer senderType;
    private String content;
    private Long knowledgeBaseId;
}
