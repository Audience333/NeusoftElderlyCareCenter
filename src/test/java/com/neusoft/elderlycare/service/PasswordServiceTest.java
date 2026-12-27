package com.neusoft.elderlycare.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordServiceTest {

    private final PasswordService service = new PasswordService();

    @Test
    void hashesAndMatches() {
        String hash = service.hash("Abcd1234");
        assertTrue(service.isHashed(hash));
        assertNotEquals("Abcd1234", hash);
        assertTrue(service.matches("Abcd1234", hash));
        assertFalse(service.matches("wrong", hash));
        // 历史明文密码兼容匹配（登录成功后会被升级）
        assertTrue(service.matches("123456", "123456"));
    }

    @Test
    void strengthAndTempPassword() {
        assertTrue(service.isStrong("Abcd1234"));
        assertFalse(service.isStrong("12345678"));
        assertFalse(service.isStrong("abcdefgh"));
        assertFalse(service.isStrong("Ab1"));
        assertFalse(service.isStrong(null));
        String temp = service.tempPassword();
        assertTrue(temp.length() >= 8);
        assertFalse(service.isHashed(temp));
    }
}
