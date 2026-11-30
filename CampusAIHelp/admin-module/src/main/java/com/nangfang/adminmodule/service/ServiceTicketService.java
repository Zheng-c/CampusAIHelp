package com.nangfang.adminmodule.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.nangfang.adminmodule.mapper.ServiceTicketMapper;
import com.nangfang.adminmodule.vo.ServiceTicketVO;
import com.nangfang.commonmodule.entity.UserServiceTicket;
import com.nangfang.commonmodule.exception.ServiceException;
import com.nangfang.commonmodule.result.ResultCode;
import com.nangfang.commonmodule.security.LoginUser;
import com.nangfang.commonmodule.utils.SecurityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 【新增】人工客服处理工单的核心逻辑。
 *
 * 角色门禁不在本类：Controller 上的 @PreAuthorize("hasAnyRole('ADMIN','CUSTOMER')")
 * 已在进入 Service 前拦下越权请求，这里只管业务规则。
 *
 * 工单状态语义（与 UserServiceTicket 实体注释一致）：
 * -1 草稿（用户还没确认，客服不可见） / 0 待处理 / 1 处理中 / 2 已完结 / 3 已关闭。
 * 目前客服端只做两件事：回复（把 0/1 直接推进到 2 已完结）和关闭（把 0/1 推到 3）。
 */
@Service
public class ServiceTicketService {

    private static final Logger log = LoggerFactory.getLogger(ServiceTicketService.class);

    public static final int STATUS_PENDING = 0;
    public static final int STATUS_PROCESSING = 1;
    public static final int STATUS_RESOLVED = 2;
    public static final int STATUS_CLOSED = 3;

    @Autowired
    private ServiceTicketMapper serviceTicketMapper;

    /** 分页查客服工单：永远排除草稿，可按状态过滤，total 是真实总数 */
    public IPage<ServiceTicketVO> listTickets(Integer pageNum, Integer pageSize, Integer status) {
        int num = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int size = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 50);
        int offset = (num - 1) * size;

        Page<ServiceTicketVO> page = new Page<>(num, size);
        page.setRecords(serviceTicketMapper.selectServiceTicketPage(status, offset, size));
        page.setTotal(serviceTicketMapper.countServiceTicket(status));
        return page;
    }

    /** 客服回复工单：0 待处理 / 1 处理中 / 2 已完结（补充回复）→ 落库后状态为 2 已完结 */
    public void reply(Long ticketId, String replyContent) {
        Long staffId = currentStaffUserId();

        UserServiceTicket ticket = serviceTicketMapper.selectById(ticketId);
        if (ticket == null) {
            throw new ServiceException(ResultCode.TICKET_NOT_FOUND.getCode(), "工单不存在");
        }
        Integer status = ticket.getStatus();
        if (status == null || (status != STATUS_PENDING && status != STATUS_PROCESSING && status != STATUS_RESOLVED)) {
            throw new ServiceException(ResultCode.TICKET_STATUS_ERROR.getCode(),
                    status != null && status == -1 ? "该工单还是草稿，用户尚未确认提交" : "该工单已关闭，不能回复");
        }

        ticket.setAdminReply(replyContent.trim());
        ticket.setHandleAdminId(staffId);
        ticket.setReplyTime(LocalDateTime.now());
        ticket.setStatus(STATUS_RESOLVED);
        serviceTicketMapper.updateById(ticket);
        log.info("客服回复工单成功，工单号：{}，客服id：{}", ticketId, staffId);
    }

    /** 客服关闭工单：仅 0 待处理 / 1 处理中 可关，已完结或已关闭的拒绝 */
    public void close(Long ticketId) {
        Long staffId = currentStaffUserId();

        UserServiceTicket ticket = serviceTicketMapper.selectById(ticketId);
        if (ticket == null) {
            throw new ServiceException(ResultCode.TICKET_NOT_FOUND.getCode(), "工单不存在");
        }
        Integer status = ticket.getStatus();
        if (status == null || (status != STATUS_PENDING && status != STATUS_PROCESSING)) {
            throw new ServiceException(ResultCode.TICKET_STATUS_ERROR.getCode(),
                    status != null && status == STATUS_RESOLVED ? "工单已完结，无需关闭" : "该工单当前状态不允许关闭");
        }

        ticket.setStatus(STATUS_CLOSED);
        ticket.setHandleAdminId(staffId);
        serviceTicketMapper.updateById(ticket);
        log.info("客服关闭工单成功，工单号：{}，客服id：{}", ticketId, staffId);
    }

    /**
     * 取当前登录客服的 userId 用于记录 handleAdminId。
     * 角色已由 Controller 的 @PreAuthorize 保证，这里理论上不会拿到空登录态，
     * 兜底抛 401 只是防直接绕过 Controller 调用 Service 的场景。
     */
    private Long currentStaffUserId() {
        LoginUser loginUser = SecurityUtils.getLoginUserOrNull();
        if (loginUser == null) {
            throw new ServiceException(ResultCode.UNAUTHORIZED.getCode(), "请先登录");
        }
        return loginUser.getUserId();
    }
}
