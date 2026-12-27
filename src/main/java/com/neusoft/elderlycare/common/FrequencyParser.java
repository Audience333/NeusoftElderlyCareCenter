package com.neusoft.elderlycare.common;

import java.time.LocalDateTime;
import java.time.temporal.IsoFields;

/**
 * 解析护理项目的执行周期/次数（如 “天/2”“周/3”“日/1”“每月/2”）并计算当前周期窗口起点。
 * 无法解析时返回 null，由调用方决定不强制校验。
 */
public final class FrequencyParser {

    public static final String CYCLE_DAY = "DAY";
    public static final String CYCLE_WEEK = "WEEK";
    public static final String CYCLE_MONTH = "MONTH";

    private FrequencyParser() {
    }

    public record Frequency(String cycle, int times) {
    }

    public static Frequency parse(String cycleText, String timesText) {
        if (timesText == null) {
            return null;
        }
        Integer times = firstInt(timesText);
        if (times == null || times <= 0) {
            return null;
        }
        String cycle = CYCLE_DAY;
        if (cycleText != null) {
            String c = cycleText.trim();
            if (c.contains("周") || c.contains("星期") || c.equalsIgnoreCase("WEEK")) {
                cycle = CYCLE_WEEK;
            } else if (c.contains("月") || c.equalsIgnoreCase("MONTH")) {
                cycle = CYCLE_MONTH;
            } else if (c.contains("日") || c.contains("天") || c.equalsIgnoreCase("DAY")) {
                cycle = CYCLE_DAY;
            } else {
                return null;
            }
        }
        return new Frequency(cycle, times);
    }

    public static LocalDateTime windowStart(Frequency f, LocalDateTime time) {
        return switch (f.cycle()) {
            case CYCLE_WEEK -> time.toLocalDate().minusDays(time.toLocalDate().getDayOfWeek().getValue() - 1).atStartOfDay();
            case CYCLE_MONTH -> time.withDayOfMonth(1).toLocalDate().atStartOfDay();
            default -> time.toLocalDate().atStartOfDay();
        };
    }

    private static Integer firstInt(String text) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (Character.isDigit(ch)) {
                sb.append(ch);
            } else if (sb.length() > 0) {
                break;
            }
        }
        if (sb.length() == 0) {
            return null;
        }
        try {
            return Integer.parseInt(sb.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
