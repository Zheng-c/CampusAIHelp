/* 只读查表结构：确认 sys_knowledge_question 的列与默认值，供相似问插入脚本对齐字段。
 * 用法（JDK 17 单文件模式）：
 *   /d/develop/jdk/bin/java -cp <postgresql.jar> tools/SchemaCheck.java \
 *     CampusAIHelp/start-module/src/main/resources/application.yml \
 *     CampusAIHelp/start-module/src/main/resources/application-dev.yml
 * 只有 SELECT，凭据只在内存里、绝不打印。
 */
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

public class SchemaCheck {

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
        if (args.length < 2) { System.out.println("用法: java SchemaCheck <application.yml> <application-dev.yml> [表名...]"); return; }
        flatten(args[0], flat);
        flatten(args[1], flat);
        String url = prop("spring.datasource.url"), user = prop("spring.datasource.username"), pass = prop("spring.datasource.password");
        if (System.getenv("EVAL_DB_URL") != null) url = System.getenv("EVAL_DB_URL");
        if (System.getenv("EVAL_DB_USER") != null) user = System.getenv("EVAL_DB_USER");
        if (System.getenv("EVAL_DB_PASS") != null) pass = System.getenv("EVAL_DB_PASS");
        System.out.println("db = " + url.replaceAll("//[^@]*@", "//***@"));

        String[] tables = args.length > 2 ? Arrays.copyOfRange(args, 2, args.length)
                : new String[]{"sys_knowledge_question", "sys_knowledge_base"};

        try (Connection c = DriverManager.getConnection(url, user, pass)) {
            for (String t : tables) {
                System.out.println("\n=== " + t + " ===");
                try (PreparedStatement ps = c.prepareStatement(
                        "select column_name, data_type, is_nullable, column_default from information_schema.columns "
                        + "where table_name = ? order by ordinal_position")) {
                    ps.setString(1, t);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            System.out.printf("  %-14s %-22s null=%-3s default=%s%n",
                                    rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4));
                        }
                    }
                }
            }
        }
    }
}
