package com.nangfang.commonmodule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.nangfang.commonmodule.dto.RagItemDTO;
import com.nangfang.commonmodule.entity.Knowledge;
import com.nangfang.commonmodule.vo.KnowledgeVO;
import org.apache.ibatis.annotations.Mapper;
import org.springframework.data.repository.query.Param;

import java.util.List;


@Mapper
public interface AdminKnowledgeMapper extends BaseMapper<Knowledge> {
    IPage<KnowledgeVO> selectKnowledgeList(Page page, Long categoryId, String keyword, Integer status, Integer embedStatus);

//    List<RagItemDTO> vectorSearchBase(@Param("embedding") double[] embedding);
    List<RagItemDTO> vectorSearchBase(String embedding);

    void incHitCount(@Param("id") Long id);
}
