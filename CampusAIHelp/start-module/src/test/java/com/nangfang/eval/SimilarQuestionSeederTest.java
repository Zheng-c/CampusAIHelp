package com.nangfang.eval;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nangfang.commonmodule.entity.Knowledge;
import com.nangfang.commonmodule.entity.SimilarQuestion;
import com.nangfang.commonmodule.mapper.AdminKnowledgeMapper;
import com.nangfang.commonmodule.mapper.SimilarQuestionMapper;
import com.nangfang.commonmodule.service.EmbeddingService;
import com.nangfang.startmodule.StartModuleApplication;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PGobject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 相似问法批量写入（修复「sys_knowledge_question 为空 → 第二条向量召回链路失效」）。
 *
 * 字段语义完全复刻线上管理端 AdminSimilarQuestionServiceImpl.addSimilar：
 *   先 insert（status=1、embed_status=2 表示待向量化），再调 EmbeddingService 向量化，
 *   成功后把 double[] 塞回实体、embed_status 改 1、updateById。
 * 没有直接调用 admin 的 service，因为那个方法还要写操作日志、取登录人（CurrentUserUtil），
 * 测试环境没有登录态；这里只动数据本身。
 *
 * 安全设计：
 *   默认 dry-run（只打印要做什么）；必须显式 -Deval.apply=true 才写库。
 *   已存在的 (kbId, question) 会跳过，重复执行幂等。
 *   数据来源：campus-ai-eval/dataset/similar-questions.json（12 条有效知识 × 5 个问法，垃圾条目 #17 不配）。
 *   产物：results/similar-seed-<ts>.csv（写入明细）+ results/similar-rollback-<ts>.sql（回滚语句）。
 *
 * 运行：
 *   JAVA_HOME=D:/develop/jdk mvn -o -pl start-module -am test -Dtest=SimilarQuestionSeederTest \
 *       -Dsurefire.failIfNoSpecifiedTests=false -Deval.apply=true
 * 注意：必须在消融跑分结束后执行，否则会污染对照实验的检索结果。
 */
@SpringBootTest(classes = StartModuleApplication.class)
public class SimilarQuestionSeederTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private SimilarQuestionMapper similarQuestionMapper;
    @Autowired
    private AdminKnowledgeMapper adminKnowledgeMapper;
    @Autowired
    private EmbeddingService embeddingService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    /** 与 AdminSimilarQuestionServiceImpl.floatToDoubleArray 保持一致 */
    private static double[] floatToDouble(float[] fs) {
        double[] ds = new double[fs.length];
        for (int i = 0; i < fs.length; i++) ds[i] = fs[i];
        return ds;
    }

    /** 向量化带重试：SiliconFlow 向量接口偶发抖动（同串两次调用一次成功一次 400），退避 1s/4s/9s 共 4 次 */
    private float[] embedWithRetry(String question) {
        RuntimeException last = null;
        for (int attempt = 1; attempt <= 4; attempt++) {
            try {
                return embeddingService.getEmbedding(question);
            } catch (RuntimeException e) {
                last = e;
                System.out.println("  ! 向量化第 " + attempt + " 次失败: "
                        + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
                if (attempt == 4) break;
                try { Thread.sleep(1000L * attempt * attempt); }
                catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
            }
        }
        throw last;
    }

    @Test
    public void seed() throws Exception {
        boolean apply = Boolean.getBoolean("eval.apply");
        Path dir = Paths.get(System.getProperty("eval.dir", "D:/develop/bishe/代码/campus-ai-eval"));
        Path data = dir.resolve("dataset/similar-questions.json");
        if (!Files.exists(data)) {
            System.out.println("!! 找不到相似问素材：" + data.toAbsolutePath());
            return;
        }
        System.out.println((apply ? "== 写库模式" : "== DRY-RUN（要真正写库请加 -Deval.apply=true）") + "，素材=" + data);

        // 已存在的 (kbId, question)：查一遍避免重复插入
        List<SimilarQuestion> existing = similarQuestionMapper.selectList(
                new QueryWrapper<SimilarQuestion>().select("kb_id", "question"));
        List<String> existKeys = new ArrayList<>();
        for (SimilarQuestion s : existing) existKeys.add(s.getKbId() + "\u0000" + s.getQuestion());
        if (!existing.isEmpty()) System.out.println("表里已有 " + existing.size() + " 行相似问，重复的会跳过");

        List<Object[]> todo = new ArrayList<>(); // {kbId, question}
        for (JsonNode item : MAPPER.readTree(data.toFile()).get("items")) {
            long kbId = item.get("kbId").asLong();
            Knowledge kb = adminKnowledgeMapper.selectById(kbId);
            if (kb == null || kb.getStatus() == null || kb.getStatus() != 1) {
                System.out.println("!! 跳过 kbId=" + kbId + "：知识库不存在或已停用");
                continue;
            }
            for (JsonNode q : item.get("questions")) {
                String question = q.asText();
                if (existKeys.contains(kbId + "\u0000" + question)) {
                    System.out.println("  ~ 已存在，跳过：" + question);
                    continue;
                }
                todo.add(new Object[]{kbId, question});
            }
        }
        System.out.println("待写入 " + todo.size() + " 条相似问");
        if (!apply) {
            for (Object[] t : todo) System.out.println("  [dry] kbId=" + t[0] + "  " + t[1]);
            return;
        }
        if (todo.isEmpty()) return;

        String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path results = dir.resolve("results");
        Files.createDirectories(results);
        Path csv = results.resolve("similar-seed-" + ts + ".csv");
        Path sql = results.resolve("similar-rollback-" + ts + ".sql");

        int ok = 0, fail = 0;
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(csv, StandardCharsets.UTF_8));
             PrintWriter rb = new PrintWriter(Files.newBufferedWriter(sql, StandardCharsets.UTF_8))) {
            w.println("id,kbId,question,embedStatus,usedFallback");
            rb.println("-- 回滚本次相似问写入（在数据库里执行）");
            for (Object[] t : todo) {
                long kbId = (Long) t[0];
                String question = (String) t[1];
                try {
                    // 第一步：先插一行，embed_status=2（待向量化），和生产 addSimilar 的初始状态一致
                    SimilarQuestion entity = new SimilarQuestion();
                    entity.setKbId(kbId);
                    entity.setQuestion(question);
                    entity.setStatus(1);
                    entity.setEmbedStatus(2);
                    similarQuestionMapper.insert(entity);

                    // 第二步：向量化成功后写回 double[]，embed_status 改 1
                    entity.setEmbedding(floatToDouble(embedWithRetry(question)));
                    entity.setEmbedStatus(1);

                    // 第三步：走生产同款 updateById。若 double[] 直接绑定失败（实体没配 TypeHandler），
                    // 说明管理端的「相似问编辑保存」路径同样写不进去——这里用裸 JDBC 兜底，同时把坑打出来。
                    boolean fallback = false;
                    try {
                        similarQuestionMapper.updateById(entity);
                    } catch (Exception bindErr) {
                        fallback = true;
                        System.out.println("  ! updateById 绑定 double[] 失败（生产 admin 同路径大概率也有此坑）："
                                + bindErr.getMessage() + "，改用裸 JDBC 写 vector");
                        PGobject v = new PGobject();
                        v.setType("vector");
                        StringBuilder vb = new StringBuilder("[");
                        double[] emb = entity.getEmbedding();
                        for (int i = 0; i < emb.length; i++) {
                            if (i > 0) vb.append(',');
                            vb.append(emb[i]);
                        }
                        v.setValue(vb.append(']').toString());
                        jdbcTemplate.update(
                                "update sys_knowledge_question set embedding = ?::vector, embed_status = 1 where id = ?",
                                v, entity.getId());
                    }
                    ok++;
                    w.printf("%d,%d,\"%s\",1,%s%n", entity.getId(), kbId, csvEsc(question), fallback);
                    w.flush();
                    rb.printf("delete from sys_knowledge_question where id = %d;  -- %s%n", entity.getId(), question);
                    rb.flush();
                    System.out.println("  + id=" + entity.getId() + " kbId=" + kbId + "  " + question
                            + (fallback ? "  [JDBC兜底]" : ""));
                } catch (Exception e) {
                    fail++;
                    System.out.println("  x 失败 kbId=" + kbId + "  " + question + "  "
                            + e.getClass().getSimpleName() + ": " + e.getMessage());
                }
            }
        }
        System.out.println("\n完成：成功 " + ok + "，失败 " + fail + "；明细=" + csv.getFileName() + " 回滚=" + sql.getFileName());
    }

    private static String csvEsc(String s) {
        return s == null ? "" : s.replace("\"", "\"\"");
    }
}
