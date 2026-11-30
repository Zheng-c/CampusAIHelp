package com.nangfang.commonmodule.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateTicketDTO {

    /** 会话ID，用于拉取本次对话历史 */
    @NotBlank(message = "用户id不能为空")
    private String userId;

    @NotBlank(message = "工单标题不能为空")
    @Size(max = 200, message = "标题不能超过200字符")
    private String title;

    /** 用户补充描述，可选，为空时自动填充会话聊天记录 */
    private String questionContent;
}
