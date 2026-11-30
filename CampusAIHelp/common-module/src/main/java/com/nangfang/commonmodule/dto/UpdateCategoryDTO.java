package com.nangfang.commonmodule.dto;

public record UpdateCategoryDTO(
        Integer id,
        String name,
        Integer sort,
        Integer status
) {
}
