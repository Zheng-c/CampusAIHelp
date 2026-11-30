package com.nangfang.commonmodule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.nangfang.commonmodule.dto.RagItemDTO;
import com.nangfang.commonmodule.entity.SimilarQuestion;
import org.apache.ibatis.annotations.Mapper;
import org.springframework.data.repository.query.Param;

import java.util.List;

@Mapper
public interface SimilarQuestionMapper extends BaseMapper<SimilarQuestion> {
//    List<RagItemDTO> vectorSearchSimilar(@Param("embedding") double[] embedding);
    List<RagItemDTO> vectorSearchSimilar(String embedding);
}
