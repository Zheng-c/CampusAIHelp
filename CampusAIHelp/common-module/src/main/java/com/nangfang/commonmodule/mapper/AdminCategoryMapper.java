package com.nangfang.commonmodule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.nangfang.commonmodule.dto.UpdateCategoryDTO;
import com.nangfang.commonmodule.entity.Category;
import com.nangfang.commonmodule.vo.CategoryOptionsVO;
import com.nangfang.commonmodule.vo.CategoryVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;


import java.util.List;

@Mapper
public interface AdminCategoryMapper extends BaseMapper<Category> {
    IPage<CategoryVO> selectCategoryPage(Page<CategoryVO> page, Integer status);

    @Select("select id,name from sys_knowledge_category where status = 1")
    List<CategoryOptionsVO> selectCategoryByStatus();

    void updateByCId(UpdateCategoryDTO updateCategoryDTO);

    @Select("select id, name, parent_id, sort, status, create_time, update_time from sys_knowledge_category where name = #{name}")
    Category selectByName(String name);
}
