package com.nangfang.usermodule.dto;

import javax.validation.constraints.NotNull;

public class UserFeedBackDTO {
    @NotNull(message = "messageId不能为空")
    Long messageId;
    Integer feedback;

    public UserFeedBackDTO() {
    }

    public UserFeedBackDTO(Long messageId, Integer feedback) {
        this.messageId = messageId;
        this.feedback = feedback;
    }

    public Long getMessageId() {
        return messageId;
    }

    public void setMessageId(Long messageId) {
        this.messageId = messageId;
    }

    public Integer getFeedback() {
        return feedback;
    }

    public void setFeedback(Integer feedback) {
        this.feedback = feedback;
    }
}
