/* 只读导出知识库，供评测集标注 gold kbBaseId。全程只有 SELECT，凭据只在内存里、绝不打印。
 * 用法（JDK 17 单文件模式）：
 *   /d/develop/jdk/bin/java -cp <postgresql.jar> tools/KbDump.java \
 *     CampusAIHelp/start-module/src/main/resources/application.yml \
 *     CampusAIHelp/start-module/src/main/resources/application-dev.yml \
 *     dataset/kb-dump.json
 * 第 3 个参数才是输出路径（上一版把 args[1] 当输出，误覆盖了 application-dev.yml，已修复并加护栏）。
 */
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

public class KbDump {

    static String json(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
                }
            }
        }
        return b.append('"').toString();
    }

    /** 把 yml 拍平成 a.b.c = value（本项目只用普通两层键值，够）。 */
    static void flatten(String path, Map<String, String> into) throws IOException {
        int[] indentStack = new int[24];
        String[] keyStack = new String[24];
        int depth = 0;
        for (String raw : Files.readAllLines(Paths.get(path), StandardCharsets.UTF_8)) {
            if (raw.isBlank() || raw.trim().startsWith("#") || raw.trim().startsWith("-")) continue;
            int indent = raw.length() - raw.stripLeading().length();
            String t = raw.trim();
            int colon = t.indexOf(':');
            if (colon < 0) continue;
            String key = t.substring(0, colon).trim();
            String val = t.substring(colon + 1).trim();
            while (depth > 0 && indentStack[depth - 1] >= indent) depth--;
            String prefix = depth == 0 ? "" : keyStack[depth - 1] + ".";
            if (val.isEmpty()) {
                indentStack[depth] = indent; keyStack[depth] = prefix + key; depth++;
            } else {
                into.put(prefix + key, val.replaceAll("^\"|\"$", ""));
            }
        }
    }

    static Map<String, String> flat = new HashMap<>();

    static String prop(String key) {
        String v = flat.get(key);
        for (int i = 0; i < 5 && v != null && v.contains("${"); i++) {
            String name = v.substring(v.indexOf("${") + 2, v.indexOf('}'));
            String rep = flat.get(name);
            if (rep == null) break;
            v = v.replace("${" + name + "}", rep);
        }
        return v;
    }

    static void obj(StringBuilder sb, List<String> kv) {
        sb.append("    {");
        for (int i = 0; i < kv.size(); i += 2) {
            if (i > 0) sb.append(',');
            sb.append('"').append(kv.get(i)).append("\":").append(kv.get(i + 1));
        }
        sb.append("}\n");
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 3) { System.out.println("用法: java KbDump <application.yml> <application-dev.yml> <输出路径>"); return; }
        Path out = Paths.get(args[2]).toAbsolutePath().normalize();
        // 护栏：绝不把任何输出写进后端工程目录
        if (out.toString().replace('\\', '/').contains("CampusAIHelp")) {
            System.out.println("!! 拒绝写入后端目录：" + out); return;
        }

        flatten(args[0], flat);
        flatten(args[1], flat);
        String url = prop("spring.datasource.url"), user = prop("spring.datasource.username"), pass = prop("spring.datasource.password");
        if (System.getenv("EVAL_DB_URL") != null) url = System.getenv("EVAL_DB_URL");
        if (System.getenv("EVAL_DB_USER") != null) user = System.getenv("EVAL_DB_USER");
        if (System.getenv("EVAL_DB_PASS") != null) pass = System.getenv("EVAL_DB_PASS");
        if (url == null || user == null) { System.out.println("!! 没解析到 datasource"); return; }
        if (user.contains("${")) { System.out.println("!! username 仍是占位符，请用 EVAL_DB_USER / EVAL_DB_PASS 指定"); return; }
        System.out.println("db = " + url.replaceAll("//[^@]*@", "//***@"));
        System.out.println("out = " + out);

        try (Connection c = DriverManager.getConnection(url, user, pass)) {

            Map<Integer, String> catName = new LinkedHashMap<>();
            Map<Integer, Integer> catStatus = new HashMap<>();
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("select id, name, parent_id, sort, status from sys_knowledge_category order by id")) {
                while (rs.next()) { catName.put(rs.getInt("id"), rs.getString("name")); catStatus.put(rs.getInt("id"), rs.getInt("status")); }
            }

            StringBuilder sb = new StringBuilder("{\n  \"kb\": [\n");
            int n = 0, disabled = 0, noEmbed = 0;
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery(
                     "select id, question, answer, category_id, keywords, priority, embed_status, status, hit_count, " +
                     "(select count(*) from sys_knowledge_question q where q.kb_id = k.id) as similar_cnt " +
                     "from sys_knowledge_base k order by id")) {
                while (rs.next()) {
                    if (rs.getInt("status") != 1) disabled++;
                    if (rs.getInt("embed_status") != 1) noEmbed++;
                    if (n > 0) sb.append(",\n");
                    long cat = rs.getObject("category_id") == null ? -1 : rs.getLong("category_id");
                    obj(sb, List.of(
                        "id", String.valueOf(rs.getLong("id")),
                        "question", json(rs.getString("question")),
                        "answer", json(rs.getString("answer")),
                        "categoryId", cat < 0 ? "null" : String.valueOf(cat),
                        "category", json(catName.getOrDefault((int) cat, null)),
                        "keywords", json(rs.getString("keywords")),
                        "priority", rs.getObject("priority") == null ? "null" : String.valueOf(rs.getInt("priority")),
                        "embedStatus", String.valueOf(rs.getInt("embed_status")),
                        "status", String.valueOf(rs.getInt("status")),
                        "hitCount", String.valueOf(rs.getLong("hit_count")),
                        "similarCnt", String.valueOf(rs.getInt("similar_cnt"))));
                    n++;
                }
            }
            sb.append("  ],\n  \"categories\": [\n");
            int m = 0;
            for (Integer id : catName.keySet()) {
                if (m > 0) sb.append(",\n");
                obj(sb, List.of("id", String.valueOf(id), "name", json(catName.get(id)),
                        "status", String.valueOf(catStatus.get(id))));
                m++;
            }
            sb.append("  ],\n  \"similar\": [\n");
            int s = 0;
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("select id, kb_id, question, embed_status, status from sys_knowledge_question order by kb_id, id")) {
                while (rs.next()) {
                    if (s > 0) sb.append(",\n");
                    obj(sb, List.of("id", String.valueOf(rs.getLong("id")), "kbId", String.valueOf(rs.getLong("kb_id")),
                            "question", json(rs.getString("question")), "embedStatus", String.valueOf(rs.getInt("embed_status")),
                            "status", String.valueOf(rs.getInt("status"))));
                        s++;
                }
            }
            sb.append("  ],\n  \"counts\": {\"kb\": ").append(n).append(", \"categories\": ").append(m)
              .append(", \"similar\": ").append(s).append(", \"kbDisabled\": ").append(disabled)
              .append(", \"kbNotEmbedded\": ").append(noEmbed).append("}\n}\n");

            Files.writeString(out, sb.toString(), StandardCharsets.UTF_8);
            System.out.println("知识条目 = " + n + "（禁用 " + disabled + "，向量化非成功 " + noEmbed
                    + "）| 分类 = " + m + " | 相似问法 = " + s);
        }
    }
}
