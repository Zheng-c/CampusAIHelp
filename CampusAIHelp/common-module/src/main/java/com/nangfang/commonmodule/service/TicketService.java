package com.nangfang.commonmodule.service;

import com.nangfang.commonmodule.dto.CreateTicketDTO;
import com.nangfang.commonmodule.dto.TicketFormDTO;   // 【新增】用户手写/修改工单的表单体
import com.nangfang.commonmodule.entity.UserServiceTicket;
import com.nangfang.commonmodule.exception.BusinessException;
import com.nangfang.commonmodule.exception.ServiceException;   // 【新增】见 updateDraft 里的注释说明
import com.nangfang.commonmodule.mapper.UserServiceTicketMapper;
import com.nangfang.commonmodule.result.ResultCode;  // ⭐ 导入
import com.nangfang.commonmodule.utils.SecurityUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Slf4j
@Service
public class TicketService {

    @Autowired
    private UserServiceTicketMapper ticketMapper;

    public static final int STATUS_DRAFT = -1;
    public static final int STATUS_PENDING = 0;

    /**
     * AI 工具调用：创建工单草稿
     */
    public UserServiceTicket createDraft(String title, String content) {
        Long userId = SecurityUtils.getUserIdOrNull();
        if (userId == null) {
            // ⭐ 改成 ResultCode 枚举
            throw new BusinessException(ResultCode.UNAUTHORIZED, "游客暂不支持提交人工工单，请登录后重试");
        }

        UserServiceTicket ticket = new UserServiceTicket();
        ticket.setUserId(userId);
        ticket.setTitle(title);
        ticket.setQuestionContent(content);
        ticket.setStatus(STATUS_DRAFT);
        ticket.setCreateTime(LocalDateTime.now());
        ticketMapper.insert(ticket);
        log.info("创建工单草稿成功，工单号：{}，userId：{}", ticket.getId(), userId);
        return ticket;
    }

    /**
     * 用户确认：将草稿激活为正式工单
     */
    public void confirmDraft(Long ticketId) {
        Long userId = SecurityUtils.getUserIdOrNull();
        if (userId == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "请先登录");
        }

        UserServiceTicket ticket = ticketMapper.selectById(ticketId);
        if (ticket == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "工单不存在");
        }
        if (!ticket.getUserId().equals(userId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权操作该工单");
        }
        if (ticket.getStatus() == null || ticket.getStatus() != STATUS_DRAFT) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "该工单已提交或已取消，无法重复提交");
        }

        ticket.setStatus(STATUS_PENDING);
        ticketMapper.updateById(ticket);
        log.info("工单草稿确认成功，工单号：{}", ticketId);
    }

    /**
     * 用户取消：删除草稿
     */
    public void cancelDraft(Long ticketId) {
        Long userId = SecurityUtils.getUserIdOrNull();
        if (userId == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "请先登录");
        }

        UserServiceTicket ticket = ticketMapper.selectById(ticketId);
        if (ticket == null) {
            return;
        }
        if (!ticket.getUserId().equals(userId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权操作该工单");
        }
        if (ticket.getStatus() == null || ticket.getStatus() != STATUS_DRAFT) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "该工单已提交，无法取消");
        }
        ticketMapper.deleteById(ticketId);
        log.info("工单草稿取消成功，工单号：{}", ticketId);
    }

    /**
     * 保留原方法：前端直接建单
     */
    public void createTicket(CreateTicketDTO dto, Long loginUserId) {
        if (loginUserId == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "游客暂不支持提交人工工单，请登录后重试");
        }

        UserServiceTicket ticket = new UserServiceTicket();
        ticket.setUserId(loginUserId);
        ticket.setTitle(dto.getTitle());
        ticket.setQuestionContent(dto.getQuestionContent());
        ticket.setStatus(STATUS_PENDING);
        ticket.setCreateTime(LocalDateTime.now());
        ticketMapper.insert(ticket);
    }

    /**
     * 【新增】用户手动编写工单（不经过 AI，前端填完直接提交，落库即"待处理"）。
     *
     * <p>身份只认 SecurityContext 里的登录态，不接受前端传来的 userId，避免越权代他人建单。</p>
     *
     * @return 新建工单的工单号，前端可直接提示"工单 #x 已提交"
     */
    public Long createTicketByUser(TicketFormDTO form) {
        Long userId = SecurityUtils.getUserIdOrNull();
        if (userId == null) {
            // 与 createDraft 保持同一口径：code 用 401，前端能识别成"登录已失效"统一跳登录页
            throw new ServiceException(ResultCode.UNAUTHORIZED.getCode(),
                    ResultCode.TICKET_GUEST_FORBIDDEN.getMsg());
        }

        UserServiceTicket ticket = new UserServiceTicket();
        ticket.setUserId(userId);
        ticket.setTitle(form.getTitle().trim());
        ticket.setQuestionContent(form.getQuestionContent().trim());
        ticket.setStatus(STATUS_PENDING);
        ticket.setCreateTime(LocalDateTime.now());
        ticketMapper.insert(ticket);
        log.info("用户手动创建工单成功，工单号：{}，userId：{}", ticket.getId(), userId);
        return ticket.getId();
    }

    /**
     * 【新增】用户手动修改 AI 自动创建的工单草稿。
     *
     * <p>三道校验与 confirmDraft 完全一致，顺序不能调：
     * 登录态 -> 工单存在 -> 归属自己（防 IDOR：只改 ticketId 就想改别人的单）-> 只有草稿态可改。
     * 已提交（status=0）或已由客服回复的单一律拒绝，防止用户改写完把已受理的内容也改掉。</p>
     *
     * <p>这里抛 ServiceException 而不是 BusinessException，原因是 GlobalExceptionHandler
     * 只对 ServiceException 做了 code+msg 的透传；BusinessException 会落到 RuntimeException
     * 分支被替换成"服务器内部错误"，前端拿不到真实原因（你的老代码保持原样，未做任何改动）。</p>
     */
    public void updateDraft(Long ticketId, TicketFormDTO form) {
        Long userId = SecurityUtils.getUserIdOrNull();
        if (userId == null) {
            throw new ServiceException(ResultCode.UNAUTHORIZED.getCode(), "请先登录后再修改工单");
        }

        UserServiceTicket ticket = ticketMapper.selectById(ticketId);
        if (ticket == null) {
            throw new ServiceException(ResultCode.TICKET_NOT_FOUND.getCode(), "工单不存在");
        }
        if (!userId.equals(ticket.getUserId())) {
            throw new ServiceException(ResultCode.TICKET_NO_PERMISSION.getCode(), "无权修改该工单");
        }
        if (ticket.getStatus() == null || ticket.getStatus() != STATUS_DRAFT) {
            throw new ServiceException(ResultCode.TICKET_STATUS_ERROR.getCode(),
                    "该工单已提交或由客服处理中，不能再修改");
        }

        ticket.setTitle(form.getTitle().trim());
        ticket.setQuestionContent(form.getQuestionContent().trim());
        ticketMapper.updateById(ticket);
        log.info("工单草稿修改成功，工单号：{}，userId：{}", ticketId, userId);
    }
}