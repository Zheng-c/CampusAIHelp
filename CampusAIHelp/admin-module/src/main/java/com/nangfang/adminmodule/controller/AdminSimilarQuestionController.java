package com.nangfang.adminmodule.controller;

import com.nangfang.adminmodule.entity.SimilarQuestionAddForm;
import com.nangfang.adminmodule.entity.SimilarQuestionUpdateForm;
import com.nangfang.adminmodule.service.AdminSimilarQuestionService;
import com.nangfang.commonmodule.result.Result;
import jakarta.annotation.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/system/admin/knowledge/similar")
public class AdminSimilarQuestionController {

    @Resource
    private AdminSimilarQuestionService adminSimilarQuestionService;

    /**
     * 接口14：新增相似问法
     */
    @PostMapping("/add")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> addSimilar(@RequestBody SimilarQuestionAddForm form) {
        adminSimilarQuestionService.addSimilar(form);
        return Result.successMsg("相似问法新增成功");
    }

    /**
     * 接口15：编辑相似问法
     */
    @PutMapping("/update")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> updateSimilar(@RequestBody SimilarQuestionUpdateForm form) {
        adminSimilarQuestionService.updateSimilar(form);
        return Result.successMsg("相似问法更新成功");
    }

    /**
     * 接口16：删除相似问法
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> deleteSimilar(@PathVariable Long id) {
        adminSimilarQuestionService.deleteSimilar(id);
        return Result.successMsg("相似问法删除成功");
    }
}
