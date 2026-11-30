package com.nangfang.adminmodule.dto;

/**
 * 【新增】客服处理完工单后，把「这个学生问的问题 + 我给出的答案」提交进知识库的申请入参。
 *
 * 只收 question / answer：分类、关键词、优先级都留给管理员在审批时补全，
 * 所以不用为这个功能新建申请表——待审核条目直接以 status=2 落在 sys_knowledge_base。
 */
public record KnowledgeApplyAddDTO(
        Long ticketId,
        String question,
        String answer
) {
}
