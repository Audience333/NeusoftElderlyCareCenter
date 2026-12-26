package com.neusoft.elderlycare.util;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.neusoft.elderlycare.common.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 轻量 JWT 工具（HS256）
 */
@Component
public class JwtUtil {

    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Value("${app.jwt.secret:NeusoftElderlyCareCenter@2024#JwtSecretKey}")
    private String secret;

    @Value("${app.jwt.expire-hours:24}")
    private long expireHours;

    public String generateToken(Integer userId, String username) {
        try {
            Map<String, Object> header = new LinkedHashMap<>();
            header.put("alg", "HS256");
            header.put("typ", "JWT");

            long now = System.currentTimeMillis() / 1000;
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("uid", userId);
            payload.put("username", username);
            payload.put("iat", now);
            payload.put("exp", now + expireHours * 3600);

            String h = URL_ENCODER.encodeToString(MAPPER.writeValueAsBytes(header));
            String p = URL_ENCODER.encodeToString(MAPPER.writeValueAsBytes(payload));
            String signature = sign(h + "." + p);
            return h + "." + p + "." + signature;
        } catch (Exception e) {
            throw new BusinessException(500, "生成登录令牌失败");
        }
    }

    public Integer parseUserId(String token) {
        if (token == null || token.isBlank()) {
            throw new BusinessException(401, "未登录或登录已过期");
        }
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) {
                throw new BusinessException(401, "登录令牌格式不正确");
            }
            String expected = sign(parts[0] + "." + parts[1]);
            if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                    parts[2].getBytes(StandardCharsets.UTF_8))) {
                throw new BusinessException(401, "登录令牌签名校验失败");
            }
            Map<String, Object> payload = MAPPER.readValue(URL_DECODER.decode(parts[1]),
                    new TypeReference<HashMap<String, Object>>() {
                    });
            Object exp = payload.get("exp");
            long expireAt = exp == null ? 0 : ((Number) exp).longValue();
            if (expireAt < System.currentTimeMillis() / 1000) {
                throw new BusinessException(401, "登录已过期，请重新登录");
            }
            Object uid = payload.get("uid");
            if (uid == null) {
                throw new BusinessException(401, "登录令牌缺少用户信息");
            }
            return ((Number) uid).intValue();
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(401, "登录令牌无效");
        }
    }

    private String sign(String content) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] bytes = mac.doFinal(content.getBytes(StandardCharsets.UTF_8));
        return URL_ENCODER.encodeToString(bytes);
    }
}
