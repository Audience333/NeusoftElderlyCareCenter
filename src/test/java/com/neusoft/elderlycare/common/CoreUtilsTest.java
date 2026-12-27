package com.neusoft.elderlycare.common;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreUtilsTest {

    @Test
    void idCardValidationAndDerivation() {
        String id = "11010519491231002X";
        assertTrue(IdCardUtil.isValid(id));
        assertEquals("1949-12-31", IdCardUtil.birthdayOf(id).toString());
        assertEquals(1, IdCardUtil.genderOf(id)); // 第17位为偶数 -> 女(1)
        assertFalse(IdCardUtil.isValid("110105194912310021")); // 校验位错误
        assertFalse(IdCardUtil.isValid("11010519491331002X")); // 非法月份
        assertFalse(IdCardUtil.isValid("12345"));
        assertNull(IdCardUtil.birthdayOf("bad"));
    }

    @Test
    void priceParsing() {
        assertEquals(new BigDecimal("60.00"), MoneyUtil.parsePrice("60元/次"));
        assertEquals(new BigDecimal("128.50"), MoneyUtil.parsePrice("128.5 元/次（含材料）"));
        assertEquals(new BigDecimal("0.00"), MoneyUtil.parsePrice("免费"));
        assertEquals(new BigDecimal("0.00"), MoneyUtil.parsePrice(null));
    }

    @Test
    void frequencyParsingAndWindow() {
        FrequencyParser.Frequency day = FrequencyParser.parse("每天", "2次");
        assertEquals("DAY", day.cycle());
        assertEquals(2, day.times());
        LocalDateTime t = LocalDateTime.of(2026, 12, 27, 15, 30);
        assertEquals(LocalDateTime.of(2026, 12, 27, 0, 0), FrequencyParser.windowStart(day, t));

        FrequencyParser.Frequency week = FrequencyParser.parse("周", "3");
        assertEquals("WEEK", week.cycle());
        assertEquals(LocalDateTime.of(2026, 12, 21, 0, 0), FrequencyParser.windowStart(week, t)); // 2026-12-27 为周日，周一为 12-21

        FrequencyParser.Frequency month = FrequencyParser.parse("每月", "10次");
        assertEquals(LocalDateTime.of(2026, 12, 1, 0, 0), FrequencyParser.windowStart(month, t));

        assertNull(FrequencyParser.parse("每年", "1")); // 不支持的周期
        assertNull(FrequencyParser.parse("每天", "零次"));
    }

    @Test
    void bedGenderPolicyAndServiceStatusGuard() {
        com.neusoft.elderlycare.service.BedStateService service = new com.neusoft.elderlycare.service.BedStateService(null);
        java.util.Map<String, Object> bed = new java.util.HashMap<>();
        bed.put("id", 1);
        bed.put("service_status", "NORMAL");
        bed.put("is_active", 1);
        bed.put("bed_status", 1);
        bed.put("current_stay_id", null);
        bed.put("room_status", "正常");
        bed.put("gender_policy", "女");
        // 男性(0) 不能入住性别政策为女的房间；女性(1) 在忽略保留校验时可分配
        assertTrue(service.unavailabilityReason(bed, 0, true).contains("性别政策"));
        assertNull(service.unavailabilityReason(bed, 1, true));
        // 维修/待清洁/停用状态一律不可分配
        bed.put("service_status", "CLEANING");
        assertTrue(service.unavailabilityReason(bed, 1, true).contains("清洁"));
        bed.put("service_status", "MAINTENANCE");
        assertTrue(service.unavailabilityReason(bed, 1, true).contains("维修"));
        bed.put("service_status", "NORMAL");
        bed.put("room_status", "停用");
        assertTrue(service.unavailabilityReason(bed, 1, true).contains("房间"));
        bed.put("room_status", "正常");
        bed.put("current_stay_id", 99L);
        assertTrue(service.unavailabilityReason(bed, 1, true).contains("占用"));
    }
}
