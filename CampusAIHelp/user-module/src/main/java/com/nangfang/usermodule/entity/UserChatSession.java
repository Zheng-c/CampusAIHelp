package com.nangfang.usermodule.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("user_chat_session")
public class UserChatSession {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 登录用户id；游客会话该字段为null
     */
    private Long userId;

    /**
     * 会话标题，取第一条用户提问
     */
    private String sessionTitle;

    /**
     * 会话类型：1 AI智能会话，2 转人工会话
     */
    private Integer sessionType;

    /**
     * 会话状态：1正常 0已关闭
     */
    private Integer status;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
