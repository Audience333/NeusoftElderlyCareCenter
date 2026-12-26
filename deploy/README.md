# 生产部署说明（care.audience.ink）

## 线上地址

- 系统入口：<https://care.audience.ink/>
- 服务自检：<https://care.audience.ink/api/ping>

## 服务器结构

- 阿里云 ECS（Ubuntu 24.04），由既有 Caddy 统一提供 HTTPS
- 后端：Spring Boot 可执行 jar，systemd 服务名 `elderly-care.service`
  - 程序目录：`/srv/elderly-care/app.jar`
  - 运行用户：`elderly`
  - 监听：`127.0.0.1:18088`（不对公网开放）
  - JVM 参数：`-Xms256m -Xmx512m`
  - 生产环境变量：`/srv/elderly-care/.env`（`chmod 600`，仅保存在服务器，不提交 Git）
- 数据库：本机 MySQL 8.0，库名 `yyzx`，专用账号 `yyzx_user`（仅允许本机访问）
- 反向代理：Caddy `care.audience.ink → 127.0.0.1:18088`，自动申请并续期 Let's Encrypt 证书
- 前端静态文件已随 jar 打包在 `src/main/resources/static`，无需单独部署 Node/Nginx 站点

## 更新发布流程

```powershell
cd E:\NeusoftElderlyCareCenter
mvn -DskipTests package
scp -i <SSH私钥路径> target\elderly-care-center-1.0.0.jar root@<服务器IP>:/tmp/elderly-care-center.jar
ssh -i <SSH私钥路径> root@<服务器IP> `
  "cp /tmp/elderly-care-center.jar /srv/elderly-care/app.jar && chown elderly:elderly /srv/elderly-care/app.jar && systemctl restart elderly-care && systemctl is-active elderly-care"
```

> Windows OpenSSH 若提示私钥权限过宽，可使用 Git Bash 或通过 `icacls` 收紧私钥权限后再执行。服务器 IP 与 SSH 私钥不写入本仓库。
> 首次部署由 `SchemaUpgrade` 自动完成扩展表结构、扩展角色/菜单/演示账号与演示数据初始化，重复启动幂等。

## Caddy 配置

见 `deploy/Caddyfile.care.audience.ink`。修改前先备份 `/etc/caddy/Caddyfile`，再用 `caddy validate` 验证并 `systemctl reload caddy`。

## 说明

- `yyzx.sql` 为课程提供的初始数据库脚本；应用启动后会自动升级到最新扩展结构与演示数据。
- 敏感配置（数据库密码、JWT 密钥）只存在于服务器 `/srv/elderly-care/.env`，仓库中不包含任何生产密钥。
