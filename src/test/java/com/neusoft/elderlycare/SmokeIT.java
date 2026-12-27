package com.neusoft.elderlycare;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 集成冒烟测试：仅在显式开启 YYZX_IT=true 时运行（CI 用 MySQL 8 服务容器；本地可用独立测试库）。
 * 验证：应用启动 + SchemaUpgrade/DataUpgradeV2/Flyway 迁移、登录鉴权、在住查询口径、动作级权限、
 * 预约入住不占床、门户功能位、附件上传与知情同意文件校验。
 */
@EnabledIfEnvironmentVariable(named = "YYZX_IT", matches = "true")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SmokeIT {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @SuppressWarnings("unchecked")
    private Map<String, Object> data(ResponseEntity<Map> resp) {
        return (Map<String, Object>) resp.getBody().get("data");
    }

    private HttpHeaders auth(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private String login(String username, String password) {
        ResponseEntity<Map> resp = rest.postForEntity("/api/auth/login", Map.of("username", username, "password", password), Map.class);
        assertEquals(200, resp.getStatusCode().value(), "login " + username);
        return String.valueOf(data(resp).get("token"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void bootAndCoreGuards() {
        // 1) 服务可用 + 迁移脚本留有记录（Flyway V3 已执行）
        assertEquals(200, rest.getForEntity("/api/ping", String.class).getStatusCode().value());
        Integer flywayCount = jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1", Integer.class);
        assertNotNull(flywayCount);
        assertTrue(flywayCount >= 1, "flyway history should contain baseline/V3");
        Integer v3 = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'file_asset'", Integer.class);
        assertEquals(1, v3);
        Integer portalCol = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'user' AND column_name = 'portal_flags'", Integer.class);
        assertEquals(1, portalCol);

        // 2) 在住口径与旧数据回填
        Integer stays = jdbc.queryForObject("SELECT COUNT(*) FROM v_active_stay", Integer.class);
        assertNotNull(stays);
        assertTrue(stays > 0);

        String admin = login("admin", "admin");
        ResponseEntity<Map> me = rest.exchange("/api/auth/me", HttpMethod.GET, new HttpEntity<>(auth(admin)), Map.class);
        assertEquals(200, me.getStatusCode().value());
        assertTrue(((Map<String, Object>) me.getBody().get("data")).containsKey("portalFlags"));

        // 3) 动作级权限：系统管理员不能报修（仅主数据权限），质控只读
        ResponseEntity<Map> fault = rest.exchange("/api/ops/faults", HttpMethod.POST,
                new HttpEntity<>(Map.of("bedId", 8, "faultPart", "测试", "description", "集成测试"), auth(admin)), Map.class);
        assertEquals(403, fault.getStatusCode().value());
        String auditor = login("auditor", "123456");
        ResponseEntity<Map> auditRead = rest.exchange("/api/ops/alerts", HttpMethod.GET, new HttpEntity<>(auth(auditor)), Map.class);
        assertEquals(200, auditRead.getStatusCode().value());
        ResponseEntity<Map> auditWrite = rest.exchange("/api/ops/faults", HttpMethod.POST,
                new HttpEntity<>(Map.of("bedId", 8, "faultPart", "测试", "description", "集成测试"), auth(auditor)), Map.class);
        assertEquals(403, auditWrite.getStatusCode().value());

        // 4) 预约入住不占用当前可用床，且不出现在在住列表
        ResponseEntity<Map> beds = rest.exchange("/api/admin/rooms/1001/beds", HttpMethod.GET, new HttpEntity<>(auth(admin)), Map.class);
        List<Map<String, Object>> bedList = (List<Map<String, Object>>) beds.getBody().get("data");
        assertFalse(bedList.isEmpty(), "room 1001 should have a free bed in seed data");
        Integer bedId = ((Number) bedList.get(0).get("id")).intValue();
        LocalDate future = LocalDate.now().plusDays(5);
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("customerName", "集成预约测试");
        body.put("customerSex", 0);
        body.put("idcard", "110105195001010151");
        body.put("bloodType", "A");
        body.put("contactTel", "13800009999");
        body.put("bedId", bedId);
        body.put("roomNo", "1001");
        body.put("checkinDate", future.toString());
        body.put("expirationDate", future.plusYears(1).toString());
        ResponseEntity<Map> created = rest.exchange("/api/admin/customers", HttpMethod.POST, new HttpEntity<>(body, auth(admin)), Map.class);
        assertEquals(200, created.getStatusCode().value(), "reserve future check-in: " + created.getBody());
        Integer newId = ((Number) data(created).get("id")).intValue();
        Map<String, Object> stay = jdbc.queryForMap("SELECT status FROM stay WHERE customer_id = ? ORDER BY id DESC LIMIT 1", newId);
        assertEquals("RESERVED", stay.get("status"));
        ResponseEntity<Map> activeList = rest.exchange("/api/admin/customers", HttpMethod.GET, new HttpEntity<>(auth(admin)), Map.class);
        List<Map<String, Object>> active = (List<Map<String, Object>>) activeList.getBody().get("data");
        assertTrue(active.stream().noneMatch(c -> "集成预约测试".equals(c.get("customerName"))), "reserved stay must not appear in active list");
        ResponseEntity<Map> bedsAfter = rest.exchange("/api/admin/rooms/1001/beds", HttpMethod.GET, new HttpEntity<>(auth(admin)), Map.class);
        List<Map<String, Object>> bedListAfter = (List<Map<String, Object>>) bedsAfter.getBody().get("data");
        assertTrue(bedListAfter.stream().noneMatch(b -> ((Number) b.get("id")).intValue() == bedId), "reserved bed should be locked for others");

        // 5) 门户功能位：老人账号默认仅可呼叫/评价，不可支付；家属账号具备支付位；员工账号不可绑定为家属
        String elder = login("elder_sun", "123456");
        ResponseEntity<Map> elderMe = rest.exchange("/api/auth/me", HttpMethod.GET, new HttpEntity<>(auth(elder)), Map.class);
        List<String> elderFlags = (List<String>) ((Map<String, Object>) elderMe.getBody().get("data")).get("portalFlags");
        assertTrue(elderFlags.contains("call") && elderFlags.contains("evaluate") && !elderFlags.contains("pay"));
        String family = login("family_liu", "123456");
        ResponseEntity<Map> famMe = rest.exchange("/api/auth/me", HttpMethod.GET, new HttpEntity<>(auth(family)), Map.class);
        List<String> famFlags = (List<String>) ((Map<String, Object>) famMe.getBody().get("data")).get("portalFlags");
        assertTrue(famFlags.contains("pay") && famFlags.contains("renew") && famFlags.contains("request"));
        String reception = login("reception", "123456");
        ResponseEntity<Map> badBind = rest.exchange("/api/ops/family-contacts", HttpMethod.POST,
                new HttpEntity<>(Map.of("customerId", 27, "username", "wuwei", "relation", "儿子"), auth(reception)), Map.class);
        assertEquals(400, badBind.getStatusCode().value());

        // 6) 附件上传 + 知情同意签署必须有文件
        byte[] pdf = "%PDF-1.4\n% smoke test\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        org.springframework.util.LinkedMultiValueMap<String, Object> form = new org.springframework.util.LinkedMultiValueMap<>();
        form.add("file", new org.springframework.core.io.ByteArrayResource(pdf) {
            @Override
            public String getFilename() {
                return "consent-smoke.pdf";
            }
        });
        form.add("bizType", "CONSENT");
        HttpHeaders multipart = new HttpHeaders();
        multipart.setBearerAuth(reception);
        multipart.setContentType(MediaType.MULTIPART_FORM_DATA);
        ResponseEntity<Map> uploaded = rest.exchange("/api/ops/files", HttpMethod.POST, new HttpEntity<>(form, multipart), Map.class);
        assertEquals(200, uploaded.getStatusCode().value(), "upload file: " + uploaded.getBody());
        String fileUrl = String.valueOf(data(uploaded).get("url"));
        assertTrue(fileUrl.startsWith("/uploads/"));
        ResponseEntity<Map> noFile = rest.exchange("/api/ops/consents", HttpMethod.POST,
                new HttpEntity<>(Map.of("customerId", 27, "consentType", "入住知情同意", "title", "集成测试同意书", "status", "已签署", "signedBy", "家属"), auth(reception)), Map.class);
        assertEquals(400, noFile.getStatusCode().value(), "signed consent without file must be rejected");
        ResponseEntity<Map> withFile = rest.exchange("/api/ops/consents", HttpMethod.POST,
                new HttpEntity<>(Map.of("customerId", 27, "consentType", "入住知情同意", "title", "集成测试同意书", "status", "已签署", "signedBy", "家属", "fileUrl", fileUrl), auth(reception)), Map.class);
        assertEquals(200, withFile.getStatusCode().value(), "signed consent with file: " + withFile.getBody());
        ResponseEntity<byte[]> staticFile = rest.getForEntity(fileUrl, byte[].class);
        assertEquals(200, staticFile.getStatusCode().value());
    }
}
