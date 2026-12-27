package com.neusoft.elderlycare.common;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

/**
 * 中国大陆 18 位居民身份证校验（格式、出生日期、校验位）。
 */
public final class IdCardUtil {

    private static final int[] WEIGHTS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    private static final char[] CHECK_CODES = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};
    private static final DateTimeFormatter BIRTH = DateTimeFormatter.ofPattern("uuuuMMdd")
            .withResolverStyle(ResolverStyle.STRICT);

    private IdCardUtil() {
    }

    public static boolean isValid(String idcard) {
        if (idcard == null) {
            return false;
        }
        String id = idcard.trim().toUpperCase();
        if (!id.matches("^[1-9]\\d{5}(18|19|20)\\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])\\d{3}[0-9X]$")) {
            return false;
        }
        try {
            LocalDate.parse(id.substring(6, 14), BIRTH);
        } catch (DateTimeParseException e) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 17; i++) {
            sum += (id.charAt(i) - '0') * WEIGHTS[i];
        }
        return CHECK_CODES[sum % 11] == id.charAt(17);
    }

    public static LocalDate birthdayOf(String idcard) {
        if (!isValid(idcard)) {
            return null;
        }
        return LocalDate.parse(idcard.trim().substring(6, 14), BIRTH);
    }

    public static Integer genderOf(String idcard) {
        if (!isValid(idcard)) {
            return null;
        }
        // 顺序码第 17 位：奇数为男(0)，偶数为女(1)，与 customer_sex 字典一致
        return (idcard.trim().charAt(16) - '0') % 2 == 1 ? 0 : 1;
    }

    public static String normalize(String idcard) {
        return idcard == null ? null : idcard.trim().toUpperCase();
    }
}
