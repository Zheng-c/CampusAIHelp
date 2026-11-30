package com.nangfang.commonmodule.dto;

import lombok.Data;

/**
 * RAG检索入参DTO
 */
@Data
public class RagRetrieveDTO {
    /**
     * 用户提问
     */
    private String queryText;
    /**
     * 返回topN条数
     */
    private Integer topN;
}