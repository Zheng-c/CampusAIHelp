package com.nangfang.adminmodule.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.nangfang.adminmodule.dto.KnowledgeApplyAddDTO;
import com.nangfang.adminmodule.dto.KnowledgeApplyUpdateDTO;
import com.nangfang.adminmodule.service.KnowledgeApplyService;
import com.nangfang.adminmodule.vo.KnowledgeApplyVO;
import com.nangfang.commonmodule.exception.ServiceException;
import com.nangfang.commonmodule.result.Result;
import com.nangfang.commonmodule.result.ResultCode;
import com.nangfang.commonmodule.security.LoginUser;
import com.nangfang.commonmodule.utils.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 【新增】客服端：把处理完的工单沉淀成知识入库申请。
 *
 * 门禁与 ServiceTicketController 一致：类级 @PreAuthorize 只放行 ADMIN / CUSTOMER，
 * 普通学生账号在进入方法前被 Spring Security 拦下，由 AuthorizationExceptionAdvice 转成 403。
 * 客服之间还有一层数据隔离：只能看、只能改自己提交的申请（见 my-list / update）。
 */
@RestController
@RequestMapping("/api/service/knowledge-apply")
@PreAuthorize("hasAnyRole('ADMIN', 'CUSTOMER')")
public class ServiceKnowledgeApplyController {

    @Autowired
    private KnowledgeApplyService knowledgeApplyService;

    /** 提交申请：来源工单必须已完结/已关闭，内容由客服整理 */
    @PostMapping("/submit")
    public Result<Long> submit(@RequestBody KnowledgeApplyAddDTO dto) {
        return Result.success(knowledgeApplyService.submit(dto));
    }

    /** 改自己提交的待审核内容；别人的申请改不了 */
    @PutMapping("/update")
    public Result<Void> update(@RequestBody KnowledgeApplyUpdateDTO dto) {
        // 归属校验在 Service 里做：客服只能改自己提交的，管理员可以改任意一条
        knowledgeApplyService.updateDraft(dto);
        return Result.successMsg("修改成功");
    }

    /**
     * 我提交的申请：state 不传 = 全部；0 待审核 / 1 已入库 / 2 已驳回。
     * 客服端不需要看到同事提交的申请，所以这里强制按当前登录人过滤。
     */
    @GetMapping("/my-list")
    public Result<IPage<KnowledgeApplyVO>> myList(@RequestParam(defaultValue = "1") Integer pageNum,
                                                  @RequestParam(defaultValue = "10") Integer pageSize,
                                                  @RequestParam(required = false) Integer state,
                                                  @RequestParam(required = false) String keyword) {
        LoginUser staff = SecurityUtils.getLoginUserOrNull();
        if (staff == null) {
            throw new ServiceException(ResultCode.UNAUTHORIZED.getCode(), "请先登录");
        }
        return Result.success(knowledgeApplyService.list(state, keyword, staff.getUserId(), pageNum, pageSize));
    }
}
