package com.nangfang.adminmodule.dto;

public record KnowledgeListDTO(
        Integer pageNum,
        Integer pageSize,
        String keyword,
        Long categoryId,
        Integer status,
        Integer embedStatus
) {
}
