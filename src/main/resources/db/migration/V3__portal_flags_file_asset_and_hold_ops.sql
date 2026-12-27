-- V3：门户功能位、附件表、索引与保留床位自动处理字段
-- 执行时机：DataUpgradeV2（V2 基线与回填）之后，由 FlywayUpgrade 执行；所有语句幂等（可重复运行）

-- 1) user.portal_flags：门户账号（家属/老人）功能位，逗号分隔：view,pay,renew,request,ticket,call,evaluate
SET @ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE `user` ADD COLUMN `portal_flags` varchar(160) NULL COMMENT ''门户功能位，逗号分隔：view,pay,renew,request,ticket,call,evaluate''',
  'SELECT 1')
  FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'user' AND column_name = 'portal_flags');
PREPARE fw_stmt FROM @ddl; EXECUTE fw_stmt; DEALLOCATE PREPARE fw_stmt;

UPDATE `user` SET portal_flags = 'view,pay,renew,request,ticket,call,evaluate' WHERE role_id = 3 AND (portal_flags IS NULL OR portal_flags = '');
UPDATE `user` SET portal_flags = 'view,call,evaluate' WHERE role_id = 13 AND (portal_flags IS NULL OR portal_flags = '');

-- 2) 附件表：知情同意书、合同、故障照片等统一登记，文件存放于 app.upload-dir
CREATE TABLE IF NOT EXISTS file_asset (
  id BIGINT NOT NULL AUTO_INCREMENT,
  original_name VARCHAR(255) NOT NULL,
  stored_name VARCHAR(120) NOT NULL,
  url VARCHAR(300) NOT NULL,
  content_type VARCHAR(100) NULL,
  size_bytes BIGINT NOT NULL DEFAULT 0,
  biz_type VARCHAR(30) NULL,
  uploaded_by INT NULL,
  uploaded_by_name VARCHAR(50) NULL,
  uploaded_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_file_stored (stored_name),
  KEY idx_file_biz (biz_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 3) 保留床位到期自动处理记录字段
SET @ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE `bed_hold` ADD COLUMN `auto_action` varchar(30) NULL COMMENT ''到期自动动作：AUTO_RELEASE/AUTO_CHECKOUT_REQUEST''',
  'SELECT 1')
  FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'bed_hold' AND column_name = 'auto_action');
PREPARE fw_stmt FROM @ddl; EXECUTE fw_stmt; DEALLOCATE PREPARE fw_stmt;

-- 4) 常用查询索引
SET @ddl = (SELECT IF(COUNT(*) = 0,
  'CREATE INDEX idx_ftx_type_time ON finance_transaction (txn_type, occurred_at)',
  'SELECT 1')
  FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 'finance_transaction' AND index_name = 'idx_ftx_type_time');
PREPARE fw_stmt FROM @ddl; EXECUTE fw_stmt; DEALLOCATE PREPARE fw_stmt;

SET @ddl = (SELECT IF(COUNT(*) = 0,
  'CREATE INDEX idx_nr_stay_time ON nurserecord (stay_id, nursing_time)',
  'SELECT 1')
  FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 'nurserecord' AND index_name = 'idx_nr_stay_time');
PREPARE fw_stmt FROM @ddl; EXECUTE fw_stmt; DEALLOCATE PREPARE fw_stmt;

SET @ddl = (SELECT IF(COUNT(*) = 0,
  'CREATE INDEX idx_hold_stay_status ON bed_hold (stay_id, status)',
  'SELECT 1')
  FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 'bed_hold' AND index_name = 'idx_hold_stay_status');
PREPARE fw_stmt FROM @ddl; EXECUTE fw_stmt; DEALLOCATE PREPARE fw_stmt;
