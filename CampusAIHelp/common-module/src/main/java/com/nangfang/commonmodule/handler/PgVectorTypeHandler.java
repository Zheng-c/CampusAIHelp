package com.nangfang.commonmodule.handler;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.postgresql.util.PGobject;

import java.sql.*;
import java.util.Arrays;
import java.util.List;

/**
 * PGVector 向量类型处理器
 * java List<Double> <--> pg vector(1024)
 */
public class PgVectorTypeHandler extends BaseTypeHandler<List<Double>> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, List<Double> parameter, JdbcType jdbcType) throws SQLException {
        PGobject pgObject = new PGobject();
        pgObject.setType("vector");
        String vectorStr = parameter.stream()
                .map(String::valueOf)
                .reduce((s1, s2) -> s1 + "," + s2)
                .orElse("");
        pgObject.setValue("[" + vectorStr + "]");
        ps.setObject(i, pgObject);
    }

    @Override
    public List<Double> getNullableResult(ResultSet rs, String columnName) throws SQLException {
        String raw = rs.getString(columnName);
        return parseVectorStr(raw);
    }

    @Override
    public List<Double> getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        String raw = rs.getString(columnIndex);
        return parseVectorStr(raw);
    }

    @Override
    public List<Double> getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        String raw = cs.getString(columnIndex);
        return parseVectorStr(raw);
    }

    private List<Double> parseVectorStr(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String content = raw.replace("[", "").replace("]", "");
        return Arrays.stream(content.split(","))
                .map(String::trim)
                .map(Double::valueOf)
                .toList();
    }
}
