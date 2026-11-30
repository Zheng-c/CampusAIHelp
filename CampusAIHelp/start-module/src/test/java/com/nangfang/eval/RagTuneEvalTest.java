package com.nangfang.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nangfang.commonmodule.dto.RagItemDTO;
import com.nangfang.commonmodule.dto.RagRetrieveDTO;
import com.nangfang.commonmodule.mapper.AdminKnowledgeMapper;
import com.nangfang.commonmodule.mapper.SimilarQuestionMapper;
import com.nangfang.commonmodule.service.AiChatService;
import com.nangfang.commonmodule.service.EmbeddingService;
import com.nangfang.commonmodule.service.RagRetrieveService;
import com.nangfang.startmodule.StartModuleApplication;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.PrintWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 检索层两个补充实验（消融实验的「旋钮」部分，全部不调对话大模型）：
 *
 * 1) multiQueryAblation：多轮短追问，用「裸问题」检索 vs 用「拼接后的检索词」检索，
 *    量化 AiChatService.buildRetrievalQuery 到底值多少分。走线上同一个 retrieve()。
 *
 * 2) thresholdSweep：把 RagRetrieveService 的 0.4 阈值当变量扫一遍，看 recall 和
 *    「不可答题误召回率」怎么此消彼长。这一步直接调两个 Mapper 拿未过滤的原始排名，
 *    打分公式逐行复刻线上（权重 0.7/0.2/0.1、关键词保底 0.3、优先级 /10、setScale(4)），
 *    所以只有 hit_count 不会被写脏（Mapper 不统计）。
 */
@SpringBootTest(classes = StartModuleApplication.class)
public class RagTuneEvalTest {

    private static final int TOP_N = 10;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 与 RagRetrieveService:29-35 保持一致 */
    private static final double WEIGHT_VECTOR = 0.7;
    private static final double WEIGHT_KEYWORD = 0.2;
    private static final double WEIGHT_PRIORITY = 0.1;
    private static final int MAX_PRIORITY = 10;

    @Autowired
    private RagRetrieveService ragRetrieveService;
    @Autowired
    private AiChatService aiChatService;
    @Autowired
    private EmbeddingService embeddingService;
    @Autowired
    private AdminKnowledgeMapper adminKnowledgeMapper;
    @Autowired
    private SimilarQuestionMapper similarQuestionMapper;

    static class Item {
        String id, type, question;
        List<Long> gold = new ArrayList<>();
        List<Message> history = new ArrayList<>();
    }

    static List<Item> loadCases(Path dir) throws Exception {
        List<Item> cases = new ArrayList<>();
        JsonNode root = MAPPER.readTree(dir.resolve("dataset/eval-set.json").toFile());
        for (JsonNode n : root.get("items")) {
            Item c = new Item();
            c.id = n.get("id").asText();
            c.type = n.get("type").asText();
            c.question = n.get("question").asText();
            if (n.has("gold")) n.get("gold").forEach(g -> c.gold.add(g.asLong()));
            if (n.has("history")) {
                for (JsonNode h : n.get("history")) {
                    String content = h.get("content").asText();
                    c.history.add("user".equals(h.get("role").asText())
                            ? new UserMessage(content) : new AssistantMessage(content));
                }
            }
            cases.add(c);
        }
        return cases;
    }

    // ------------------------------------------------------------------
    // 实验 1：多轮检索词拼接 on / off
    // ------------------------------------------------------------------
    @Test
    public void multiQueryAblation() throws Exception {
        Path dir = Paths.get(System.getProperty("eval.dir", "D:/develop/bishe/代码/campus-ai-eval"));
        if (!Files.exists(dir.resolve("dataset/eval-set.json"))) {
            System.out.println("!! 找不到评测集"); return;
        }
        List<Item> multi = new ArrayList<>();
        for (Item c : loadCases(dir)) if ("multi".equals(c.type)) multi.add(c);

        int rawHit1 = 0, catHit1 = 0, rawHit3 = 0, catHit3 = 0;
        System.out.println("\n===== 实验1：短追问检索词拼接 on/off（" + multi.size() + " 题）=====");
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Item c : multi) {
            String concat = aiChatService.buildRetrievalQuery(c.history, c.question);
            boolean actuallyConcatenated = !concat.equals(c.question.trim());

            int r1 = firstRank(retrieve(c.question), c.gold);
            int c1 = firstRank(retrieve(concat), c.gold);
            if (r1 == 1) rawHit1++;
            if (c1 == 1) catHit1++;
            if (r1 >= 1 && r1 <= 3) rawHit3++;
            if (c1 >= 1 && c1 <= 3) catHit3++;

            System.out.printf("%s 拼接=%s 裸问->%s  拼后->%s  「%s」%n",
                    c.id, actuallyConcatenated ? "是" : "否(超12字)",
                    r1 == 0 ? "MISS" : "#" + r1, c1 == 0 ? "MISS" : "#" + c1, c.question);

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.id);
            m.put("question", c.question);
            m.put("concatenated", actuallyConcatenated);
            m.put("concatQuery", concat);
            m.put("rawFirstRank", r1);
            m.put("concatFirstRank", c1);
            rows.add(m);
        }
        int n = multi.size();
        System.out.println("recall@1：裸问题 " + pct(rawHit1, n) + "  vs  拼接后 " + pct(catHit1, n));
        System.out.println("recall@3：裸问题 " + pct(rawHit3, n) + "  vs  拼接后 " + pct(catHit3, n));

        Path results = dir.resolve("results");
        Files.createDirectories(results);
        Path p = results.resolve("multi-query-ablation-"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".json");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("n", n);
        out.put("recallAt1Raw", round4((double) rawHit1 / n));
        out.put("recallAt1Concat", round4((double) catHit1 / n));
        out.put("recallAt3Raw", round4((double) rawHit3 / n));
        out.put("recallAt3Concat", round4((double) catHit3 / n));
        out.put("rows", rows);
        Files.writeString(p, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(out), StandardCharsets.UTF_8);
        System.out.println("明细：" + p.toAbsolutePath());
    }

    private List<RagItemDTO> retrieve(String query) {
        RagRetrieveDTO dto = new RagRetrieveDTO();
        dto.setQueryText(query);
        dto.setTopN(TOP_N);
        return ragRetrieveService.retrieve(dto);
    }

    private static int firstRank(List<RagItemDTO> items, List<Long> gold) {
        for (int i = 0; i < items.size(); i++) {
            if (gold.contains(items.get(i).getKbBaseId())) return i + 1;
        }
        return 0;
    }

    // ------------------------------------------------------------------
    // 实验 2：阈值扫描（0.4 是线上写死的 MIN_SCORE_THRESHOLD）
    // ------------------------------------------------------------------
    @Test
    public void thresholdSweep() throws Exception {
        Path dir = Paths.get(System.getProperty("eval.dir", "D:/develop/bishe/代码/campus-ai-eval"));
        if (!Files.exists(dir.resolve("dataset/eval-set.json"))) {
            System.out.println("!! 找不到评测集"); return;
        }
        List<Item> cases = loadCases(dir);
        double[] thresholds = {0.40, 0.45, 0.50, 0.55, 0.60, 0.65, 0.70};

        // 每题算一次完整排名（不做阈值过滤），后面所有阈值都在这个排名上切
        List<List<RagItemDTO>> rankings = new ArrayList<>();
        for (Item c : cases) {
            String query = aiChatService.buildRetrievalQuery(c.history, c.question);
            rankings.add(rankRaw(query));
        }

        System.out.println("\n===== 实验2：MIN_SCORE_THRESHOLD 扫描（80 题，topN=10）=====");
        System.out.printf("%-8s %-10s %-10s %-10s %-12s %-12s%n",
                "阈值", "recall@1", "recall@3", "漏检率", "不可答误召回", "可答注入均值");

        List<Map<String, Object>> sweep = new ArrayList<>();
        for (double t : thresholds) {
            int r1 = 0, r3 = 0, answerable = 0, missed = 0;
            int unAns = 0, falseHit = 0, injected = 0;
            for (int i = 0; i < cases.size(); i++) {
                Item c = cases.get(i);
                List<RagItemDTO> kept = new ArrayList<>();
                for (RagItemDTO it : rankings.get(i)) {
                    if (it.getFinalScore().doubleValue() >= t && kept.size() < TOP_N) kept.add(it);
                }
                if (c.gold.isEmpty()) {
                    unAns++;
                    if (!kept.isEmpty()) falseHit++;
                } else {
                    answerable++;
                    int rank = firstRank(kept, c.gold);
                    if (rank == 1) r1++;
                    if (rank >= 1 && rank <= 3) r3++;
                    if (rank == 0) missed++;
                    injected += kept.isEmpty() ? 0 : 1;
                }
            }
            System.out.printf("%-8.2f %-10s %-10s %-10s %-12s %-12s%n",
                    t, pct(r1, answerable), pct(r3, answerable), pct(missed, answerable),
                    pct(falseHit, unAns), pct(injected, answerable));

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("threshold", t);
            m.put("recallAt1", round4((double) r1 / answerable));
            m.put("recallAt3", round4((double) r3 / answerable));
            m.put("missRate", round4((double) missed / answerable));
            m.put("unanswerableFalseRetrieval", round4((double) falseHit / unAns));
            m.put("answerableInjectionRate", round4((double) injected / answerable));
            sweep.add(m);
        }

        Path results = dir.resolve("results");
        Files.createDirectories(results);
        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("runAt", ts);
        out.put("note", "打分公式复刻 RagRetrieveService:54-98；阈值只作用在过滤这一步，排名与线上一致");
        out.put("sweep", sweep);
        Path jsonPath = results.resolve("threshold-sweep-" + ts + ".json");
        Files.writeString(jsonPath, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(out), StandardCharsets.UTF_8);

        Path csvPath = results.resolve("threshold-sweep-" + ts + ".csv");
        try (PrintWriter pw = new PrintWriter(Files.newBufferedWriter(csvPath, StandardCharsets.UTF_8))) {
            pw.print('\uFEFF');
            pw.println("threshold,recall@1,recall@3,missRate,unanswerableFalseRetrieval,answerableInjectionRate");
            for (Map<String, Object> m : sweep) {
                pw.printf("%s,%s,%s,%s,%s,%s%n", m.get("threshold"), m.get("recallAt1"), m.get("recallAt3"),
                        m.get("missRate"), m.get("unanswerableFalseRetrieval"), m.get("answerableInjectionRate"));
            }
        }
        System.out.println("明细：" + jsonPath.toAbsolutePath());
        System.out.println("明细：" + csvPath.toAbsolutePath());
    }

    /**
     * 复刻线上打分但不做阈值过滤：向量双路召回 -> 加权 -> 按 kbBaseId 去重取最高 -> 降序。
     * 顺序细节与 RagRetrieveService:82-92 一致（TreeMap 按 id 升序进、再按 finalScore 稳定降序）。
     */
    private List<RagItemDTO> rankRaw(String query) {
        String vec = embeddingService.vectorToString(embeddingService.getEmbedding(query));
        List<RagItemDTO> all = new ArrayList<>();
        all.addAll(adminKnowledgeMapper.vectorSearchBase(vec));
        all.addAll(similarQuestionMapper.vectorSearchSimilar(vec));

        for (RagItemDTO item : all) {
            double vectorScore = item.getVectorScore() == null ? 0 : item.getVectorScore().doubleValue();
            double keywordScore = calcKeywordScore(query, item.getKeywords()).doubleValue();
            double priorityScore = normalizePriority(item.getPriority()).doubleValue();
            double finalScore = WEIGHT_VECTOR * vectorScore + WEIGHT_KEYWORD * keywordScore
                    + WEIGHT_PRIORITY * priorityScore;
            item.setFinalScore(BigDecimal.valueOf(finalScore).setScale(4, RoundingMode.HALF_UP));
            item.setKeywordScore(BigDecimal.valueOf(keywordScore).setScale(4, RoundingMode.HALF_UP));
        }

        Map<Long, RagItemDTO> distinct = new TreeMap<>();
        for (RagItemDTO item : all) {
            RagItemDTO old = distinct.get(item.getKbBaseId());
            if (old == null || item.getFinalScore().compareTo(old.getFinalScore()) > 0) {
                distinct.put(item.getKbBaseId(), item);
            }
        }
        List<RagItemDTO> result = new ArrayList<>(distinct.values());
        result.sort((a, b) -> b.getFinalScore().compareTo(a.getFinalScore()));
        return result;
    }

    /** 复刻 RagRetrieveService:139-153 */
    private static BigDecimal calcKeywordScore(String userQuery, String keywords) {
        if (keywords == null || keywords.isBlank()) return BigDecimal.ZERO;
        String[] arr = keywords.split(",");
        int hit = 0;
        for (String kw : arr) {
            if (userQuery.contains(kw.trim())) hit++;
        }
        double score = hit > 0 ? (0.3 + 0.7 * ((double) hit / arr.length)) : 0.0;
        return BigDecimal.valueOf(score).setScale(4, RoundingMode.HALF_UP);
    }

    /** 复刻 RagRetrieveService:158-163 */
    private static BigDecimal normalizePriority(Integer priority) {
        if (priority == null || priority == 0) priority = 1;
        double v = Math.min(priority, MAX_PRIORITY);
        return BigDecimal.valueOf(v / MAX_PRIORITY).setScale(4, RoundingMode.HALF_UP);
    }

    private static String pct(int a, int b) {
        return b == 0 ? "n/a" : String.format("%.1f%%", 100.0 * a / b);
    }

    private static double round4(double v) {
        return Math.round(v * 10000) / 10000.0;
    }
}
