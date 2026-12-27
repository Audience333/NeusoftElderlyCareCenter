package com.neusoft.elderlycare.controller;

import com.neusoft.elderlycare.common.BusinessException;
import com.neusoft.elderlycare.common.Result;
import com.neusoft.elderlycare.common.RowUtil;
import com.neusoft.elderlycare.util.UserContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 业务附件上传（知情同意书、合同、故障照片等）：保存到 app.upload-dir，登记 file_asset，返回可访问地址 /uploads/{uuid}.{ext}
 * 仅允许 pdf/jpg/jpeg/png/doc/docx，单文件不超过 10MB；访问需登录任意账号（路径前缀在 /api/** 之外，由 Caddy 直接透传）。
 */
@RestController
@RequestMapping("/api/ops")
public class FileController {

    private static final List<String> EXT_WHITELIST = List.of("pdf", "jpg", "jpeg", "png", "doc", "docx");
    private static final long MAX_SIZE = 10L * 1024 * 1024;

    private final JdbcTemplate jdbc;

    @Value("${app.upload-dir:./uploads}")
    private String uploadDir;

    public FileController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @PostMapping("/files")
    public Result<Map<String, Object>> upload(@RequestParam("file") MultipartFile file,
                                              @RequestParam(required = false) String bizType) {
        if (file == null || file.isEmpty()) throw new BusinessException(400, "请选择要上传的文件");
        if (file.getSize() > MAX_SIZE) throw new BusinessException(400, "文件不能超过 10MB");
        String original = StringUtils.hasText(file.getOriginalFilename()) ? file.getOriginalFilename() : "file";
        original = original.replace('\\', '/');
        original = original.substring(original.lastIndexOf('/') + 1);
        if (original.length() > 200) original = original.substring(original.length() - 200);
        String ext = original.contains(".") ? original.substring(original.lastIndexOf('.') + 1).toLowerCase() : "";
        if (!EXT_WHITELIST.contains(ext)) throw new BusinessException(400, "仅支持 pdf/jpg/jpeg/png/doc/docx 格式的附件");
        String stored = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        try {
            Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
            Files.createDirectories(dir);
            file.transferTo(dir.resolve(stored));
        } catch (Exception e) {
            throw new BusinessException(500, "附件保存失败：" + e.getMessage());
        }
        UserContext.LoginUser user = UserContext.require();
        String url = "/uploads/" + stored;
        jdbc.update("INSERT INTO file_asset(original_name, stored_name, url, content_type, size_bytes, biz_type, uploaded_by, uploaded_by_name) VALUES(?,?,?,?,?,?,?,?)",
                original, stored, url, file.getContentType(), file.getSize(), StringUtils.hasText(bizType) ? bizType.trim() : "GENERAL",
                user.getId(), user.getNickname());
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("name", original);
        result.put("url", url);
        result.put("size", file.getSize());
        return Result.ok("附件上传成功", result);
    }

    @GetMapping("/files")
    public Result<List<Map<String, Object>>> files(@RequestParam(required = false) String bizType) {
        if (StringUtils.hasText(bizType)) {
            return Result.ok(RowUtil.normalize(jdbc.queryForList(
                    "SELECT id, original_name AS name, url, content_type AS contentType, size_bytes AS size, biz_type AS bizType, uploaded_by_name AS uploadedByName, uploaded_at AS uploadedAt FROM file_asset WHERE biz_type = ? ORDER BY id DESC LIMIT 100", bizType.trim())));
        }
        return Result.ok(RowUtil.normalize(jdbc.queryForList(
                "SELECT id, original_name AS name, url, content_type AS contentType, size_bytes AS size, biz_type AS bizType, uploaded_by_name AS uploadedByName, uploaded_at AS uploadedAt FROM file_asset ORDER BY id DESC LIMIT 100")));
    }
}
