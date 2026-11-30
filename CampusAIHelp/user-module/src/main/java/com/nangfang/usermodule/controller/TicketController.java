package com.nangfang.usermodule.controller;  // 或你的 controller 包

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.nangfang.commonmodule.dto.TicketFormDTO;   // 【新增】
import com.nangfang.commonmodule.result.Result;
import com.nangfang.commonmodule.service.TicketService;
import com.nangfang.usermodule.dto.TicketDTO;
import com.nangfang.usermodule.service.UserService;
import com.nangfang.commonmodule.vo.TicketVO;
import jakarta.validation.Valid;   // 【新增】触发 TicketFormDTO 上的 @NotBlank/@Size 校验
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/user/ticket")
public class TicketController {

    @Autowired
    private TicketService ticketService;

    @Autowired
    private UserService userService;

    /**
     * 用户点击"确认提交"时调用
     */
    @PostMapping("/{ticketId}/confirm")
    public Result<Void> confirm(@PathVariable Long ticketId) {
        ticketService.confirmDraft(ticketId);
        return Result.success();
    }

    /**
     * 用户点击"取消"时调用
     */
    @PostMapping("/{ticketId}/cancel")
    public Result<Void> cancel(@PathVariable Long ticketId) {
        ticketService.cancelDraft(ticketId);
        return Result.success();
    }

    /**
     * 【新增】用户手动编写工单：不经过 AI，自己在页面填标题+描述后直接提交。
     * 请求体只需 {title, questionContent}，用户身份由服务端从登录态取。
     * 返回 data = 新工单号，便于前端提示"工单 #x 已提交"。
     */
    @PostMapping("/create")
    public Result<Long> create(@Valid @RequestBody TicketFormDTO form) {
        return Result.success(ticketService.createTicketByUser(form));
    }

    /**
     * 【新增】用户手动修改 AI 自动创建的工单草稿。
     * 只有草稿态（status=-1）可改；改完仍留在草稿态，由用户自己点"确认提交"进入人工队列。
     * 只传 {title, questionContent}，status/userId 由服务端控制，前端改不动。
     */
    @PostMapping("/{ticketId}/update")
    public Result<Void> update(@PathVariable Long ticketId, @Valid @RequestBody TicketFormDTO form) {
        ticketService.updateDraft(ticketId, form);
        return Result.success();
    }

    @GetMapping("/list")
    public Result<IPage<TicketVO>> list(TicketDTO ticketDTO) {
        IPage<TicketVO> page = userService.TicketList(ticketDTO);
        return Result.success(page);
    }

}