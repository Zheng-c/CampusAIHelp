package com.nangfang.commonmodule.service;

import com.nangfang.commonmodule.dto.RagItemDTO;
import com.nangfang.commonmodule.dto.RagRetrieveDTO;
import com.nangfang.commonmodule.mapper.AdminKnowledgeMapper;
import com.nangfang.commonmodule.mapper.SimilarQuestionMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
public class RagRetrieveService {

    @Autowired
    private EmbeddingService embeddingService;

    @Autowired
    private AdminKnowledgeMapper knowledgeBaseMapper;

    @Autowired
    private SimilarQuestionMapper knowledgeQuestionMapper;

    private static final double WEIGHT_VECTOR = 0.7;
    private static final double WEIGHT_KEYWORD = 0.2;
    private static final double WEIGHT_PRIORITY = 0.1;

    // ⭐ 新增：最低得分阈值，低于此分数的知识将被丢弃，避免给大模型投毒
    private static final double MIN_SCORE_THRESHOLD = 0.4;
    private static final int MAX_PRIORITY = 10;

    public List<RagItemDTO> retrieve(RagRetrieveDTO dto) {
        String query = dto.getQueryText();
        int topN = dto.getTopN() == null ? 5 : dto.getTopN();

        // 1、生成用户query向量，并转为JSON字符串
        float[] queryFloatEmbedding = embeddingService.getEmbedding(query);
        String queryEmbeddingStr = embeddingService.vectorToString(queryFloatEmbedding);

        // 2、向量召回：主知识库 + 相似问法
        List<RagItemDTO> baseVectorList = vectorSearchBase(queryEmbeddingStr);
        List<RagItemDTO> simVectorList = vectorSearchSimilar(queryEmbeddingStr);

        List<RagItemDTO> allVectorList = new ArrayList<>();
        allVectorList.addAll(baseVectorList);
        allVectorList.addAll(simVectorList);

        // 3、计算最终综合得分
        for (RagItemDTO item : allVectorList) {
            // 向量分
            double vectorScore = item.getVectorScore().doubleValue();

            // 关键词分
            BigDecimal keywordScore = calcKeywordScore(query, item.getKeywords());
            item.setKeywordScore(keywordScore);

            // 优先级分
            BigDecimal priorityScore = normalizePriority(item.getPriority());

            // finalScore = 0.7*向量分 + 0.2*关键词分 + 0.1*优先级分
            double finalScore = WEIGHT_VECTOR * vectorScore
                    + WEIGHT_KEYWORD * keywordScore.doubleValue()
                    + WEIGHT_PRIORITY * priorityScore.doubleValue();

//            // ⭐ 完善日志打印，便于排查
//            log.info("======== RAG向量检索调试信息 ========");
//            log.info("用户提问: {}", query);
//            log.info("知识ID: {}, 问题: {}", item.getKbBaseId(), item.getSourceQuestion());
//            log.info("向量分: {}, 关键词分: {}, 优先级分: {}",
//                    vectorScore, keywordScore.doubleValue(), priorityScore.doubleValue());
//            log.info("最终得分: {}", finalScore);

            item.setFinalScore(BigDecimal.valueOf(finalScore).setScale(4, RoundingMode.HALF_UP));
        }

        // 4、去重：按kbBaseId去重，保留得分最高的一条
        Map<Long, RagItemDTO> distinctMap = new TreeMap<>();
        for (RagItemDTO item : allVectorList) {
            if (!distinctMap.containsKey(item.getKbBaseId())
                    || item.getFinalScore().compareTo(distinctMap.get(item.getKbBaseId()).getFinalScore()) > 0) {
                distinctMap.put(item.getKbBaseId(), item);
            }
        }

        // 5、按综合得分降序
        List<RagItemDTO> result = new ArrayList<>(distinctMap.values());
        result.sort((o1, o2) -> o2.getFinalScore().compareTo(o1.getFinalScore()));

        // ⭐ 6、阈值过滤：剔除得分过低的“垃圾数据”
        List<RagItemDTO> filteredList = result.stream()
                .filter(item -> item.getFinalScore().doubleValue() >= MIN_SCORE_THRESHOLD)
                .limit(topN)
                .collect(Collectors.toList());

        // 如果过滤后为空，说明知识库里没有相关知识，直接返回空，不要强行投喂大模型
        log.info("======== RAG最终召回结果 ========");
        log.info("用户提问: {}", query);
        if (filteredList.isEmpty()) {
            log.info("未检索到相关知识，最高得分：{}", result.isEmpty() ? "无" : result.get(0).getFinalScore());
        }else {
            for (int i = 0; i < filteredList.size(); i++) {
                RagItemDTO item = filteredList.get(i);
                log.info("排名[{}] | ID: {} | 问题: {} | 最终得分: {} (向量分: {}, 关键词分: {})",
                        i + 1, item.getKbBaseId(), item.getSourceQuestion(),
                        item.getFinalScore(), item.getVectorScore(), item.getKeywordScore());

//              知识命中后命中次数加一
                try {
                    knowledgeBaseMapper.incHitCount(item.getKbBaseId());
                } catch (Exception e) {
                    // 统计失败不能影响主流程，打个日志即可
                    log.error("更新知识命中次数失败, 知识ID: {}", item.getKbBaseId(), e);
                }
            }
        }

        return filteredList;
    }

    private List<RagItemDTO> vectorSearchBase(String queryEmbedding) {
        return knowledgeBaseMapper.vectorSearchBase(queryEmbedding);
    }

    private List<RagItemDTO> vectorSearchSimilar(String queryEmbedding) {
        return knowledgeQuestionMapper.vectorSearchSimilar(queryEmbedding);
    }

    /**
     * 计算关键词匹配得分
     * ⭐ 优化：如果用户提问很短，分母不宜过大。按“用户提问中包含的关键词数量 / 总关键词数量”可能偏低，
     * 实际业务中建议改为：命中数 / 用户提问分词数量，或者保证最低命中即可加分。
     * 此处保守实现：命中数 / 总关键词数量（你可以根据实际情况调整）
     */
    private BigDecimal calcKeywordScore(String userQuery, String keywords) {
        if (keywords == null || keywords.isBlank()) {
            return BigDecimal.ZERO;
        }
        String[] keywordArr = keywords.split(",");
        int hit = 0;
        for (String kw : keywordArr) {
            if (userQuery.contains(kw.trim())) {
                hit++;
            }
        }
        // 如果命中，给一个最低保底分 0.3，避免因为关键词列表太长导致得分被过度稀释
        double score = hit > 0 ? (0.3 + 0.7 * ((double) hit / keywordArr.length)) : 0.0;
        return BigDecimal.valueOf(score).setScale(4, RoundingMode.HALF_UP);
    }

    /**
     * priority归一化到0~1
     */
    private BigDecimal normalizePriority(Integer priority) {
        if (priority == null || priority == 0) priority = 1; // 默认给 1，避免为 0 时无贡献
        double v = Math.min(priority, MAX_PRIORITY);
        double res = v / MAX_PRIORITY;
        return BigDecimal.valueOf(res).setScale(4, RoundingMode.HALF_UP);
    }

    /**
     * 将召回列表拼接成大模型使用的上下文文本
     */
    public String buildContext(List<RagItemDTO> itemList) {
        if (itemList == null || itemList.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int index = 1;
        for (RagItemDTO dto : itemList) {
            sb.append("【片段").append(index).append("】\n");
            sb.append("问题：").append(dto.getSourceQuestion()).append("\n");
            sb.append("答案：").append(dto.getAnswer()).append("\n\n");
            index++;
        }
        return sb.toString();
    }
}