package com.nangfang.adminmodule.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.nangfang.adminmodule.dto.KnowledgeApplyAcceptDTO;
import com.nangfang.adminmodule.dto.KnowledgeApplyRejectDTO;
import com.nangfang.adminmodule.dto.KnowledgeApplyUpdateDTO;
import com.nangfang.adminmodule.service.KnowledgeApplyService;
import com.nangfang.adminmodule.vo.KnowledgeApplyVO;
import com.nangfang.commonmodule.result.Result;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 【新增】管理员端：处理客服提交的知识入库申请（修改 / 入库 / 驳回）。
 *
 * 类级 @PreAuthorize("hasRole('ADMIN')")：人工客服和普通学生都进不来，
 * 被拦下时由 AuthorizationExceptionAdvice 统一转成 Result(403)。
 * 入库这一步会真正调用嵌入模型生成向量并把主表状态置为启用，条目随即参与 RAG 召回。
 */
@RestController
@RequestMapping("/api/system/admin/knowledge-apply")
@PreAuthorize("hasRole('ADMIN')")
public class AdminKnowledgeApplyController {

    @Autowired
    private KnowledgeApplyService knowledgeApplyService;

    /**
     * 申请列表：state 不传 = 全部；0 待审核 / 1 已入库 / 2 已驳回。
     * 管理员不传 applyUserId，所以看到的是全部客服提交的申请。
     */
    @GetMapping("/list")
    public Result<IPage<KnowledgeApplyVO>> list(@RequestParam(defaultValue = "1") Integer pageNum,
                                               @RequestParam(defaultValue = "10") Integer pageSize,
                                               @RequestParam(required = false) Integer state,
                                               @RequestParam(required = false) String keyword) {
        return Result.success(knowledgeApplyService.list(state, keyword, null, pageNum, pageSize));
    }

    /** 修改：补全分类、关键词，或者把客服写的问答改得更像标准知识 */
    @PutMapping("/update")
    public Result<Void> update(@RequestBody KnowledgeApplyUpdateDTO dto) {
        knowledgeApplyService.updateDraft(dto);
        return Result.successMsg("修改成功");
    }

    /** 入库：分类必填 → 生成向量 → status 置 1，条目正式生效 */
    @PostMapping("/accept")
    public Result<Void> accept(@RequestBody KnowledgeApplyAcceptDTO dto) {
        knowledgeApplyService.accept(dto);
        return Result.successMsg("已通过并入库");
    }

    /** 驳回：条目落回停用状态，理由回传给客服 */
    @PostMapping("/reject")
    public Result<Void> reject(@RequestBody KnowledgeApplyRejectDTO dto) {
        knowledgeApplyService.reject(dto);
        return Result.successMsg("已驳回");
    }
}
