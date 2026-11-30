package com.nangfang.commonmodule.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class TicketVO {
    private Long id;
    private Long userId;
    private String title;
    private String questionContent;
    private Integer status;
    private String adminReply;
    private Long handleAdminId;
    private LocalDateTime createTime;
    private LocalDateTime replyTime;
}
