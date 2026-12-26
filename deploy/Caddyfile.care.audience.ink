# 追加到 /etc/caddy/Caddyfile 后执行：
#   caddy validate --config /etc/caddy/Caddyfile
#   systemctl reload caddy

care.audience.ink {
    encode zstd gzip
    reverse_proxy 127.0.0.1:18088
    header {
        Strict-Transport-Security "max-age=31536000; includeSubDomains"
    }
}
