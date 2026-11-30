package com.nangfang.adminmodule.dto;

/**
 * 【新增】修改一条待审核申请：客服可以改自己提交的内容，管理员可以改任意一条
 * （管理员通常就是在这里把分类、关键词补全后再入库）。
 */
public record KnowledgeApplyUpdateDTO(
        Long knowledgeId,
        String question,
        String answer,
        Long categoryId,
        String keywords
) {
}
