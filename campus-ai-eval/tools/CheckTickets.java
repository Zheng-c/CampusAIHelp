/* 只读检查：消融跑分期间（工具轮次）是否真的往工单表写了数据。只有 SELECT。
 * 用法：/d/develop/jdk/bin/java -cp <postgresql.jar> tools/CheckTickets.java <application.yml> <application-dev.yml>
 */
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

public class CheckTickets {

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

    public static void main(String[] args) throws Exception {
        if (args.length < 2) { System.out.println("用法: java CheckTickets <application.yml> <application-dev.yml>"); return; }
        flatten(args[0], flat);
        flatten(args[1], flat);
        String url = prop("spring.datasource.url"), user = prop("spring.datasource.username"), pass = prop("spring.datasource.password");
        if (System.getenv("EVAL_DB_URL") != null) url = System.getenv("EVAL_DB_URL");
        if (System.getenv("EVAL_DB_USER") != null) user = System.getenv("EVAL_DB_USER");
        if (System.getenv("EVAL_DB_PASS") != null) pass = System.getenv("EVAL_DB_PASS");
        System.out.println("db = " + url.replaceAll("//[^@]*@", "//***@"));

        try (Connection c = DriverManager.getConnection(url, user, pass)) {
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery(
                     "select id, user_id, title, status, create_time::text from user_service_ticket order by id desc limit 30")) {
                System.out.println("最近 30 条工单：");
                while (rs.next()) {
                    System.out.printf("  id=%d user_id=%s status=%s create=%s title=%.40s%n",
                        rs.getLong(1), String.valueOf(rs.getObject(2)), String.valueOf(rs.getObject(3)),
                        String.valueOf(rs.getString(5)), String.valueOf(rs.getString(4)));
                }
            }
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery(
                     "select count(*) from user_service_ticket where create_time >= now() - interval '2 days'")) {
                rs.next();
                System.out.println("近 2 天新增工单数：" + rs.getLong(1));
            }
        }
    }
}
