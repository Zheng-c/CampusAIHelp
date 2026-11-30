package com.nangfang.commonmodule.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 【新增】用户手写/修改工单时提交的表单体。
 *
 * <p>为什么新建一个 DTO，而不复用已有的 {@link CreateTicketDTO}：
 * CreateTicketDTO 里 userId 是 @NotBlank 必填字段，等于让前端自己声明"我是谁"，
 * 存在被伪造 userId 给别人建单的风险（越权）。本 DTO 只有业务字段，
 * 用户身份一律由服务端从 SecurityContext 取，前端传什么都没用。</p>
 *
 * <p>两个接口共用：
 * 1）POST /api/user/ticket/create —— 用户手动编写工单；
 * 2）POST /api/user/ticket/{ticketId}/update —— 用户手动修改 AI 创建的工单草稿。</p>
 */
@Data
public class TicketFormDTO {

    @NotBlank(message = "工单标题不能为空")
    @Size(max = 200, message = "工单标题不能超过200字")
    private String title;

    @NotBlank(message = "问题描述不能为空")
    @Size(max = 2000, message = "问题描述不能超过2000字")
    private String questionContent;
}
