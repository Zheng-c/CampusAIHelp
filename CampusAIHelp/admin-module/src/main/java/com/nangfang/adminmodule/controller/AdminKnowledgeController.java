package com.nangfang.adminmodule.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.nangfang.adminmodule.dto.*;
import com.nangfang.adminmodule.entity.KnowledgeBatchDelForm;
import com.nangfang.adminmodule.entity.KnowledgeUpdateForm;
import com.nangfang.adminmodule.service.AdminKnowledgeService;
import com.nangfang.adminmodule.vo.AdminKnowledgeDetailVO;
import com.nangfang.commonmodule.dto.UpdateCategoryDTO;
import com.nangfang.commonmodule.vo.CategoryOptionsVO;
import com.nangfang.commonmodule.vo.CategoryVO;
import com.nangfang.commonmodule.result.Result;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/system/admin/knowledge")
public class AdminKnowledgeController {

    private AdminKnowledgeService adminKnowledgeService;

    public AdminKnowledgeController(AdminKnowledgeService adminKnowledgeService) {
        this.adminKnowledgeService = adminKnowledgeService;
    }

    @GetMapping("/category/list")
    @PreAuthorize("hasRole('ADMIN')")
    public Result categoryList(CategoryListPageDTO categoryListPageDTO){
        IPage<CategoryVO> page = adminKnowledgeService.categoryPage(categoryListPageDTO);
        return Result.success(page);
    }

//  只返回已启用的分类
    @GetMapping("/category/options")
    @PreAuthorize("hasRole('ADMIN')")
    public Result categoryOptions(){
        List<CategoryOptionsVO> categoryList= adminKnowledgeService.categoryOptions();
        return Result.success(categoryList);
    }

    @PostMapping("/category/add")
    @PreAuthorize("hasRole('ADMIN')")
    public Result addCategory(@RequestBody CategoryDTO categoryDTO){
        adminKnowledgeService.addCategory(categoryDTO);
        return Result.successMsg("新增分类成功");
    }

    @PutMapping("/category/update")
    @PreAuthorize("hasRole('ADMIN')")
    public Result updateCategory(@RequestBody UpdateCategoryDTO updateCategoryDTO){
        adminKnowledgeService.update(updateCategoryDTO);
        return Result.successMsg("更新分类成功");
    }

    @DeleteMapping("/delete/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Result deleteCategory(@PathVariable Integer id){
        adminKnowledgeService.delete(id);
        return Result.successMsg("删除分类成功");
    }

    @PostMapping("/add")
    @PreAuthorize("hasRole('ADMIN')")
    public Result addKnowledge(@RequestBody AddKnowledgeDTO addKnowledgeDTO){
        adminKnowledgeService.addKnowledge(addKnowledgeDTO);
        return Result.successMsg("知识库保存成功");
    }

    @GetMapping("/list")
    @PreAuthorize("hasRole('ADMIN')")
    public Result KnowledgeList(KnowledgeListDTO knowledgeListDTO){
        IPage page = adminKnowledgeService.KnowledgeList(knowledgeListDTO);
        return Result.success(page);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<AdminKnowledgeDetailVO> getDetail(@PathVariable Long id){
        AdminKnowledgeDetailVO vo = adminKnowledgeService.getAdminDetailById(id);
        return Result.success(vo);
    }

    @PutMapping("/update")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> update(@RequestBody KnowledgeUpdateForm form){
        adminKnowledgeService.updateKnowledge(form);
        return Result.successMsg("更新知识库成功");
    }


    /**
     * 接口10：单条删除知识库【ADMIN】
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> deleteSingle(@PathVariable Long id){
        adminKnowledgeService.removeKnowledge(id);
        return Result.successMsg("删除知识库成功");
    }

    /**
     * 接口11：批量删除知识库【ADMIN】
     */
    @DeleteMapping("/batch")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> deleteBatch(@RequestBody KnowledgeBatchDelForm form){
        adminKnowledgeService.batchRemoveKnowledge(form.getIds());
        return Result.successMsg("批量删除成功");
    }

    @PutMapping("/status/{id}/{status}")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> changeStatus(@PathVariable Long id, @PathVariable Integer status){
        adminKnowledgeService.changeStatus(id, status);
        return Result.successMsg("状态修改成功");
    }


    @PutMapping("/reEmbed/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> reEmbed(@PathVariable Long id){
        adminKnowledgeService.reEmbed(id);
        return Result.successMsg("重新向量化执行完成");
    }
}
