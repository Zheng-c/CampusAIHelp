package com.nangfang.adminmodule.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.nangfang.adminmodule.dto.*;
import com.nangfang.adminmodule.entity.KnowledgeUpdateForm;
import com.nangfang.adminmodule.vo.AdminKnowledgeDetailVO;
import com.nangfang.commonmodule.dto.UpdateCategoryDTO;
import com.nangfang.commonmodule.vo.CategoryOptionsVO;
import com.nangfang.commonmodule.vo.CategoryVO;

import java.util.List;

public interface AdminKnowledgeService {
    IPage<CategoryVO> categoryPage(CategoryListPageDTO categoryListPageDTO);

    List<CategoryOptionsVO> categoryOptions();

    void addCategory(CategoryDTO categoryDTO);

    void update(UpdateCategoryDTO updateCategoryDTO);

    void delete(Integer id);

    void addKnowledge(AddKnowledgeDTO addKnowledgeDTO);

    IPage KnowledgeList(KnowledgeListDTO knowledgeListDTO);

    AdminKnowledgeDetailVO getAdminDetailById(Long id);

    void updateKnowledge(KnowledgeUpdateForm form);

    void removeKnowledge(Long id);

    void batchRemoveKnowledge(List<Long> ids);

    void changeStatus(Long id, Integer status);

    void reEmbed(Long id);
}
