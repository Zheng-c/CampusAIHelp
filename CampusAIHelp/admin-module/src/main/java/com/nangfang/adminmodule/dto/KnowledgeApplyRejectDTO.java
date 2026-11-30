package com.nangfang.adminmodule.dto;

/**
 * 【新增】驳回一条申请：理由必填，会原样展示给提交的客服，让他知道该怎么改。
 */
public record KnowledgeApplyRejectDTO(
        Long knowledgeId,
        String reason
) {
}
