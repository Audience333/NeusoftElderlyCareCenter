package com.neusoft.elderlycare.service;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/**
 * 密码哈希与校验。历史明文密码在登录成功时自动升级为 BCrypt。
 */
@Component
public class PasswordService {

    private static final String PREFIX = "$2a$";
    private static final String TEMP_CHARS = "ABCDEFGHJKMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789";

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(10);
    private final SecureRandom random = new SecureRandom();

    public String hash(String raw) {
        return encoder.encode(raw);
    }

    public boolean isHashed(String stored) {
        return stored != null && stored.startsWith(PREFIX) || (stored != null && stored.startsWith("$2b$")) || (stored != null && stored.startsWith("$2y$"));
    }

    public boolean matches(String raw, String stored) {
        if (raw == null || stored == null) {
            return false;
        }
        if (isHashed(stored)) {
            return encoder.matches(raw, stored);
        }
        return raw.equals(stored);
    }

    public String tempPassword() {
        StringBuilder sb = new StringBuilder(10);
        for (int i = 0; i < 10; i++) {
            sb.append(TEMP_CHARS.charAt(random.nextInt(TEMP_CHARS.length())));
        }
        return sb.toString();
    }

    /** 密码强度：至少 8 位，包含字母和数字 */
    public boolean isStrong(String raw) {
        return raw != null && raw.length() >= 8 && raw.matches(".*[A-Za-z].*") && raw.matches(".*\\d.*");
    }
}
