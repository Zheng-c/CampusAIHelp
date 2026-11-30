package com.nangfang.commonmodule.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("user_service_ticket")
public class UserServiceTicket {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 提交工单的登录用户ID，游客禁止创建工单，此字段一定非空 */
    private Long userId;

    /** 工单标题 */
    private String title;

    /** 用户咨询内容（拼接对话上下文） */
    private String questionContent;

    /** 工单状态：0待处理 1处理中 2已完结 3已关闭 */
    private Integer status;

    /** 管理员回复 */
    private String adminReply;

    /** 处理工单管理员id */
    private Long handleAdminId;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 回复时间 */
    private LocalDateTime replyTime;
}

