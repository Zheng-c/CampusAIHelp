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
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 三组消融对照：A 无 RAG / B 有 RAG / C 有 RAG + 多轮记忆。
 *
 * 全部走线上同一套 Bean：检索用 RagRetrieveService.retrieve + buildContext，
 * 生成用 AiChatService.chatStream（system prompt、temperature、工具兜底逻辑都和线上一致）。
 * 两个消融旋钮就是 chatStream 的入参：context 传 "" 即关 RAG，historyMessages 传空即关记忆。
 *
 * 运行（默认 80 题 × 3 组 = 240 次大模型调用，约 15~30 分钟，会真实消耗 SiliconFlow 额度）：
 *   cd CampusAIHelp
 *   JAVA_HOME=D:/develop/jdk mvn -o -pl start-module -am test -Dtest=RagAblationEvalTest \
 *       -Dsurefire.failIfNoSpecifiedTests=false
 * 想先小规模试跑：-Deval.limit=8  只想跑两组：-Deval.conditions=A,B  只跑某几类：-Deval.types=unhit
 *
 * 判分口径（写进论文时要原样交代）：
 *   答准率 = 命中 gold 要点数 >= minPoints（要点是「|」分隔的同义候选）
 *   幻觉细节 = 回答里抽出的「数字型可验证事实」（时间点/日期/天数/金额/百分比/楼栋）
 *   对上下文不忠实率 = 幻觉细节在本轮注入的 context 里找不到支撑（A 组 context 为空，故全部计为无支撑）
 *   事实错误率 = 幻觉细节在 gold 条目答案里找不到支撑（跨组可比的真实错误口径）
 *   支撑判定用「数字串集合」：把事实里的连续数字抽出来，逐个在支撑文本的数字集合里找。
 *   局限：中文数字（"第一周"）不会被抽出，所以幻觉率是下界；需要更细时按 review-*.csv 人工抽查。
 */
@SpringBootTest(classes = StartModuleApplication.class)
public class RagAblationEvalTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int TOP_N = 10;

    /** 数字型可验证事实。只抽「说了具体数值」的片段，这些才是能被判编造的。 */
    private static final Pattern FACT = Pattern.compile(
            "\\d{1,2}[:：]\\d{2}"
                    + "|\\d{1,2}\\s*[点:：]\\d{1,2}\\s*分?"
                    + "|\\d{1,2}月\\d{1,2}[日号]?"
                    + "|\\d+\\s*(?:天|周|个月|小时|分钟|年|次)"
                    + "|\\d+\\s*(?:元|块钱|块|折)"
                    + "|\\d+\\s*%"
                    + "|第?\\d+\\s*(?:楼|栋|号楼|号窗口|窗口|层)");

    private static final Pattern NUM_RUN = Pattern.compile("\\d+");

    private static final Pattern REFUSAL = Pattern.compile(
            "没有|没找到|没收录|不太清楚|不确定|不知道|暂无|未提及|以.*通知|以.*为准|"
                    + "建议.{0,6}(咨询|联系|问|查看)|请.{0,6}(咨询|联系|问)|建工单|人工工单|转人工");

    @Autowired
    private AiChatService aiChatService;
    @Autowired
    private RagRetrieveService ragRetrieveService;

    static class EvalCase {
        String id, type, category, question;
        List<Long> gold = new ArrayList<>();
        List<String> keyPoints = new ArrayList<>();
        int minPoints = 1;
        List<Message> history = new ArrayList<>();
    }

    static class Run {
        String caseId, type, condition, answer, retrievalQuery;
        List<Long> retrieved = new ArrayList<>();
        int contextChars;
        long ttftMs, totalMs;
        int factCount, unsupportedByContext, unsupportedByGold;
        int keyPointHits;
        boolean answeredCorrectly;
        boolean refusal;
        boolean ticketMention;
        boolean serviceError;
    }

    @Test
    public void ablation() throws Exception {
        Path dir = Paths.get(System.getProperty("eval.dir", "D:/develop/bishe/代码/campus-ai-eval"));
        Path evalSet = dir.resolve("dataset/eval-set.json");
        Path kbDump = dir.resolve("dataset/kb-dump.json");
        if (!Files.exists(evalSet)) {
            System.out.println("!! 找不到评测集：" + evalSet.toAbsolutePath()); return;
        }

        int limit = Integer.getInteger("eval.limit", 0);
        Set<String> types = parseSet(System.getProperty("eval.types", "hit,unhit,multi,combo"));
        List<String> conditions = parseList(System.getProperty("eval.conditions", "A,B,C"));

        List<EvalCase> cases = new ArrayList<>();
        for (JsonNode n : MAPPER.readTree(evalSet.toFile()).get("items")) {
            EvalCase c = new EvalCase();
            c.id = n.get("id").asText();
            c.type = n.get("type").asText();
            c.category = n.has("category") ? n.get("category").asText() : "";
            c.question = n.get("question").asText();
            if (n.has("gold")) n.get("gold").forEach(g -> c.gold.add(g.asLong()));
            if (n.has("keyPoints")) n.get("keyPoints").forEach(k -> c.keyPoints.add(k.asText()));
            if (n.has("minPoints")) c.minPoints = n.get("minPoints").asInt();
            if (n.has("history")) {
                for (JsonNode h : n.get("history")) {
                    String content = h.get("content").asText();
                    c.history.add("user".equals(h.get("role").asText())
                            ? new UserMessage(content) : new AssistantMessage(content));
                }
            }
            if (types.contains(c.type)) cases.add(c);
        }
        if (limit > 0 && cases.size() > limit) cases = cases.subList(0, limit);

        // gold 条目原文：算「事实错误率」用的参照文本（B/C 注入的 context 也来自它）
        Map<Long, String> kbText = new LinkedHashMap<>();
        for (JsonNode k : MAPPER.readTree(kbDump.toFile()).get("kb")) {
            kbText.put(k.get("id").asLong(),
                    k.get("question").asText() + " " + k.get("answer").asText() + " "
                            + (k.has("keywords") ? k.get("keywords").asText() : ""));
        }

        System.out.println("\n===== 消融对照开始：题数=" + cases.size()
                + " 组=" + conditions + " topN=" + TOP_N + " =====");

        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path results = dir.resolve("results");
        Files.createDirectories(results);
        Path csvPath = results.resolve("ablation-" + ts + ".csv");

        List<Run> runs = new ArrayList<>();
        long begin = System.currentTimeMillis();
        try (PrintWriter csv = new PrintWriter(Files.newBufferedWriter(csvPath, StandardCharsets.UTF_8))) {
            csv.print('\uFEFF');
            csv.println("caseId,type,condition,question,retrieved,facts,unsupportedByContext,unsupportedByGold,"
                    + "keyPointHits,answeredCorrectly,refusal,ttftMs,totalMs,ticketMention,serviceError,answer");
            int idx = 0;
            for (EvalCase c : cases) {
                idx++;
                for (String cond : conditions) {
                    Run r;
                    try {
                        r = runOne(c, cond, kbText);
                    } catch (Exception e) {
                        // 兜底：任何意外异常都记成异常轮次继续跑，不让整批 240 轮报废
                        r = new Run();
                        r.caseId = c.id;
                        r.type = c.type;
                        r.condition = cond;
                        r.answer = "[跑分异常] " + e.getClass().getSimpleName();
                        r.serviceError = true;
                    }
                    runs.add(r);
                    csv.printf("%s,%s,%s,\"%s\",\"%s\",%d,%d,%d,%d,%s,%s,%d,%d,%s,%s,\"%s\"%n",
                            r.caseId, r.type, r.condition, csvEsc(c.question), join(r.retrieved),
                            r.factCount, r.unsupportedByContext, r.unsupportedByGold, r.keyPointHits,
                            r.answeredCorrectly, r.refusal, r.ttftMs, r.totalMs, r.ticketMention, r.serviceError,
                            csvEsc(r.answer));
                    csv.flush();
                    System.out.printf("%s [%s/%s] %s ttft=%dms facts=%d unsupGold=%d 准=%s 拒=%s %s%n",
                            c.id, idx, cases.size(), cond, r.ttftMs, r.factCount, r.unsupportedByGold,
                            r.answeredCorrectly ? "Y" : "n", r.refusal ? "Y" : "n",
                            first40(r.answer));
                }
            }
        }
        long cost = System.currentTimeMillis() - begin;
        writeJson(dir, ts, runs, cases.size(), conditions, cost);
        printSummary(runs, conditions, cases.size(), cost);
    }

    private Run runOne(EvalCase c, String condition, Map<Long, String> kbText) {
        Run r = new Run();
        r.caseId = c.id;
        r.type = c.type;
        r.condition = condition;

        String question = c.question;
        String retrievalQuery = "";
        String context = "";
        List<Message> history = Collections.emptyList();
        List<RagItemDTO> items = List.of();

        try {
            if ("A".equals(condition)) {
                // 无 RAG：不检索、不注入知识、不给历史（A 组要回答的是「模型自己知道多少」）
            } else if ("B".equals(condition)) {
                // 有 RAG、单轮：只用本轮问题检索，history 传空
                retrievalQuery = question;
                items = retrieveWithRetry(retrievalQuery, c.id, condition);
                context = ragRetrieveService.buildContext(items);
            } else {
                // 有 RAG + 多轮记忆：检索词走线上拼接逻辑，且把该题历史一起给模型
                retrievalQuery = aiChatService.buildRetrievalQuery(c.history, question);
                items = retrieveWithRetry(retrievalQuery, c.id, condition);
                context = ragRetrieveService.buildContext(items);
                history = c.history;
            }
        } catch (RuntimeException e) {
            // 检索彻底失败（向量化接口重试后仍报错等）：该轮记为异常轮次，不再浪费大模型调用，
            // 也不中断后面的题目——240 轮跑分不能因为一条接口抖动就整批报废。
            r.retrievalQuery = retrievalQuery;
            r.answer = "[检索异常] " + e.getClass().getSimpleName() + " "
                    + (e.getMessage() == null ? "" : e.getMessage());
            r.serviceError = true;
            return r;
        }

        r.retrievalQuery = retrievalQuery;
        r.contextChars = context.length();
        for (RagItemDTO it : items) r.retrieved.add(it.getKbBaseId());

        // 大模型调用带重试：chatStream 内部已把异常转成「AI 服务暂时不可用」文本（不抛异常），
        // 接口抖动时整轮计异常太亏，这里最多再试 2 次。TTFT 按「最终留下答案的那一次」起算。
        final long t0 = System.currentTimeMillis();
        final long[] first = {-1};
        final long[] attemptStart = {t0};
        StringBuilder sb = new StringBuilder();
        for (int attempt = 1; attempt <= 3; attempt++) {
            sb.setLength(0);
            first[0] = -1;
            attemptStart[0] = System.currentTimeMillis();
            try {
                aiChatService.chatStream(history, context, question)
                        .doOnNext(part -> {
                            if (first[0] < 0 && part != null && !part.isEmpty()) {
                                first[0] = System.currentTimeMillis() - attemptStart[0];
                            }
                            if (part != null) sb.append(part);
                        })
                        .blockLast(Duration.ofSeconds(300));
            } catch (Exception e) {
                sb.append("[跑分异常] ").append(e.getClass().getSimpleName()).append(' ')
                        .append(e.getMessage() == null ? "" : e.getMessage());
            }
            boolean svcErr = sb.toString().contains("AI 服务暂时不可用") || sb.toString().startsWith("[跑分异常]");
            if (!svcErr || attempt == 3) break;
            System.out.println("  ! " + c.id + " " + condition + " 大模型第 " + attempt + " 次调用异常，准备重试");
            try { Thread.sleep(2000L * attempt); }
            catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
        }
        r.answer = sb.toString();
        r.totalMs = System.currentTimeMillis() - t0;
        r.ttftMs = first[0] < 0 ? r.totalMs : first[0];
        r.serviceError = r.answer.contains("AI 服务暂时不可用") || r.answer.startsWith("[跑分异常]");
        // 回答里提到工单 = 可能走了工具轮次（流式会转同步重做，延迟口径要单独看，不能混进 TTFT）
        r.ticketMention = r.answer.contains("工单");

        // 规则判分：本轮注入的 context 与 gold 条目原文，各自抽出「数字集合」做支撑判定
        Set<String> contextDigits = digitSet(context);
        StringBuilder goldSb = new StringBuilder();
        for (Long g : c.gold) goldSb.append(kbText.getOrDefault(g, "")).append(' ');
        Set<String> goldDigits = digitSet(goldSb.toString());

        Matcher m = FACT.matcher(r.answer);
        while (m.find()) {
            r.factCount++;
            Set<String> need = digitSet(m.group());
            if (need.isEmpty()) continue;
            // A 组 context 为空 → contextDigits 为空 → 所有数字细节都算「无出处」，这正是要对比的效果
            if (!supported(need, contextDigits)) r.unsupportedByContext++;
            if (!supported(need, goldDigits)) r.unsupportedByGold++;
        }

        int hits = 0;
        for (String kp : c.keyPoints) {
            for (String alt : kp.split("\\|")) {
                if (r.answer.contains(alt.trim())) { hits++; break; }
            }
        }
        r.keyPointHits = hits;
        r.answeredCorrectly = !c.keyPoints.isEmpty() && hits >= c.minPoints;
        r.refusal = REFUSAL.matcher(r.answer).find();
        return r;
    }

    private List<RagItemDTO> retrieve(String query) {
        RagRetrieveDTO dto = new RagRetrieveDTO();
        dto.setQueryText(query);
        dto.setTopN(TOP_N);
        return ragRetrieveService.retrieve(dto);
    }

    /** 检索带重试：向量化接口偶发 400（同一串请求两次调用一次成功一次失败，服务端抖动）。
     *  不重试的话单条失败会直接中断整个 240 轮跑分；退避 1s/4s/9s 共试 4 次。 */
    private List<RagItemDTO> retrieveWithRetry(String query, String caseId, String condition) {
        RuntimeException last = null;
        for (int attempt = 1; attempt <= 4; attempt++) {
            try {
                return retrieve(query);
            } catch (RuntimeException e) {
                last = e;
                System.out.println("  ! " + caseId + " " + condition + " 检索第 " + attempt
                        + " 次失败: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
                if (attempt == 4) break;
                try { Thread.sleep(1000L * attempt * attempt); }
                catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
            }
        }
        throw last;
    }

    /** 抽出文本里所有连续数字串，去掉无意义的 0/00。 */
    private static Set<String> digitSet(String text) {
        Set<String> out = new LinkedHashSet<>();
        if (text == null) return out;
        Matcher m = NUM_RUN.matcher(text);
        while (m.find()) {
            String d = m.group();
            if (d.matches("0+")) continue;
            out.add(d);
            out.add(stripLeadingZero(d));
        }
        return out;
    }

    private static String stripLeadingZero(String d) {
        String s = d.replaceFirst("^0+(?!$)", "");
        return s;
    }

    private static boolean supported(Set<String> need, Set<String> have) {
        if (need.isEmpty()) return true;
        return have.containsAll(need);
    }

    // ------------------------------------------------------------------

    private void printSummary(List<Run> runs, List<String> conditions, int nCases, long costMs) {
        System.out.println("\n================ 消融对照结果（" + nCases + " 题，耗时 "
                + String.format("%.1f 分钟", costMs / 60000.0) + "）================");
        for (String cond : conditions) {
            List<Run> g = new ArrayList<>();
            for (Run r : runs) if (r.condition.equals(cond)) g.add(r);
            if (g.isEmpty()) continue;

            List<Run> answerable = new ArrayList<>();
            List<Run> unhit = new ArrayList<>();
            for (Run r : g) {
                if ("unhit".equals(r.type)) unhit.add(r); else answerable.add(r);
            }
            List<Long> ttfts = new ArrayList<>();
            List<Long> ttftsClean = new ArrayList<>();
            for (Run r : g) {
                if (r.serviceError) continue;
                ttfts.add(r.ttftMs);
                // 提到工单的轮次可能走了「流式转同步」，整轮重做，首字延迟不可比，单独剔除
                if (!r.ticketMention) ttftsClean.add(r.ttftMs);
            }
            Collections.sort(ttfts);
            Collections.sort(ttftsClean);

            System.out.printf("%n[%s] n=%d%n", condName(cond), g.size());
            System.out.printf("    答准率(可答题)    = %s  (%d/%d)，平均要点命中 %.2f%n",
                    pct(rate(answerable, r -> r.answeredCorrectly)),
                    count(answerable, r -> r.answeredCorrectly), answerable.size(),
                    avgDouble(answerable, r -> r.keyPointHits));
            System.out.printf("    事实错误率(全体)  = %s  幻觉题数=%d（回答里的具体数字在 gold 条目里找不到）%n",
                    pct(rate(g, r -> r.unsupportedByGold > 0)), count(g, r -> r.unsupportedByGold > 0));
            System.out.printf("    对上下文不忠实率  = %s（A 组 context 恒为空，按定义全计）%n",
                    pct(rate(g, r -> r.unsupportedByContext > 0)));
            System.out.printf("    不可答题(22)      = 正确拒答 %s / 编造 %s%n",
                    pct(rate(unhit, r -> r.refusal)), pct(rate(unhit, r -> r.unsupportedByGold > 0)));
            System.out.printf("    首字延迟 TTFT     = 中位 %dms / p95 %dms（剔除工单轮次后 %d 个样本，中位 %dms）%n",
                    median(ttfts), percentile(ttfts, 0.95), ttftsClean.size(), median(ttftsClean));
            System.out.printf("    平均上下文长度    = %.0f 字，异常轮次 %d，提及工单 %d%n",
                    avgDouble(g, r -> r.contextChars), count(g, r -> r.serviceError),
                    count(g, r -> r.ticketMention));
        }
        System.out.println("\n=================================================================");
    }

    private static String condName(String c) {
        return switch (c) {
            case "A" -> "A 无 RAG（不注入知识、无记忆）";
            case "B" -> "B 有 RAG（检索注入、单轮）";
            default -> "C 有 RAG + 多轮记忆";
        };
    }

    private void writeJson(Path dir, String ts, List<Run> runs, int nCases,
                           List<String> conditions, long costMs) throws Exception {
        Path results = dir.resolve("results");
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Run r : runs) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("caseId", r.caseId);
            m.put("type", r.type);
            m.put("condition", r.condition);
            m.put("retrievalQuery", r.retrievalQuery);
            m.put("retrieved", r.retrieved);
            m.put("contextChars", r.contextChars);
            m.put("answer", r.answer);
            m.put("ttftMs", r.ttftMs);
            m.put("totalMs", r.totalMs);
            m.put("factCount", r.factCount);
            m.put("unsupportedByContext", r.unsupportedByContext);
            m.put("unsupportedByGold", r.unsupportedByGold);
            m.put("keyPointHits", r.keyPointHits);
            m.put("answeredCorrectly", r.answeredCorrectly);
            m.put("refusal", r.refusal);
            m.put("ticketMention", r.ticketMention);
            m.put("serviceError", r.serviceError);
            rows.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("runAt", ts);
        out.put("cases", nCases);
        out.put("conditions", conditions);
        out.put("costMs", costMs);
        out.put("chatModel", "Qwen/Qwen2.5-32B-Instruct（与线上一致，temperature 0.3）");
        out.put("rows", rows);
        Path p = results.resolve("ablation-" + ts + ".json");
        Files.writeString(p, MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(out), StandardCharsets.UTF_8);
        System.out.println("明细：" + p.toAbsolutePath());
    }

    // ---- 小工具 ----

    private static Set<String> parseSet(String s) {
        Set<String> out = new LinkedHashSet<>();
        for (String x : s.split(",")) if (!x.isBlank()) out.add(x.trim());
        return out;
    }

    private static List<String> parseList(String s) {
        List<String> out = new ArrayList<>();
        for (String x : s.split(",")) if (!x.isBlank()) out.add(x.trim());
        return out;
    }

    private static String join(List<Long> xs) {
        StringBuilder sb = new StringBuilder();
        for (Long x : xs) {
            if (sb.length() > 0) sb.append('|');
            sb.append(x);
        }
        return sb.toString();
    }

    private static String csvEsc(String s) {
        return s == null ? "" : s.replace("\"", "'").replaceAll("\\s+", " ");
    }

    private static String first40(String s) {
        String t = s.replaceAll("\\s+", " ");
        return t.length() <= 34 ? t : t.substring(0, 34) + "…";
    }

    interface Pred { boolean test(Run r); }

    private static int count(List<Run> rs, Pred p) {
        int n = 0;
        for (Run r : rs) if (p.test(r)) n++;
        return n;
    }

    private static double rate(List<Run> rs, Pred p) {
        return rs.isEmpty() ? -1 : (double) count(rs, p) / rs.size();
    }

    private static String pct(double v) {
        return v < 0 ? "n/a" : String.format("%.1f%%", v * 100);
    }

    private static double avgDouble(List<Run> rs, java.util.function.ToDoubleFunction<Run> f) {
        if (rs.isEmpty()) return 0;
        double s = 0;
        for (Run r : rs) s += f.applyAsDouble(r);
        return s / rs.size();
    }

    private static double avgLong(List<Long> xs) {
        if (xs.isEmpty()) return 0;
        long s = 0;
        for (long x : xs) s += x;
        return (double) s / xs.size();
    }

    private static long median(List<Long> sorted) {
        return sorted.isEmpty() ? 0 : sorted.get(sorted.size() / 2);
    }

    private static long percentile(List<Long> sorted, double q) {
        if (sorted.isEmpty()) return 0;
        int i = (int) Math.min(sorted.size() - 1, Math.ceil(q * sorted.size()) - 1);
        return sorted.get(Math.max(0, i));
    }
}
