package com.neusoft.elderlycare.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 金额工具：护理项目价格在库中为文本（如 “120元/次”“免费”），统一在此解析为数值。
 */
public final class MoneyUtil {

    private static final Pattern NUMBER = Pattern.compile("(\\d+(?:\\.\\d+)?)");

    private MoneyUtil() {
    }

    public static BigDecimal parsePrice(String text) {
        BigDecimal zero = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        if (text == null || text.isBlank() || text.contains("免费")) {
            return zero;
        }
        Matcher m = NUMBER.matcher(text);
        if (!m.find()) {
            return zero;
        }
        return new BigDecimal(m.group(1)).setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal scale(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP) : value.setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal decimal(Object value) {
        if (value == null || String.valueOf(value).isBlank()) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(String.valueOf(value).trim()).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }
}
