package com.nangfang.adminmodule.dto;

/**
 * 【新增】管理员审核通过（入库）时的入参：此时才把分类、关键词、优先级补齐。
 */
public record KnowledgeApplyAcceptDTO(
        Long knowledgeId,
        Long categoryId,
        String keywords,
        Integer priority
) {
}
