package com.neusoft.elderlycare.config;

import com.neusoft.elderlycare.service.PasswordService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * V2 结构升级（面向真实项目的五阶段优化，全部幂等）：
 *  - 入住周期 stay / 床位唯一占用 / 生效日 / 结算单 / 资金流水 / 出账
 *  - 护理权益快照与执行留痕 / 医嘱-给药-批次库存
 *  - 动作级权限表与角色授权 / 账号安全字段
 *  - 旧数据回填（stay、床位占用、权益、财务流水、药品批次、密码哈希）
 */
@Component
@Order(2)
public class DataUpgradeV2 implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataUpgradeV2.class);

    private final JdbcTemplate jdbc;
    private final PasswordService passwordService;

    public DataUpgradeV2(JdbcTemplate jdbc, PasswordService passwordService) {
        this.jdbc = jdbc;
        this.passwordService = passwordService;
    }

    @Override
    public void run(String... args) {
        step("密码列扩容", this::widenPasswordColumn);
        step("创建 V2 表", this::createTables);
        step("V2 字段与索引", this::upgradeColumns);
        step("创建视图", this::createViews);
        step("种子权限", this::seedPermissions);
        step("种子菜单", this::seedMenus);
        step("护理级别月费", this::seedNurseLevelFees);
        step("回填入住周期", this::backfillStays);
        step("回填业务外键", this::backfillLinks);
        step("回填护理权益", this::backfillEntitlements);
        step("迁移财务流水", this::migrateFinance);
        step("初始化药品批次", this::seedMedicineBatches);
        step("标记历史申请已执行", this::markLegacyApplied);
        step("升级密码哈希", this::hashPasswords);
        log.info("V2 结构与数据升级（五阶段优化）检查完成");
    }

    private void step(String name, Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            log.error("V2 升级步骤【{}】失败: {}", name, e.getMessage(), e);
        }
    }

    // ===================== 账号 =====================

    private void widenPasswordColumn() {
        jdbc.execute("ALTER TABLE `user` MODIFY COLUMN `password` VARCHAR(100) NOT NULL COMMENT '密码（BCrypt 哈希）'");
    }

    private void hashPasswords() {
        List<Map<String, Object>> users = jdbc.queryForList("SELECT id, password FROM `user` WHERE is_deleted = 0");
        int changed = 0;
        for (Map<String, Object> u : users) {
            Object pwd = u.get("password");
            if (pwd == null || passwordService.isHashed(String.valueOf(pwd))) {
                continue;
            }
            jdbc.update("UPDATE `user` SET password = ? WHERE id = ?", passwordService.hash(String.valueOf(pwd)), u.get("id"));
            changed++;
        }
        if (changed > 0) {
            log.info("已将 {} 个账号的明文密码升级为 BCrypt 哈希", changed);
        }
    }

    // ===================== 建表 =====================

    private void createTables() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS permission (
                  id INT NOT NULL AUTO_INCREMENT,
                  code VARCHAR(80) NOT NULL,
                  name VARCHAR(80) NOT NULL,
                  type VARCHAR(10) NOT NULL DEFAULT 'API',
                  module VARCHAR(30) NULL,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_perm_code (code)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS role_permission (
                  role_id INT NOT NULL,
                  permission_id INT NOT NULL,
                  PRIMARY KEY (role_id, permission_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS stay (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  stay_no VARCHAR(40) NOT NULL,
                  customer_id INT NOT NULL,
                  status VARCHAR(20) NOT NULL,
                  stay_type VARCHAR(20) NOT NULL DEFAULT 'LONG_TERM',
                  planned_checkin_date DATE NOT NULL,
                  actual_checkin_date DATE NULL,
                  planned_checkout_date DATE NULL,
                  actual_checkout_date DATE NULL,
                  level_id INT NULL,
                  primary_worker_id INT NULL,
                  contract_id INT NULL,
                  admission_source VARCHAR(50) NULL,
                  checkout_type TINYINT NULL,
                  checkout_reason VARCHAR(200) NULL,
                  current_bed_id INT NULL,
                  status_before_hold VARCHAR(20) NULL,
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_stay_no (stay_no),
                  KEY idx_stay_customer_status (customer_id, status),
                  KEY idx_stay_status (status)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS stay_status_log (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  stay_id BIGINT NOT NULL,
                  old_status VARCHAR(20) NULL,
                  new_status VARCHAR(20) NOT NULL,
                  reason VARCHAR(255) NULL,
                  operator_id INT NULL,
                  operator_name VARCHAR(50) NULL,
                  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  KEY idx_ssl_stay (stay_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS finance_transaction (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  txn_no VARCHAR(40) NOT NULL,
                  stay_id BIGINT NULL,
                  customer_id INT NULL,
                  bill_id BIGINT NULL,
                  txn_type VARCHAR(20) NOT NULL COMMENT 'BILL_PAYMENT/BILL_REFUND/DEPOSIT_IN/DEPOSIT_DEDUCT/DEPOSIT_REFUND/ADJUST',
                  amount DECIMAL(12,2) NOT NULL COMMENT '带符号：收入为正，支出为负',
                  method VARCHAR(30) NOT NULL DEFAULT '现金',
                  channel VARCHAR(20) NOT NULL DEFAULT 'STAFF',
                  ref_no VARCHAR(80) NULL,
                  reversed TINYINT NOT NULL DEFAULT 0,
                  operator_id INT NULL,
                  operator_name VARCHAR(50) NULL,
                  occurred_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  remark VARCHAR(255) NULL,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_txn_no (txn_no),
                  UNIQUE KEY uk_txn_ref (ref_no),
                  KEY idx_txn_stay (stay_id),
                  KEY idx_txn_bill (bill_id),
                  KEY idx_txn_type_time (txn_type, occurred_at)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS finance_bill_item (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  bill_id BIGINT NOT NULL,
                  fee_type VARCHAR(30) NOT NULL,
                  description VARCHAR(200) NULL,
                  quantity DECIMAL(10,2) NOT NULL DEFAULT 1,
                  unit_price DECIMAL(12,2) NOT NULL DEFAULT 0,
                  amount DECIMAL(12,2) NOT NULL,
                  source_type VARCHAR(30) NULL,
                  source_id BIGINT NULL,
                  PRIMARY KEY (id),
                  KEY idx_item_bill (bill_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS billing_run (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  period VARCHAR(20) NOT NULL,
                  status VARCHAR(20) NOT NULL,
                  generated_count INT NOT NULL DEFAULT 0,
                  skipped_count INT NOT NULL DEFAULT 0,
                  total_amount DECIMAL(12,2) NOT NULL DEFAULT 0,
                  started_at DATETIME NOT NULL,
                  finished_at DATETIME NULL,
                  operator_name VARCHAR(50) NULL,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS checkout_settlement (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  stay_id BIGINT NOT NULL,
                  backdown_id INT NULL,
                  status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/READY/SETTLED/CANCELLED',
                  checkout_date DATE NOT NULL,
                  checkout_type TINYINT NOT NULL DEFAULT 0,
                  final_bill_id BIGINT NULL,
                  deposit_in_total DECIMAL(12,2) NOT NULL DEFAULT 0,
                  deposit_deduction DECIMAL(12,2) NOT NULL DEFAULT 0,
                  deposit_refund DECIMAL(12,2) NOT NULL DEFAULT 0,
                  arrears_amount DECIMAL(12,2) NOT NULL DEFAULT 0,
                  care_conversion_note VARCHAR(500) NULL,
                  belongings_note VARCHAR(500) NULL,
                  medicine_return_note VARCHAR(500) NULL,
                  handover_signer VARCHAR(50) NULL,
                  settled_by VARCHAR(50) NULL,
                  settled_at DATETIME NULL,
                  remark VARCHAR(500) NULL,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_settlement_stay (stay_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS care_level_change (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  stay_id BIGINT NULL,
                  customer_id INT NOT NULL,
                  from_level_id INT NULL,
                  to_level_id INT NULL,
                  operator_id INT NULL,
                  operator_name VARCHAR(50) NULL,
                  remark VARCHAR(255) NULL,
                  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  KEY idx_clc_customer (customer_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS medical_order (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  stay_id BIGINT NOT NULL,
                  customer_id INT NOT NULL,
                  medicine_id INT NOT NULL,
                  dose VARCHAR(50) NOT NULL,
                  dose_unit VARCHAR(20) NULL,
                  route VARCHAR(20) NULL,
                  frequency_code VARCHAR(20) NOT NULL,
                  start_date DATE NOT NULL,
                  end_date DATE NULL,
                  prescriber_id INT NULL,
                  prescriber_name VARCHAR(50) NOT NULL,
                  signed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/STOPPED',
                  stop_reason VARCHAR(255) NULL,
                  reviewed_by INT NULL,
                  reviewed_by_name VARCHAR(50) NULL,
                  reviewed_at DATETIME NULL,
                  review_status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
                  review_remark VARCHAR(255) NULL,
                  remark VARCHAR(255) NULL,
                  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  KEY idx_mo_stay (stay_id, status),
                  KEY idx_mo_review (review_status)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS medication_schedule (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  order_id BIGINT NOT NULL,
                  stay_id BIGINT NOT NULL,
                  customer_id INT NOT NULL,
                  medicine_id INT NOT NULL,
                  plan_time DATETIME NOT NULL,
                  dose VARCHAR(50) NULL,
                  status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/ADMINISTERED/MISSED/REFUSED/CANCELLED',
                  executed_by INT NULL,
                  executed_name VARCHAR(50) NULL,
                  executed_at DATETIME NULL,
                  checker_id INT NULL,
                  checker_name VARCHAR(50) NULL,
                  batch_id BIGINT NULL,
                  batch_no VARCHAR(50) NULL,
                  remark VARCHAR(255) NULL,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_schedule_order_time (order_id, plan_time),
                  KEY idx_schedule_time (plan_time, status)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS medicine_batch (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  medicine_id INT NOT NULL,
                  batch_no VARCHAR(50) NOT NULL,
                  expiry_date DATE NOT NULL,
                  qty_on_hand INT NOT NULL DEFAULT 0,
                  unit_cost DECIMAL(12,2) NULL,
                  received_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_batch (medicine_id, batch_no)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS medicine_stock_txn (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  batch_id BIGINT NULL,
                  medicine_id INT NOT NULL,
                  txn_type VARCHAR(20) NOT NULL COMMENT 'IN/OUT/ADJUST/SCRAP',
                  quantity INT NOT NULL,
                  ref_type VARCHAR(20) NULL,
                  ref_id BIGINT NULL,
                  operator_id INT NULL,
                  operator_name VARCHAR(50) NULL,
                  occurred_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  remark VARCHAR(255) NULL,
                  PRIMARY KEY (id),
                  KEY idx_mst_medicine (medicine_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
    }

    // ===================== 字段与索引 =====================

    private void upgradeColumns() {
        // 账号
        addColumn("user", "must_change_password", "tinyint NOT NULL DEFAULT 0 COMMENT '首次登录/重置后必须修改密码'");
        addColumn("user", "account_type", "varchar(20) NOT NULL DEFAULT 'STAFF' COMMENT 'STAFF/GUARDIAN/ELDER'");
        jdbc.update("UPDATE `user` SET account_type = 'GUARDIAN' WHERE role_id = 3 AND account_type = 'STAFF'");
        jdbc.update("UPDATE `user` SET account_type = 'ELDER' WHERE role_id = 13 AND account_type = 'STAFF'");

        // 床位与占用
        addColumn("bed", "current_stay_id", "bigint NULL COMMENT '当前占用/外出的入住周期'");
        addColumn("bed", "hold_expire_date", "date NULL COMMENT '被预约/保留锁定到的日期'");
        addIndex("bed", "uk_bed_current_stay", "UNIQUE KEY uk_bed_current_stay (current_stay_id)");
        addColumn("beddetails", "stay_id", "bigint NULL COMMENT '入住周期'");
        addColumn("beddetails", "status", "varchar(10) NOT NULL DEFAULT 'ENDED' COMMENT 'RESERVED/ACTIVE/ENDED'");
        addColumn("beddetails", "end_reason", "varchar(30) NULL COMMENT 'CHECKOUT/SWAP/FAULT_TRANSFER/RESERVATION_CANCEL'");
        addColumn("beddetails", "created_by", "int NULL");
        addIndex("beddetails", "idx_beddetails_stay", "KEY idx_beddetails_stay (stay_id, status)");
        addIndex("beddetails", "idx_beddetails_bed", "KEY idx_beddetails_bed (bed_id, status)");

        // 外出/退住：生效日
        addColumn("outward", "stay_id", "bigint NULL");
        addColumn("outward", "effective_date", "date NULL COMMENT '生效日期'");
        addColumn("outward", "executed_at", "datetime NULL COMMENT '状态迁移执行时间'");
        addColumn("outward", "executed_by", "varchar(50) NULL");
        addColumn("outward", "cancel_reason", "varchar(200) NULL");
        addColumn("backdown", "stay_id", "bigint NULL");
        addColumn("backdown", "effective_date", "date NULL");
        addColumn("backdown", "executed_at", "datetime NULL");
        addColumn("backdown", "executed_by", "varchar(50) NULL");
        addColumn("backdown", "cancel_reason", "varchar(200) NULL");
        addIndex("outward", "idx_outward_stay", "KEY idx_outward_stay (stay_id)");
        addIndex("backdown", "idx_backdown_stay", "KEY idx_backdown_stay (stay_id)");

        // 保留床位
        addColumn("bed_hold", "stay_id", "bigint NULL");
        addColumn("bed_hold", "bill_id", "bigint NULL");
        addColumn("bed_hold", "released_by", "varchar(50) NULL");

        // 财务
        addColumn("finance_bill", "stay_id", "bigint NULL");
        addColumn("finance_bill", "source", "varchar(30) NOT NULL DEFAULT 'MANUAL'");
        addColumn("finance_bill", "period_start", "date NULL");
        addColumn("finance_bill", "period_end", "date NULL");
        addColumn("finance_bill", "version", "int NOT NULL DEFAULT 0");
        addColumn("finance_bill", "billing_key", "varchar(100) NULL");
        addIndex("finance_bill", "uk_bill_key", "UNIQUE KEY uk_bill_key (billing_key)");
        addIndex("finance_bill", "idx_bill_stay", "KEY idx_bill_stay (stay_id)");
        addColumn("finance_refund", "txn_id", "bigint NULL");
        addColumn("finance_refund", "executed_by", "varchar(50) NULL");
        addColumn("finance_refund", "executed_at", "datetime NULL");

        // 护理
        addColumn("nurselevel", "monthly_fee", "decimal(10,2) NULL COMMENT '护理级别月费'");
        addColumn("customernurseitem", "stay_id", "bigint NULL");
        addColumn("customernurseitem", "item_name_snapshot", "varchar(80) NULL");
        addColumn("customernurseitem", "unit_price_snapshot", "varchar(55) NULL");
        addColumn("customernurseitem", "execution_cycle_snapshot", "varchar(20) NULL");
        addColumn("customernurseitem", "execution_times_snapshot", "varchar(20) NULL");
        addColumn("customernurseitem", "total_qty", "int NULL");
        addColumn("customernurseitem", "used_qty", "int NOT NULL DEFAULT 0");
        addColumn("customernurseitem", "source", "varchar(20) NOT NULL DEFAULT 'LEVEL' COMMENT 'LEVEL/PURCHASE/NURSE_ADD/GOODWILL/CONVERT'");
        addColumn("customernurseitem", "source_bill_id", "bigint NULL");
        addColumn("customernurseitem", "valid_from", "date NULL");
        addColumn("customernurseitem", "valid_to", "date NULL");
        addColumn("customernurseitem", "status", "varchar(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/VOID/REFUNDED/CONVERTED'");
        addIndex("customernurseitem", "idx_cni_stay", "KEY idx_cni_stay (stay_id)");

        addColumn("nurserecord", "stay_id", "bigint NULL");
        addColumn("nurserecord", "entitlement_id", "bigint NULL");
        addColumn("nurserecord", "record_no", "varchar(40) NULL");
        addColumn("nurserecord", "status", "varchar(16) NOT NULL DEFAULT 'VALID' COMMENT 'VALID/VOIDED'");
        addColumn("nurserecord", "task_id", "bigint NULL");
        addColumn("nurserecord", "is_backfill", "tinyint NOT NULL DEFAULT 0");
        addColumn("nurserecord", "void_reason", "varchar(255) NULL");
        addColumn("nurserecord", "voided_by", "varchar(50) NULL");
        addColumn("nurserecord", "voided_at", "datetime NULL");
        addColumn("nurserecord", "idempotency_key", "varchar(80) NULL");
        addIndex("nurserecord", "idx_nr_entitlement", "KEY idx_nr_entitlement (entitlement_id, status)");
        addIndex("nurserecord", "idx_nr_stay", "KEY idx_nr_stay (stay_id)");

        addColumn("care_task", "stay_id", "bigint NULL");
        addColumn("care_task", "entitlement_id", "bigint NULL");
        addColumn("care_task", "quantity", "int NOT NULL DEFAULT 1");
        addColumn("care_plan", "stay_id", "bigint NULL");

        // 药事
        addColumn("medication_plan", "stay_id", "bigint NULL");
        addColumn("medication_plan", "order_id", "bigint NULL");
        addColumn("medication_record", "schedule_id", "bigint NULL");
        addColumn("medication_record", "stay_id", "bigint NULL");
        addColumn("medication_record", "batch_id", "bigint NULL");
        addColumn("medication_record", "batch_no", "varchar(50) NULL");
        addIndex("medication_record", "idx_mr_schedule", "KEY idx_mr_schedule (schedule_id)");

        // 合同版本
        addColumn("contract", "version", "int NOT NULL DEFAULT 1");
        addColumn("contract", "prev_id", "int NULL");
        addColumn("contract", "terminated_at", "datetime NULL");

        // 通知/日志/评估/隔离/同意书/床位运维
        addColumn("notification_record", "read_at", "datetime NULL");
        addColumn("notification_record", "channel", "varchar(20) NOT NULL DEFAULT 'SITE'");
        addColumn("notification_record", "send_status", "varchar(20) NOT NULL DEFAULT 'SENT'");
        addColumn("operation_log", "event_type", "varchar(20) NOT NULL DEFAULT 'WRITE' COMMENT 'LOGIN/LOGOUT/WRITE/EXPORT'");
        addColumn("admission_assessment", "stay_id", "bigint NULL");
        addColumn("admission_assessment", "is_deleted", "tinyint NOT NULL DEFAULT 0 COMMENT '逻辑作废标记'");
        addColumn("isolation_assessment", "stay_id", "bigint NULL");
        addColumn("consent_form", "stay_id", "bigint NULL");
        addColumn("consent_form", "file_url", "varchar(500) NULL");
        addColumn("bed_cleaning_record", "operator_id", "int NULL");
        addColumn("bed_cleaning_record", "inspector_id", "int NULL");
        addColumn("bed_fault", "repairer_id", "int NULL");

        // 客户表：退住后清空当前床与状态缓存（字段允许为空）
        jdbc.execute("ALTER TABLE customer MODIFY COLUMN bed_id INT NULL, MODIFY COLUMN room_no VARCHAR(20) NULL, MODIFY COLUMN building_no VARCHAR(11) NULL");
    }

    private void createViews() {
        jdbc.execute("""
                CREATE OR REPLACE VIEW v_active_stay AS
                SELECT s.id AS stay_id, s.stay_no, s.customer_id, s.status AS stay_status, s.stay_type,
                       s.planned_checkin_date, s.actual_checkin_date, s.planned_checkout_date, s.actual_checkout_date,
                       s.level_id, s.primary_worker_id, s.current_bed_id, s.admission_source,
                       c.customer_name, c.customer_sex, c.customer_age, c.idcard, c.birthday, c.blood_type,
                       c.contact_tel, c.family_member, c.attention, c.psychosomatic_state, c.room_no, c.building_no,
                       c.checkin_date, c.expiration_date, c.filepath, c.isolation_type, c.user_id,
                       b.id AS bed_id, b.room_no AS bed_room_no, b.bed_no, b.bed_status, b.service_status,
                       r.room_floor, r.room_type, r.gender_policy, r.room_status
                FROM stay s
                JOIN customer c ON c.id = s.customer_id AND c.is_deleted = 0
                LEFT JOIN bed b ON b.id = s.current_bed_id
                LEFT JOIN room r ON r.room_no = b.room_no
                WHERE s.status IN ('IN_RESIDENCE','OUT','HOSPITAL')
                """);
    }

    private void addColumn(String table, String column, String ddl) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?",
                Integer.class, table, column);
        if (count == null || count == 0) {
            jdbc.execute("ALTER TABLE `" + table + "` ADD COLUMN `" + column + "` " + ddl);
        }
    }

    private void addIndex(String table, String index, String ddl) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = ? AND index_name = ?",
                Integer.class, table, index);
        if (count == null || count == 0) {
            try {
                jdbc.execute("ALTER TABLE `" + table + "` ADD " + ddl);
            } catch (Exception e) {
                log.warn("创建索引 {}.{} 失败（可能数据冲突）: {}", table, index, e.getMessage());
            }
        }
    }

    // ===================== 权限种子 =====================

    private void seedPermissions() {
        String[][] perms = {
                {"ops:master:manage", "床位类型/房间/床位档案维护", "ops"},
                {"ops:fault:report", "床位故障报修", "ops"},
                {"ops:fault:repair", "故障受理与维修", "ops"},
                {"ops:fault:accept", "维修验收与报废", "ops"},
                {"ops:fault:transfer", "故障应急调换", "ops"},
                {"ops:cleaning:execute", "清洁消毒任务创建与执行", "ops"},
                {"ops:cleaning:inspect", "清洁消毒验收", "ops"},
                {"ops:isolation:assess", "隔离评估登记", "ops"},
                {"ops:isolation:release", "隔离解除", "ops"},
                {"ops:override:apply", "特批申请", "ops"},
                {"ops:override:audit", "特批审批", "ops"},
                {"ops:hold:manage", "保留床位/预约锁床", "ops"},
                {"ops:care:manage", "评估复评/风险标签/护理计划", "ops"},
                {"ops:task:manage", "护理任务管理", "ops"},
                {"ops:handover:manage", "交接班", "ops"},
                {"ops:schedule:manage", "排班管理", "ops"},
                {"ops:price:manage", "价目规则", "ops"},
                {"ops:contract:manage", "合同管理", "ops"},
                {"ops:contact:manage", "家属联系人管理", "ops"},
                {"ops:consent:manage", "知情同意书管理", "ops"},
                {"ops:visit_restriction:manage", "探视限制管理", "ops"},
                {"ops:ticket:followup", "服务工单回访", "ops"},
                {"ops:device:manage", "设备资产与借还", "ops"},
                {"ops:belonging:manage", "个人物品登记", "ops"},
                {"ops:personal_med:manage", "个人自带药登记", "ops"},
                {"ops:emergency:manage", "应急预案/演练/物资/事件", "ops"},
                {"ops:offline:manage", "离线补录（已冻结）", "ops"},
                {"ops:backup:manage", "备份记录（已冻结）", "ops"},
                {"sys:roleperm:manage", "角色权限配置", "sys"}
        };
        for (String[] p : perms) {
            jdbc.update("INSERT INTO permission(code, name, type, module) SELECT ?,?, 'API', ? FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM permission WHERE code = ?)",
                    p[0], p[1], p[2], p[0]);
        }
        Integer existing = jdbc.queryForObject("SELECT COUNT(*) FROM role_permission", Integer.class);
        if (existing != null && existing > 0) {
            return;
        }
        Map<Integer, List<String>> mapping = new LinkedHashMap<>();
        mapping.put(1, List.of("ops:master:manage", "sys:roleperm:manage"));
        mapping.put(4, List.of("ops:fault:report", "ops:cleaning:execute", "ops:cleaning:inspect", "ops:isolation:assess",
                "ops:isolation:release", "ops:override:apply", "ops:care:manage", "ops:task:manage", "ops:handover:manage",
                "ops:schedule:manage", "ops:consent:manage", "ops:visit_restriction:manage", "ops:personal_med:manage",
                "ops:belonging:manage", "ops:hold:manage"));
        mapping.put(5, List.of("ops:fault:report", "ops:fault:accept", "ops:fault:transfer", "ops:cleaning:inspect",
                "ops:isolation:assess", "ops:isolation:release", "ops:override:apply", "ops:override:audit", "ops:hold:manage",
                "ops:care:manage", "ops:task:manage", "ops:handover:manage", "ops:schedule:manage", "ops:price:manage",
                "ops:contract:manage", "ops:contact:manage", "ops:consent:manage", "ops:visit_restriction:manage",
                "ops:ticket:followup", "ops:device:manage", "ops:belonging:manage", "ops:personal_med:manage", "ops:emergency:manage"));
        mapping.put(6, List.of("ops:fault:report", "ops:hold:manage", "ops:contact:manage", "ops:consent:manage",
                "ops:visit_restriction:manage", "ops:ticket:followup", "ops:emergency:manage", "ops:override:apply"));
        mapping.put(8, List.of("ops:price:manage", "ops:contract:manage", "ops:hold:manage", "ops:ticket:followup"));
        mapping.put(11, List.of("ops:fault:accept", "ops:cleaning:inspect", "ops:isolation:assess", "ops:isolation:release",
                "ops:override:apply", "ops:ticket:followup"));
        mapping.put(14, List.of("ops:fault:report", "ops:fault:repair", "ops:fault:transfer", "ops:cleaning:execute",
                "ops:device:manage", "ops:emergency:manage", "ops:belonging:manage"));
        for (Map.Entry<Integer, List<String>> e : mapping.entrySet()) {
            for (String code : e.getValue()) {
                List<Integer> ids = jdbc.queryForList("SELECT id FROM permission WHERE code = ?", Integer.class, code);
                if (!ids.isEmpty()) {
                    jdbc.update("INSERT IGNORE INTO role_permission(role_id, permission_id) VALUES(?,?)", e.getKey(), ids.get(0));
                }
            }
        }
        log.info("已初始化动作级权限矩阵（角色 1/4/5/6/8/11/14）");
    }

    private void seedMenus() {
        List<Integer> ids = jdbc.queryForList("SELECT id FROM menu WHERE path = '/medication/center' LIMIT 1", Integer.class);
        Integer menuId;
        if (ids.isEmpty()) {
            jdbc.update("INSERT INTO menu(menus_index, title, icon, path, parent_id) VALUES('9', '药事与给药', 'FirstAidKit', '/medication/center', 0)");
            menuId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Integer.class);
        } else {
            menuId = ids.get(0);
        }
        for (Integer roleId : List.of(4, 10)) {
            if (cnt("SELECT COUNT(*) FROM rolemenu WHERE role_id = ? AND menu = ?", roleId, menuId) == 0) {
                jdbc.update("INSERT INTO rolemenu(role_id, menu) VALUES(?, ?)", roleId, menuId);
            }
        }
    }

    private void seedNurseLevelFees() {
        List<Map<String, Object>> levels = jdbc.queryForList("SELECT id, level_name, monthly_fee FROM nurselevel");
        for (Map<String, Object> l : levels) {
            Object fee = l.get("monthly_fee");
            if (fee != null && new BigDecimal(String.valueOf(fee)).compareTo(BigDecimal.ZERO) > 0) {
                continue;
            }
            String name = String.valueOf(l.get("level_name"));
            BigDecimal price;
            if (name.contains("特级")) price = new BigDecimal("5000");
            else if (name.contains("一级")) price = new BigDecimal("800");
            else if (name.contains("二级")) price = new BigDecimal("1500");
            else if (name.contains("三级")) price = new BigDecimal("2500");
            else if (name.contains("四级")) price = new BigDecimal("3500");
            else if (name.contains("五级")) price = new BigDecimal("4500");
            else price = new BigDecimal("1000");
            jdbc.update("UPDATE nurselevel SET monthly_fee = ? WHERE id = ?", price, l.get("id"));
        }
    }

    private int cnt(String sql, Object... args) {
        Integer v = jdbc.queryForObject(sql, Integer.class, args);
        return v == null ? 0 : v;
    }

    private Integer intVal(Object v) {
        return v == null ? null : ((Number) v).intValue();
    }

    private LocalDate dateVal(Object v) {
        if (v == null) return null;
        if (v instanceof java.sql.Date d) return d.toLocalDate();
        if (v instanceof LocalDate d) return d;
        if (v instanceof Timestamp t) return t.toLocalDateTime().toLocalDate();
        String s = String.valueOf(v).trim();
        return s.length() >= 10 ? LocalDate.parse(s.substring(0, 10)) : null;
    }

    private String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    private void backfillStays() {
        List<Map<String, Object>> customers = jdbc.queryForList("SELECT * FROM customer ORDER BY id");
        for (Map<String, Object> c : customers) {
            Integer cid = intVal(c.get("id"));
            if (cnt("SELECT COUNT(*) FROM stay WHERE customer_id = ?", cid) > 0) continue;
            Integer deleted = intVal(c.get("is_deleted"));
            String raw = c.get("stay_status") == null ? "" : String.valueOf(c.get("stay_status")).trim();
            Integer bedId = intVal(c.get("bed_id"));
            String status;
            if (deleted != null && deleted == 1) status = "DISCHARGED";
            else if (List.of("IN_RESIDENCE", "OUT", "HOSPITAL", "RESERVED", "DISCHARGED", "DEAD").contains(raw)) status = raw;
            else status = "IN_RESIDENCE";
            boolean inHouse = List.of("IN_RESIDENCE", "OUT", "HOSPITAL").contains(status);
            Integer boundBedId = bindableBed(inHouse, bedId);
            LocalDate checkin = dateVal(c.get("checkin_date"));
            if (checkin == null) checkin = LocalDate.now();
            LocalDate expiry = dateVal(c.get("expiration_date"));
            String stayType = str(c.get("stay_type"));
            if (stayType == null || !List.of("LONG_TERM", "SHORT_TERM", "RESPITE", "TRIAL", "TEMP").contains(stayType)) stayType = "LONG_TERM";
            Integer workerId = intVal(c.get("user_id"));
            if (workerId != null && workerId <= 0) workerId = null;
            insertStayRow(cid, status, stayType, checkin, expiry, intVal(c.get("level_id")), workerId, str(c.get("admission_source")), boundBedId);
        }
    }

    private Integer bindableBed(boolean inHouse, Integer bedId) {
        if (!inHouse || bedId == null) return null;
        List<Map<String, Object>> beds = jdbc.queryForList("SELECT id, bed_status, current_stay_id FROM bed WHERE id = ?", bedId);
        if (beds.isEmpty()) return null;
        Map<String, Object> bed = beds.get(0);
        Integer bs = intVal(bed.get("bed_status"));
        int claimed = cnt("SELECT COUNT(*) FROM stay WHERE current_bed_id = ? AND status IN ('IN_RESIDENCE','OUT','HOSPITAL')", bedId);
        if (bed.get("current_stay_id") == null && (bs == 2 || bs == 3) && claimed == 0) return bedId;
        return null;
    }

    private void insertStayRow(Integer cid, String status, String stayType, LocalDate checkin, LocalDate expiry,
                               Integer levelId, Integer workerId, String source, Integer boundBedId) {
        boolean reserved = "RESERVED".equals(status);
        boolean active = List.of("IN_RESIDENCE", "OUT", "HOSPITAL").contains(status);
        boolean dead = "DEAD".equals(status);
        Integer checkoutType = active || reserved ? null : (dead ? 1 : 0);
        LocalDate checkoutDate = null;
        if (!active && !reserved) {
            List<LocalDate> ds = jdbc.queryForList("SELECT MAX(retreattime) FROM backdown WHERE customer_id = ? AND is_deleted = 0 AND auditstatus = 1", LocalDate.class, cid);
            checkoutDate = ds.isEmpty() || ds.get(0) == null ? (expiry != null ? expiry : LocalDate.now()) : ds.get(0);
        }
        LocalDate actualCheckin = reserved ? null : checkin;
        String cols = "stay_no, customer_id, status, stay_type, planned_checkin_date, actual_checkin_date, "
                + "planned_checkout_date, actual_checkout_date, level_id, primary_worker_id, admission_source, "
                + "checkout_type, current_bed_id";
        String marks = String.join(",", java.util.Collections.nCopies(13, "?"));
        String stayNo = "ST" + String.format("%06d", cid);
        jdbc.update("INSERT INTO stay(" + cols + ") VALUES(" + marks + ")",
                stayNo, cid, status, stayType, checkin, actualCheckin, expiry, checkoutDate,
                levelId, workerId, source, checkoutType, boundBedId);
        Long stayId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        if (boundBedId != null) {
            jdbc.update("UPDATE bed SET current_stay_id = ? WHERE id = ? AND current_stay_id IS NULL", stayId, boundBedId);
        }
        jdbc.update("INSERT INTO stay_status_log(stay_id, old_status, new_status, reason) VALUES(?,?,?,?)",
                stayId, null, status, "历史数据迁移");
    }

    private void backfillLinks() {
        String latestStay = "JOIN (SELECT customer_id, MAX(id) AS sid FROM stay GROUP BY customer_id) m ON m.customer_id = t.%s";
        Map<String, String> linkTables = new LinkedHashMap<>();
        for (String table : List.of("nurserecord", "outward", "backdown", "finance_bill", "care_task", "care_plan",
                "isolation_assessment", "consent_form", "bed_hold", "medication_plan", "admission_assessment")) {
            linkTables.put(table, "customer_id");
        }
        linkTables.put("customernurseitem", "custormer_id");
        for (Map.Entry<String, String> e : linkTables.entrySet()) {
            jdbc.update("UPDATE " + e.getKey() + " t " + String.format(latestStay, e.getValue()) + " SET t.stay_id = m.sid WHERE t.stay_id IS NULL");
        }
        jdbc.update("UPDATE beddetails d JOIN (SELECT customer_id, MAX(id) AS sid FROM stay GROUP BY customer_id) m ON m.customer_id = d.customer_id "
                + "SET d.stay_id = m.sid WHERE d.stay_id IS NULL");
        jdbc.update("UPDATE beddetails d JOIN stay s ON s.id = d.stay_id SET d.status = CASE "
                + "WHEN (d.is_deleted IS NULL OR d.is_deleted = 0) AND s.status IN ('IN_RESIDENCE','OUT','HOSPITAL') "
                + "AND s.current_bed_id = d.bed_id THEN 'ACTIVE' ELSE 'ENDED' END");
        jdbc.update("UPDATE nurserecord SET record_no = CONCAT('NR', LPAD(id, 8, '0')) WHERE record_no IS NULL");
        jdbc.update("UPDATE nurserecord SET status = 'VOIDED' WHERE is_deleted = 1 AND status = 'VALID'");
        jdbc.update("UPDATE outward SET effective_date = outgoingtime, executed_at = COALESCE(audittime, outgoingtime) WHERE auditstatus = 1 AND executed_at IS NULL");
        jdbc.update("UPDATE backdown SET effective_date = retreattime, executed_at = COALESCE(audittime, retreattime) WHERE auditstatus = 1 AND executed_at IS NULL");
        jdbc.update("UPDATE `user` u JOIN role r ON r.id = u.role_id SET u.account_type = CASE WHEN u.role_id = 3 THEN 'GUARDIAN' WHEN u.role_id = 13 THEN 'ELDER' ELSE 'STAFF' END WHERE u.account_type = 'STAFF' AND u.role_id IN (3, 13)");
    }

    private void backfillEntitlements() {
        jdbc.update("UPDATE customernurseitem cni JOIN nursecontent nc ON nc.id = cni.item_id SET "
                + "cni.item_name_snapshot = COALESCE(cni.item_name_snapshot, nc.nursing_name), "
                + "cni.unit_price_snapshot = COALESCE(cni.unit_price_snapshot, nc.service_price), "
                + "cni.execution_cycle_snapshot = COALESCE(cni.execution_cycle_snapshot, nc.execution_cycle), "
                + "cni.execution_times_snapshot = COALESCE(cni.execution_times_snapshot, nc.execution_times), "
                + "cni.valid_from = COALESCE(cni.valid_from, cni.buy_time), "
                + "cni.valid_to = COALESCE(cni.valid_to, cni.maturity_time)");
        String mapActive = "UPDATE nurserecord nr JOIN (SELECT c.custormer_id AS cid, c.item_id AS iid, MAX(c.id) AS eid "
                + "FROM customernurseitem c WHERE (c.is_deleted IS NULL OR c.is_deleted = 0) GROUP BY c.custormer_id, c.item_id) m "
                + "ON m.cid = nr.customer_id AND m.iid = nr.item_id SET nr.entitlement_id = m.eid WHERE nr.entitlement_id IS NULL";
        jdbc.update(mapActive);
        jdbc.update("UPDATE nurserecord nr JOIN (SELECT custormer_id AS cid, item_id AS iid, MAX(id) AS eid "
                + "FROM customernurseitem GROUP BY custormer_id, item_id) m ON m.cid = nr.customer_id AND m.iid = nr.item_id "
                + "SET nr.entitlement_id = m.eid WHERE nr.entitlement_id IS NULL");
        jdbc.update("UPDATE customernurseitem c SET "
                + "c.used_qty = COALESCE((SELECT SUM(nr.nursing_count) FROM nurserecord nr WHERE nr.entitlement_id = c.id AND nr.is_deleted = 0 AND nr.status = 'VALID'), 0), "
                + "c.total_qty = c.nurse_number + COALESCE((SELECT SUM(nr.nursing_count) FROM nurserecord nr WHERE nr.entitlement_id = c.id AND nr.is_deleted = 0 AND nr.status = 'VALID'), 0) "
                + "WHERE c.total_qty IS NULL");
        jdbc.update("UPDATE customernurseitem SET total_qty = GREATEST(COALESCE(total_qty, used_qty), used_qty), nurse_number = GREATEST(nurse_number, 0) "
                + "WHERE nurse_number < 0 OR (total_qty IS NOT NULL AND total_qty < used_qty)");
    }

    private void migrateFinance() {
        jdbc.update("INSERT INTO finance_transaction(txn_no, stay_id, customer_id, bill_id, txn_type, amount, method, channel, ref_no, operator_id, operator_name, occurred_at, remark) "
                + "SELECT CONCAT('LEGACY-P', p.id), b.stay_id, b.customer_id, p.bill_id, 'BILL_PAYMENT', p.amount, COALESCE(p.pay_method, '现金'), 'LEGACY', "
                + "CONCAT('LEGACY-P', p.id), p.operator_id, p.operator_name, p.pay_time, p.remark FROM finance_payment p JOIN finance_bill b ON b.id = p.bill_id "
                + "WHERE NOT EXISTS (SELECT 1 FROM finance_transaction t WHERE t.ref_no = CONCAT('LEGACY-P', p.id))");
        List<Map<String, Object>> refunds = jdbc.queryForList("SELECT * FROM finance_refund WHERE status = '已通过'");
        for (Map<String, Object> r : refunds) {
            String ref = "LEGACY-R" + r.get("id");
            if (cnt("SELECT COUNT(*) FROM finance_transaction WHERE ref_no = ?", ref) > 0) continue;
            BigDecimal amount = new BigDecimal(String.valueOf(r.get("amount")));
            jdbc.update("INSERT INTO finance_transaction(txn_no, stay_id, customer_id, bill_id, txn_type, amount, method, channel, ref_no, operator_name, occurred_at, remark) "
                    + "SELECT ?, b.stay_id, r.customer_id, r.bill_id, 'BILL_REFUND', ?, '退款', 'LEGACY', ?, r.audit_by, COALESCE(r.audit_time, r.apply_time), r.reason "
                    + "FROM finance_refund r JOIN finance_bill b ON b.id = r.bill_id WHERE r.id = ?", ref, amount.negate(), ref, r.get("id"));
            jdbc.update("UPDATE finance_bill SET paid_amount = paid_amount + ? WHERE id = ?", amount, r.get("bill_id"));
            Long txnId = jdbc.queryForObject("SELECT id FROM finance_transaction WHERE ref_no = ?", Long.class, ref);
            jdbc.update("UPDATE finance_refund SET status = '已退款', txn_id = ?, executed_by = audit_by, executed_at = audit_time WHERE id = ?", txnId, r.get("id"));
        }
        List<Map<String, Object>> bills = jdbc.queryForList("SELECT id, amount, paid_amount, status FROM finance_bill WHERE status <> '已取消'");
        for (Map<String, Object> b : bills) {
            BigDecimal paid = jdbc.queryForObject(
                    "SELECT COALESCE(SUM(CASE WHEN txn_type IN ('BILL_PAYMENT','ADJUST') THEN amount ELSE 0 END), 0) FROM finance_transaction WHERE bill_id = ?",
                    BigDecimal.class, b.get("id"));
            if (paid == null) paid = BigDecimal.ZERO;
            BigDecimal amount = new BigDecimal(String.valueOf(b.get("amount")));
            String status = paid.compareTo(BigDecimal.ZERO) <= 0 ? "未支付" : (paid.compareTo(amount) >= 0 ? "已支付" : "部分支付");
            BigDecimal oldPaid = new BigDecimal(String.valueOf(b.get("paid_amount")));
            if (oldPaid.compareTo(paid) != 0 || !status.equals(String.valueOf(b.get("status")))) {
                jdbc.update("UPDATE finance_bill SET paid_amount = ?, status = ? WHERE id = ?", paid, status, b.get("id"));
            }
        }
    }

    private void markLegacyApplied() {
        // 历史已审批的外出/退住单在 backfillLinks 中已标记为已执行，此处保留步骤名以便迁移日志对齐
    }

    private void seedMedicineBatches() {
        List<Map<String, Object>> meds = jdbc.queryForList(
                "SELECT m.id, m.stock, m.expiry_date, (SELECT COUNT(*) FROM medicine_batch b WHERE b.medicine_id = m.id) AS bc FROM medicine m WHERE m.is_deleted = 0");
        for (Map<String, Object> m : meds) {
            if (intVal(m.get("bc")) > 0) continue;
            Integer medicineId = intVal(m.get("id"));
            int stock = m.get("stock") == null ? 0 : intVal(m.get("stock"));
            LocalDate expiry = dateVal(m.get("expiry_date"));
            if (expiry == null) expiry = LocalDate.now().plusDays(365);
            jdbc.update("INSERT IGNORE INTO medicine_batch(medicine_id, batch_no, expiry_date, qty_on_hand) VALUES(?, 'INIT', ?, ?)", medicineId, expiry, stock);
            if (stock > 0) {
                Long batchId = jdbc.queryForObject("SELECT id FROM medicine_batch WHERE medicine_id = ? AND batch_no = 'INIT'", Long.class, medicineId);
                jdbc.update("INSERT INTO medicine_stock_txn(batch_id, medicine_id, txn_type, quantity, ref_type, remark) VALUES(?, ?, 'IN', ?, 'INIT', '历史库存初始化')", batchId, medicineId, stock);
            }
        }
    }
}
