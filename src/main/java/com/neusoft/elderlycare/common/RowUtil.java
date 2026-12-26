package com.neusoft.elderlycare.common;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 将 JdbcTemplate 查询出的 JDBC 日期时间类型转换为前端易读的字符串
 */
public final class RowUtil {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private RowUtil() {
    }

    public static List<Map<String, Object>> normalize(List<Map<String, Object>> rows) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (rows == null) {
            return result;
        }
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                Object v = entry.getValue();
                if (v instanceof Timestamp ts) {
                    v = ts.toLocalDateTime().format(DATE_TIME);
                } else if (v instanceof java.sql.Date d) {
                    v = d.toLocalDate().toString();
                } else if (v instanceof java.time.LocalDateTime ldt) {
                    v = ldt.format(DATE_TIME);
                } else if (v instanceof java.time.LocalDate ld) {
                    v = ld.toString();
                } else if (v instanceof java.sql.Time t) {
                    v = t.toLocalTime().toString();
                } else if (v instanceof byte[] bytes) {
                    v = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
                }
                item.put(entry.getKey(), v);
            }
            result.add(item);
        }
        return result;
    }

    public static Map<String, Object> normalizeOne(Map<String, Object> row) {
        if (row == null) {
            return null;
        }
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(row);
        return normalize(list).get(0);
    }

    public static BigDecimal decimal(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        return new BigDecimal(String.valueOf(value));
    }
}
