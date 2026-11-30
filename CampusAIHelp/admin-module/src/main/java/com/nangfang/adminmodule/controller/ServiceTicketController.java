package com.nangfang.adminmodule.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.nangfang.adminmodule.dto.TicketReplyDTO;
import com.nangfang.adminmodule.service.ServiceTicketService;
import com.nangfang.adminmodule.vo.ServiceTicketVO;
import com.nangfang.commonmodule.result.Result;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 【新增】人工客服端接口（前端路由 /service 下的工作台调用）。
 *
 * 角色门禁用 @PreAuthorize（CommonSecurityConfig 已开 @EnableMethodSecurity）：
 * LoginUser 的 authority 是 ROLE_+roleCode，hasAnyRole('ADMIN','CUSTOMER') 即只放行
 * 超级管理员和人工客服，普通学生账号在进入方法前就被 Spring Security 拦下。
 * 被拦时抛 AuthorizationDeniedException（AccessDeniedException 子类），
 * 由 admin-module 的 AuthorizationExceptionAdvice 转成 Result(403) 返回给前端。
 */
@RestController
@RequestMapping("/api/service/ticket")
@PreAuthorize("hasAnyRole('ADMIN', 'CUSTOMER')")
public class ServiceTicketController {

    @Autowired
    private ServiceTicketService serviceTicketService;

    /**
     * 客服工单列表（不含草稿）。status 可选：0 待处理 / 1 处理中 / 2 已完结 / 3 已关闭，不传 = 全部。
     */
    @GetMapping("/list")
    public Result<IPage<ServiceTicketVO>> list(@RequestParam(defaultValue = "1") Integer pageNum,
                                               @RequestParam(defaultValue = "10") Integer pageSize,
                                               @RequestParam(required = false) Integer status) {
        return Result.success(serviceTicketService.listTickets(pageNum, pageSize, status));
    }

    /**
     * 客服回复工单：保存回复内容并把状态推进到「已完结」。
     */
    @PostMapping("/{ticketId}/reply")
    public Result<Void> reply(@PathVariable Long ticketId, @Valid @RequestBody TicketReplyDTO dto) {
        serviceTicketService.reply(ticketId, dto.getReplyContent());
        return Result.success();
    }

    /**
     * 客服关闭工单：仅「待处理 / 处理中」可关。
     */
    @PostMapping("/{ticketId}/close")
    public Result<Void> close(@PathVariable Long ticketId) {
        serviceTicketService.close(ticketId);
        return Result.success();
    }
}
