package com.nangfang.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nangfang.commonmodule.dto.RagItemDTO;
import com.nangfang.commonmodule.dto.RagRetrieveDTO;
import com.nangfang.commonmodule.service.AiChatService;
import com.nangfang.commonmodule.service.RagRetrieveService;
import com.nangfang.startmodule.StartModuleApplication;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.PrintWriter;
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

/**
 * RAG 检索层离线评测（消融实验第一步：只调 embedding + pgvector，不调对话大模型）。
 *
 * 新增文件，不改动任何业务代码；检索调的是线上同一个 RagRetrieveService.retrieve()，
 * 因此指标与线上行为严格一致（同一份 0.7/0.2/0.1 加权、同一个 0.4 阈值、同 topN=10）。
 *
 * 运行：
 *   cd CampusAIHelp
 *   JAVA_HOME=D:/develop/jdk mvn -pl start-module -am test -Dtest=RagEvalTest -DfailIfNoTests=false
 * 评测集目录用 -Deval.dir 指定，默认 D:/develop/bishe/代码/campus-ai-eval。
 *
 * 副作用提醒：retrieve() 命中会自增 sys_knowledge_base.hit_count（业务统计，本评测不改它），
 * 跑完可用 campus-ai-eval/tools/RestoreHitCount.java 按跑前快照还原。
 */
@SpringBootTest(classes = StartModuleApplication.class)
public class RagEvalTest {

    /** 线上两个调用方都传 10（UserChatServiceImpl:129 同步、:234 流式），评测保持同值。 */
    private static final int TOP_N = 10;

    @Autowired
    private RagRetrieveService ragRetrieveService;

    @Autowired
    private AiChatService aiChatService;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    static class EvalCase {
        String id;
        String type;
        String category;
        String question;
        List<Long> gold = new ArrayList<>();
        List<Message> history = new ArrayList<>();
    }

    static class Row {
        String id, type, category, question, retrievalQuery;
        List<Long> gold = new ArrayList<>();
        List<Long> rankIds = new ArrayList<>();
        List<Double> rankScores = new ArrayList<>();
        int firstRank = 0;
        int recall1 = -1, recall3 = -1, recall5 = -1, recall10 = -1;
        double rr = 0.0;
        double topScore = 0.0;
        boolean skippedByHeuristic = false;
    }

    @Test
    public void evaluateRetrieval() throws Exception {
        Path dir = Paths.get(System.getProperty("eval.dir", "D:/develop/bishe/代码/campus-ai-eval"));
        Path evalSet = dir.resolve("dataset/eval-set.json");
        if (!Files.exists(evalSet)) {
            System.out.println("!! 找不到评测集：" + evalSet.toAbsolutePath());
            return;
        }

        JsonNode root = MAPPER.readTree(evalSet.toFile());
        List<EvalCase> cases = new ArrayList<>();
        for (JsonNode n : root.get("items")) {
            EvalCase c = new EvalCase();
            c.id = n.get("id").asText();
            c.type = n.get("type").asText();
            c.category = n.has("category") ? n.get("category").asText() : "";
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
        System.out.println("\n===== RAG 检索层评测开始：" + cases.size() + " 题, topN=" + TOP_N + " =====");

        List<Row> rows = new ArrayList<>();
        long begin = System.currentTimeMillis();
        for (EvalCase c : cases) {
            Row r = new Row();
            r.id = c.id;
            r.type = c.type;
            r.category = c.category;
            r.question = c.question;
            r.gold = c.gold;

            // 复刻线上流式链路：本轮问题先过 buildRetrievalQuery（短追问会拼上上一句用户问题）
            r.retrievalQuery = aiChatService.buildRetrievalQuery(c.history, c.question);
            r.skippedByHeuristic = aiChatService.shouldSkipKnowledge(c.history, c.question);

            RagRetrieveDTO dto = new RagRetrieveDTO();
            dto.setQueryText(r.retrievalQuery);
            dto.setTopN(TOP_N);
            // 向量化接口偶发 400（同串两次调用一次成功一次失败，服务端抖动），带重试防单条失败中断整批
            List<RagItemDTO> hits;
            try {
                hits = retrieveWithRetry(dto);
            } catch (RuntimeException e) {
                System.out.println("!! " + c.id + " 检索重试后仍失败：" + e.getMessage() + "，该题记为 MISS");
                rows.add(r);
                continue;
            }
            for (RagItemDTO it : hits) {
                r.rankIds.add(it.getKbBaseId());
                r.rankScores.add(it.getFinalScore() == null ? 0 : it.getFinalScore().doubleValue());
            }
            if (!r.rankScores.isEmpty()) r.topScore = r.rankScores.get(0);

            for (int i = 0; i < r.rankIds.size(); i++) {
                if (c.gold.contains(r.rankIds.get(i))) {
                    r.firstRank = i + 1;
                    break;
                }
            }
            r.recall1 = containsWithin(r.rankIds, c.gold, 1);
            r.recall3 = containsWithin(r.rankIds, c.gold, 3);
            r.recall5 = containsWithin(r.rankIds, c.gold, 5);
            r.recall10 = containsWithin(r.rankIds, c.gold, 10);
            r.rr = r.firstRank == 0 ? 0 : 1.0 / r.firstRank;
            rows.add(r);

            System.out.printf("%s[%s] gold=%s -> %s top=%s%n",
                    r.id, r.type, c.gold,
                    r.firstRank == 0 ? "MISS     " : ("#" + r.firstRank + "        ").substring(0, 9),
                    String.format("%.3f", r.topScore));
        }
        long costMs = System.currentTimeMillis() - begin;

        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        writeOutputs(dir, ts, rows, costMs);
        printSummary(rows, costMs);
    }

    /** 向量化接口偶发 400（服务端抖动，实测同串两次调用一次成功一次失败），退避 1s/4s/9s 共试 4 次 */
    private List<RagItemDTO> retrieveWithRetry(RagRetrieveDTO dto) {
        RuntimeException last = null;
        for (int attempt = 1; attempt <= 4; attempt++) {
            try {
                return ragRetrieveService.retrieve(dto);
            } catch (RuntimeException e) {
                last = e;
                System.out.println("  ! 检索第 " + attempt + " 次失败: "
                        + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
                if (attempt == 4) break;
                try { Thread.sleep(1000L * attempt * attempt); }
                catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
            }
        }
        throw last;
    }

    private static int containsWithin(List<Long> rankIds, List<Long> gold, int k) {
        if (gold.isEmpty()) return -1;
        for (int i = 0; i < Math.min(k, rankIds.size()); i++) {
            if (gold.contains(rankIds.get(i))) return 1;
        }
        return 0;
    }

    /** 一行 = 一个分组的指标。可答题算召回，不可答题算误召回。 */
    static Map<String, Object> groupMetrics(List<Row> rows) {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Row> answerable = new ArrayList<>();
        List<Row> unanswerable = new ArrayList<>();
        for (Row r : rows) {
            if (r.gold.isEmpty()) unanswerable.add(r); else answerable.add(r);
        }
        m.put("题数", rows.size());
        m.put("可答题数", answerable.size());
        m.put("不可答题数", unanswerable.size());
        m.put("recall@1", pct(answerable, 1));
        m.put("recall@3", pct(answerable, 3));
        m.put("recall@5", pct(answerable, 5));
        m.put("recall@10", pct(answerable, 10));
        m.put("MRR", round4(avg(answerable.stream().map(r -> r.rr).toList())));
        m.put("完全漏检率", round4(1 - pct(answerable, 10)));
        m.put("不可答题误召回率", round4(rate(unanswerable, r -> !r.rankIds.isEmpty())));
        m.put("不可答题平均分", round4(avg(unanswerable.stream().map(r -> r.topScore).toList())));
        m.put("可答题平均分", round4(avg(answerable.stream().map(r -> r.topScore).toList())));
        return m;
    }

    private static Map<String, Object> summarize(List<Row> rows) {
        Map<String, Object> all = groupMetrics(rows);
        Map<String, Object> byType = new LinkedHashMap<>();
        for (String type : List.of("hit", "unhit", "multi", "combo")) {
            List<Row> sub = new ArrayList<>();
            for (Row r : rows) if (type.equals(r.type)) sub.add(r);
            if (!sub.isEmpty()) byType.put(type, groupMetrics(sub));
        }
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("ALL", all);
        s.put("byType", byType);
        return s;
    }

    private static double pct(List<Row> rows, int k) {
        if (rows.isEmpty()) return -1;
        int hit = 0, n = 0;
        for (Row r : rows) {
            int v = switch (k) {
                case 1 -> r.recall1;
                case 3 -> r.recall3;
                case 5 -> r.recall5;
                default -> r.recall10;
            };
            if (v < 0) continue;
            n++;
            hit += v;
        }
        return n == 0 ? -1 : round4((double) hit / n);
    }

    private static double rate(List<Row> rows, java.util.function.Predicate<Row> p) {
        if (rows.isEmpty()) return -1;
        int c = 0;
        for (Row r : rows) if (p.test(r)) c++;
        return round4((double) c / rows.size());
    }

    private static double avg(List<Double> xs) {
        if (xs.isEmpty()) return 0;
        double s = 0;
        for (double x : xs) s += x;
        return s / xs.size();
    }

    private static double round4(double v) {
        return Math.round(v * 10000) / 10000.0;
    }

    private void writeOutputs(Path dir, String ts, List<Row> rows, long costMs) throws Exception {
        Path results = dir.resolve("results");
        Files.createDirectories(results);

        List<Map<String, Object>> detail = new ArrayList<>();
        for (Row r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.id);
            m.put("type", r.type);
            m.put("category", r.category);
            m.put("question", r.question);
            m.put("retrievalQuery", r.retrievalQuery);
            m.put("skippedByHeuristic", r.skippedByHeuristic);
            m.put("gold", r.gold);
            m.put("rankIds", r.rankIds);
            m.put("rankScores", r.rankScores);
            m.put("firstRank", r.firstRank);
            m.put("topScore", r.topScore);
            m.put("recall1", r.recall1);
            m.put("recall3", r.recall3);
            m.put("recall5", r.recall5);
            m.put("recall10", r.recall10);
            m.put("rr", r.rr);
            detail.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("runAt", ts);
        out.put("topN", TOP_N);
        out.put("minScoreThreshold", 0.4);
        out.put("embeddingModel", "BAAI/bge-large-zh-v1.5");
        out.put("costMs", costMs);
        out.put("summary", summarize(rows));
        out.put("rows", detail);
        Path jsonPath = results.resolve("retrieval-" + ts + ".json");
        Files.writeString(jsonPath, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(out), StandardCharsets.UTF_8);

        Path csvPath = results.resolve("retrieval-" + ts + ".csv");
        try (PrintWriter pw = new PrintWriter(Files.newBufferedWriter(csvPath, StandardCharsets.UTF_8))) {
            pw.print('\uFEFF');   // Excel 打开不乱码
            pw.println("id,type,category,gold,question,retrievalQuery,firstRank,topScore,rankIds,rankScores");
            for (Row r : rows) {
                pw.printf("%s,%s,%s,%s,\"%s\",\"%s\",%d,%.4f,%s,%s%n",
                        r.id, r.type, r.category, join(r.gold),
                        r.question.replace("\"", "'"), r.retrievalQuery.replace("\"", "'"),
                        r.firstRank, r.topScore, join(r.rankIds), joinScores(r.rankScores));
            }
        }
        System.out.println("明细已写出：" + jsonPath.toAbsolutePath());
        System.out.println("明细已写出：" + csvPath.toAbsolutePath());
    }

    private static String join(List<Long> xs) {
        StringBuilder sb = new StringBuilder();
        for (Object x : xs) {
            if (sb.length() > 0) sb.append('|');
            sb.append(x);
        }
        return sb.toString();
    }

    private static String joinScores(List<Double> xs) {
        StringBuilder sb = new StringBuilder();
        for (Double x : xs) {
            if (sb.length() > 0) sb.append('|');
            sb.append(String.format("%.3f", x));
        }
        return sb.toString();
    }

    private void printSummary(List<Row> rows, long costMs) {
        Map<String, Object> s = summarize(rows);
        System.out.println("\n================ 检索层指标（耗时 " + costMs + " ms）================");
        System.out.println("[全部] " + s.get("ALL"));
        @SuppressWarnings("unchecked")
        Map<String, Map<String, Object>> byType = (Map<String, Map<String, Object>>) s.get("byType");
        byType.forEach((type, m) -> System.out.println("[" + type + "] " + m));

        System.out.println("\n---- 未命中明细（可答题却没召回到 gold）----");
        for (Row r : rows) {
            if (!r.gold.isEmpty() && r.firstRank == 0) {
                System.out.printf("  %s [%s] 「%s」 检索词=「%s」 召回=%s 最高分=%.3f%n",
                        r.id, r.type, r.question, r.retrievalQuery, r.rankIds, r.topScore);
            }
        }
        System.out.println("---- 不可答题被误召回（本不该注入知识）----");
        for (Row r : rows) {
            if (r.gold.isEmpty() && !r.rankIds.isEmpty()) {
                System.out.printf("  %s [%s] 「%s」 -> 误召回 %s 最高分=%.3f%n",
                        r.id, r.type, r.question, r.rankIds, r.topScore);
            }
        }
        System.out.println("=====================================================");
    }
}
