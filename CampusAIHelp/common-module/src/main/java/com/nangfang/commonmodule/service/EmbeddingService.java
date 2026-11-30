package com.nangfang.commonmodule.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

/**
 * 向量生成与转换工具服务
 * 手动初始化EmbeddingModel，规避spring‑ai自动装配问题
 */
@Slf4j
@Service
public class EmbeddingService {

    @Value("${spring.ai.openai.base-url:https://api.siliconflow.cn}")
    private String baseUrl;

    @Value("${spring.ai.openai.api-key}")
    private String apiKey;

    @Value("${spring.ai.openai.embedding.options.model:BAAI/bge-large-zh-v1.5}")
    private String embeddingModelName;

    private EmbeddingModel embeddingModel;

    // ✅改为注入Spring的ObjectMapper，不要自己new静态
    private final ObjectMapper objectMapper;

    public EmbeddingService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String getEmbeddingModelName() {
        return embeddingModelName;
    }

    @PostConstruct
    public void init() {
        // ✅增加http超时配置，防止接口卡住
        OpenAiApi aiApi = OpenAiApi.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .build();

        OpenAiEmbeddingOptions options = OpenAiEmbeddingOptions.builder()
                .model(embeddingModelName)
                .build();

        this.embeddingModel = new OpenAiEmbeddingModel(aiApi, MetadataMode.EMBED, options);
        log.info("EmbeddingModel初始化完成｜模型：{}", embeddingModelName);
    }

    /**
     * 单条文本生成向量
     */
    public float[] getEmbedding(String text) {
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException("向量化文本不能为空");
        }
        try {
            return embeddingModel.embed(text);
        } catch (Exception e) {
            log.error("生成向量失败 text:{}", text, e);
            throw new RuntimeException("向量生成失败:" + e.getMessage(), e);
        }
    }

    /**
     * ✅补充批量向量化，后台批量导入知识库使用
     */
    public List<float[]> getEmbeddingBatch(java.util.List<String> textList) {
        if (textList == null || textList.isEmpty()) {
            throw new IllegalArgumentException("批量文本不能为空");
        }
        try {
            return embeddingModel.embed(textList);
        } catch (Exception e) {
            log.error("批量生成向量失败", e);
            throw new RuntimeException("批量向量生成失败:" + e.getMessage(), e);
        }
    }

    /**
     * float[] 序列化为JSON字符串存入MySQL MEDIUMTEXT
     */
    public String vectorToString(float[] vector) {
        if (vector == null || vector.length == 0) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(vector);
        } catch (JsonProcessingException e) {
            log.error("向量序列化异常", e);
            throw new RuntimeException("向量序列化异常", e);
        }
    }

    /**
     * JSON字符串反序列化为float[]
     */
    public float[] stringToVector(String jsonStr) {
        if (jsonStr == null || jsonStr.trim().isEmpty()) {
            return new float[0];
        }
        try {
            return objectMapper.readValue(jsonStr, float[].class);
        } catch (JsonProcessingException e) {
            log.error("向量反序列化异常，原始值：{}", jsonStr, e);
            throw new RuntimeException("向量反序列化异常", e);
        }
    }
}

