#!/usr/bin/env bash
# 线上数据库定时备份脚本（由 backup-db.timer / cron 调用）
# 用法：bash backup-db.sh [环境文件，默认 /srv/elderly-care/.env]
# 行为：读取 Spring 数据源配置 -> mysqldump（单事务、一致快照、不含表空间）-> gzip -> 校验 -> 清理 14 天前备份
# 注意：.env 由 systemd EnvironmentFile 读取，URL 中的 '&' 不能直接用 shell source，这里按行原样解析。
set -euo pipefail
ENV_FILE="${1:-/srv/elderly-care/.env}"
BACKUP_DIR="${BACKUP_DIR:-/root/backups}"
KEEP_DAYS="${KEEP_DAYS:-14}"

read_env() { grep -m1 "^$1=" "$ENV_FILE" | cut -d= -f2- | tr -d '\r'; }
DB_USER="$(read_env SPRING_DATASOURCE_USERNAME)"
DB_PASS="$(read_env SPRING_DATASOURCE_PASSWORD)"
JDBC_URL="$(read_env SPRING_DATASOURCE_URL)"
[ -n "$JDBC_URL" ] || { echo "SPRING_DATASOURCE_URL 为空，无法备份"; exit 1; }
URL_NO_QUERY="${JDBC_URL%%\?*}"
DB_NAME="${URL_NO_QUERY##*/}"
HOST_PART="${URL_NO_QUERY#jdbc:mysql://}"
DB_HOST="${HOST_PART%%[:/]*}"
[ -n "$DB_HOST" ] || DB_HOST="127.0.0.1"
[ -n "$DB_NAME" ] || { echo "无法解析数据库名"; exit 1; }

mkdir -p "$BACKUP_DIR"
STAMP="$(date +%Y%m%d-%H%M%S)"
OUT="$BACKUP_DIR/${DB_NAME}_${STAMP}.sql.gz"
TMP="$OUT.tmp"

MYSQL_PWD="$DB_PASS" mysqldump -h "$DB_HOST" -u"$DB_USER" \
  --single-transaction --no-tablespaces --default-character-set=utf8mb4 "$DB_NAME" 2>/dev/null | gzip -9 > "$TMP"
gzip -t "$TMP"
mv "$TMP" "$OUT"
SIZE="$(stat -c '%s' "$OUT")"

# 写入系统备份台账（若 backup_record 表存在则记录；失败不影响备份文件本身）
MYSQL_PWD="$DB_PASS" mysql -h "$DB_HOST" -u"$DB_USER" "$DB_NAME" 2>/dev/null <<SQL || true
INSERT INTO backup_record (backup_type, file_path, size_mb, status, operator_name, remark)
SELECT 'AUTO_DAILY', '$OUT', ROUND($SIZE / 1024 / 1024, 2), '成功', 'backup-db.sh', '定时备份 ${DB_NAME}@${STAMP}'
FROM DUAL WHERE EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'backup_record');
SQL

find "$BACKUP_DIR" -maxdepth 1 -name "${DB_NAME}_*.sql.gz" -mtime +"$KEEP_DAYS" -delete
echo "backup ok: $OUT ($SIZE bytes)"
