package com.nangfang.adminmodule.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 【新增】客服回复工单时提交的内容体。（手写 getter/setter，admin-module 无 lombok）
 */
public class TicketReplyDTO {

    @NotBlank(message = "回复内容不能为空")
    @Size(max = 2000, message = "回复内容不能超过2000字")
    private String replyContent;

    public String getReplyContent() { return replyContent; }
    public void setReplyContent(String replyContent) { this.replyContent = replyContent; }
}
