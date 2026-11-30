/* 把 sys_knowledge_base.hit_count 还原到评测跑之前的快照（dataset/kb-dump.json 里记录的 hitCount）。
 * 只动 hit_count 这一列，逐行打印 before -> after，凭据只在内存里、绝不打印。
 * 用法（JDK 17 单文件模式）：
 *   /d/develop/jdk/bin/java -cp <postgresql.jar> tools/RestoreHitCount.java \
 *     CampusAIHelp/start-module/src/main/resources/application.yml \
 *     CampusAIHelp/start-module/src/main/resources/application-dev.yml \
 *     dataset/kb-dump.json
 */
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

public class RestoreHitCount {

    static Map<String, String> flat = new HashMap<>();

    static void flatten(String path) throws IOException {
        int[] is = new int[24];
        String[] ks = new String[24];
        int d = 0;
        for (String raw : Files.readAllLines(Paths.get(path), StandardCharsets.UTF_8)) {
            if (raw.isBlank() || raw.trim().startsWith("#") || raw.trim().startsWith("-")) continue;
            int ind = raw.length() - raw.stripLeading().length();
            String t = raw.trim();
            int c = t.indexOf(':');
            if (c < 0) continue;
            String k = t.substring(0, c).trim();
            String v = t.substring(c + 1).trim();
            while (d > 0 && is[d - 1] >= ind) d--;
            String pre = d == 0 ? "" : ks[d - 1] + ".";
            if (v.isEmpty()) { is[d] = ind; ks[d] = pre + k; d++; }
            else flat.put(pre + k, v.replaceAll("^\"|\"$", ""));
        }
    }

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

    public static void main(String[] args) throws Exception {
        if (args.length < 3) { System.out.println("用法: java RestoreHitCount <application.yml> <application-dev.yml> <kb-dump.json>"); return; }
        flatten(args[0]);
        flatten(args[1]);
        String url = prop("spring.datasource.url"), user = prop("spring.datasource.username"), pass = prop("spring.datasource.password");
        if (System.getenv("EVAL_DB_URL") != null) url = System.getenv("EVAL_DB_URL");
        if (System.getenv("EVAL_DB_USER") != null) user = System.getenv("EVAL_DB_USER");
        if (System.getenv("EVAL_DB_PASS") != null) pass = System.getenv("EVAL_DB_PASS");
        if (url == null || user == null || user.contains("${")) {
            System.out.println("!! datasource 没解析到，可用 EVAL_DB_URL/EVAL_DB_USER/EVAL_DB_PASS 指定");
            return;
        }
        System.out.println("db = " + url.replaceAll("//[^@]*@", "//***@"));

        JsonHitSnapshot snap = JsonHitSnapshot.load(args[2]);
        if (snap.rows.isEmpty()) { System.out.println("!! 快照里没有 hitCount 数据"); return; }

        try (Connection c = DriverManager.getConnection(url, user, pass)) {
            // 先查当前值，逐行打印 当前 -> 快照，透明可核对
            Map<Long, Long> current = new HashMap<>();
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("select id, hit_count from sys_knowledge_base order by id")) {
                while (rs.next()) current.put(rs.getLong("id"), rs.getLong("hit_count"));
            }
            int done = 0;
            try (PreparedStatement ps = c.prepareStatement(
                    "update sys_knowledge_base set hit_count = ? where id = ?")) {
                for (JsonHitSnapshot.Row r : snap.rows) {
                    long before = current.getOrDefault(r.id, -1L);
                    if (before != r.hitCount) {
                        System.out.println("  id=" + r.id + " hit_count " + before + " -> " + r.hitCount);
                    }
                    ps.setLong(1, r.hitCount);
                    ps.setLong(2, r.id);
                    ps.executeUpdate();
                    done++;
                }
            }
            System.out.println("已还原 " + done + " 行的 hit_count（与快照一致）。");
        }
    }

    /** 极简 JSON 读取，只取 kb 数组里的 id/hitCount，不引入依赖。 */
    static class JsonHitSnapshot {
        static class Row { long id; long hitCount; }
        List<Row> rows = new ArrayList<>();

        static JsonHitSnapshot load(String path) throws IOException {
            JsonHitSnapshot s = new JsonHitSnapshot();
            String text = Files.readString(Paths.get(path), StandardCharsets.UTF_8);
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("\"id\":(\\d+),\"question\":.*?\"hitCount\":(\\d+)")
                    .matcher(text);
            while (m.find()) {
                Row r = new Row();
                r.id = Long.parseLong(m.group(1));
                r.hitCount = Long.parseLong(m.group(2));
                s.rows.add(r);
            }
            return s;
        }
    }
}
