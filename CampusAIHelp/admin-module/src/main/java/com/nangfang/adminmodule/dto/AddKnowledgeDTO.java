package com.nangfang.adminmodule.dto;

public record AddKnowledgeDTO(
    String question,
    String answer,
    Long categoryId,
    String keywords,
    Integer priority,
    Integer status
) {
}
