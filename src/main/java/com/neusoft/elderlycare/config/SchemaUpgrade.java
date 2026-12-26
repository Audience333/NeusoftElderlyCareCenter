package com.neusoft.elderlycare.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 数据库结构升级与初始扩展数据（第一阶段新角色：家属、护士、运营主管、前台）。
 * 所有操作均幂等，可在已有 yyzx 数据库上安全执行。
 */
@Component
@Order(0)
public class SchemaUpgrade implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(SchemaUpgrade.class);

    private final JdbcTemplate jdbc;

    public SchemaUpgrade(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(String... args) {
        try {
            createTables();
            upgradeColumns();
            seedRolesAndAccounts();
            seedDemoData();
            log.info("数据库扩展结构与初始数据（第一至第四阶段）检查完成");
        } catch (Exception e) {
            log.error("数据库扩展结构升级失败", e);
        }
    }

    private void upgradeColumns() {
        ensureColumn("user", "scope_type", "`scope_type` varchar(20) DEFAULT 'ALL' COMMENT '数据范围：ALL/FLOOR/SELF/FAMILY'");
        ensureColumn("user", "scope_value", "`scope_value` varchar(50) NULL COMMENT '数据范围值，如楼层名称'");
        ensureColumn("user", "expire_time", "`expire_time` datetime NULL COMMENT '账号过期时间，为空表示不过期'");
        jdbc.update("UPDATE `user` SET scope_type = 'ALL' WHERE scope_type IS NULL");

        ensureColumn("nurserecord", "audit_status", "`audit_status` int DEFAULT 0 COMMENT '护士审核状态：0待审核 1通过 2退回'");
        ensureColumn("nurserecord", "audit_by", "`audit_by` varchar(50) NULL COMMENT '审核人'");
        ensureColumn("nurserecord", "audit_time", "`audit_time` datetime NULL COMMENT '审核时间'");
        ensureColumn("nurserecord", "audit_remark", "`audit_remark` varchar(255) NULL COMMENT '审核意见'");
        jdbc.update("UPDATE `nurserecord` SET audit_status = 0 WHERE audit_status IS NULL");

        // 运营优化（四阶段）扩展字段
        ensureColumn("room", "room_type", "`room_type` varchar(30) DEFAULT '单人间' COMMENT '房间类型'");
        ensureColumn("room", "capacity", "`capacity` int DEFAULT 1 COMMENT '房间床位数'");
        ensureColumn("room", "isolation_level", "`isolation_level` varchar(30) DEFAULT 'NONE' COMMENT '隔离能力'");
        ensureColumn("room", "has_negative_pressure", "`has_negative_pressure` int DEFAULT 0 COMMENT '是否负压病房'");
        ensureColumn("room", "gender_policy", "`gender_policy` varchar(10) DEFAULT '不限' COMMENT '性别政策'");
        ensureColumn("room", "care_zone", "`care_zone` varchar(30) NULL COMMENT '照护分区'");
        ensureColumn("room", "price_level", "`price_level` varchar(30) NULL COMMENT '价格档位'");
        ensureColumn("room", "room_status", "`room_status` varchar(20) DEFAULT '正常' COMMENT '房间状态'");
        ensureColumn("room", "remark", "`remark` varchar(255) NULL");

        ensureColumn("bed", "bed_type_id", "`bed_type_id` int NULL COMMENT '床位类型ID'");
        ensureColumn("bed", "service_status", "`service_status` varchar(20) DEFAULT 'NORMAL' COMMENT '服务状态：NORMAL/CLEANING/DISINFECTING/FAULT_PENDING/MAINTENANCE/DISABLED/SCRAPPED'");
        ensureColumn("bed", "current_fault_id", "`current_fault_id` int NULL COMMENT '当前故障单ID'");
        ensureColumn("bed", "last_disinfection_time", "`last_disinfection_time` datetime NULL COMMENT '最近消毒时间'");
        ensureColumn("bed", "is_active", "`is_active` int DEFAULT 1 COMMENT '是否启用'");
        jdbc.update("UPDATE bed SET service_status = 'NORMAL' WHERE service_status IS NULL OR service_status = ''");
        jdbc.update("UPDATE bed SET is_active = 1 WHERE is_active IS NULL");

        ensureColumn("customer", "stay_status", "`stay_status` varchar(20) DEFAULT 'IN_RESIDENCE' COMMENT '居住状态'");
        ensureColumn("customer", "stay_type", "`stay_type` varchar(20) DEFAULT 'LONG_TERM' COMMENT '居住类型'");
        ensureColumn("customer", "admission_source", "`admission_source` varchar(50) NULL COMMENT '入住来源'");
        ensureColumn("customer", "isolation_type", "`isolation_type` varchar(30) NULL COMMENT '当前隔离类型'");
        jdbc.update("UPDATE customer SET stay_status = 'IN_RESIDENCE' WHERE stay_status IS NULL OR stay_status = ''");
        jdbc.update("UPDATE customer SET stay_type = 'LONG_TERM' WHERE stay_type IS NULL OR stay_type = ''");

        ensureColumn("outward", "out_type", "`out_type` varchar(20) DEFAULT 'NORMAL' COMMENT '外出类型：NORMAL/MEDICAL/HOSPITAL/LEAVE_HOLD'");
        ensureColumn("outward", "overdue_handled", "`overdue_handled` int DEFAULT 0");
        jdbc.update("UPDATE outward SET out_type = 'NORMAL' WHERE out_type IS NULL OR out_type = ''");

        ensureColumn("family_customer", "authorized_pickup", "`authorized_pickup` int DEFAULT 0 COMMENT '是否有权接送'");
        ensureColumn("family_customer", "is_emergency_contact", "`is_emergency_contact` int DEFAULT 1 COMMENT '是否紧急联系人'");
        ensureColumn("family_customer", "priority", "`priority` int DEFAULT 1 COMMENT '联系人优先级'");
        jdbc.update("UPDATE family_customer SET authorized_pickup = 1 WHERE relation IN ('儿子','女儿')");

        ensureColumn("service_ticket", "satisfaction", "`satisfaction` int NULL COMMENT '满意度1-5'");
        ensureColumn("service_ticket", "follow_up_result", "`follow_up_result` varchar(500) NULL COMMENT '回访结果'");
        ensureColumn("service_ticket", "follow_up_by", "`follow_up_by` varchar(50) NULL");
        ensureColumn("service_ticket", "follow_up_time", "`follow_up_time` datetime NULL");

        ensureColumn("admission_assessment", "assess_type", "`assess_type` varchar(20) DEFAULT '入院' COMMENT '评估类型'");
        ensureColumn("admission_assessment", "fall_risk", "`fall_risk` varchar(10) NULL COMMENT '跌倒风险'");
        ensureColumn("admission_assessment", "pressure_risk", "`pressure_risk` varchar(10) NULL COMMENT '压疮风险'");
        ensureColumn("admission_assessment", "swallow_risk", "`swallow_risk` varchar(10) NULL COMMENT '吞咽风险'");
        ensureColumn("admission_assessment", "wander_risk", "`wander_risk` varchar(10) NULL COMMENT '走失风险'");
        ensureColumn("admission_assessment", "next_assess_date", "`next_assess_date` date NULL COMMENT '下次复评日期'");
        ensureColumn("admission_assessment", "customer_id", "`customer_id` int NULL");
    }

    private void ensureColumn(String table, String column, String ddl) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?",
                Integer.class, table, column);
        if (count == null || count == 0) {
            jdbc.execute("ALTER TABLE `" + table + "` ADD COLUMN " + ddl);
        }
    }

    private void createTables() {
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS family_customer (
                  id INT NOT NULL AUTO_INCREMENT,
                  user_id INT NOT NULL,
                  customer_id INT NOT NULL,
                  relation VARCHAR(30) NULL,
                  is_default INT DEFAULT 1,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_family_user_customer (user_id, customer_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS family_request (
                  id INT NOT NULL AUTO_INCREMENT,
                  user_id INT NULL,
                  customer_id INT NOT NULL,
                  request_type VARCHAR(30) NOT NULL COMMENT 'VISIT/OUTWARD/BACKDOWN/RENEW',
                  content VARCHAR(500) NULL,
                  expect_time DATE NULL,
                  status VARCHAR(20) DEFAULT '待处理',
                  handle_remark VARCHAR(255) NULL,
                  handler VARCHAR(50) NULL,
                  handle_time DATETIME NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS visit_record (
                  id INT NOT NULL AUTO_INCREMENT,
                  customer_id INT NOT NULL,
                  visitor_name VARCHAR(50) NOT NULL,
                  visitor_phone VARCHAR(30) NULL,
                  relation VARCHAR(30) NULL,
                  visit_time DATETIME NOT NULL,
                  purpose VARCHAR(255) NULL,
                  status VARCHAR(20) DEFAULT '已预约',
                  remark VARCHAR(255) NULL,
                  create_by INT NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  handle_time DATETIME NULL,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS service_ticket (
                  id INT NOT NULL AUTO_INCREMENT,
                  customer_id INT NULL,
                  type VARCHAR(20) NOT NULL COMMENT '投诉/建议/工单/呼叫/评价',
                  title VARCHAR(100) NOT NULL,
                  content VARCHAR(500) NULL,
                  priority VARCHAR(10) DEFAULT '普通',
                  status VARCHAR(20) DEFAULT '待处理',
                  source VARCHAR(20) DEFAULT '前台',
                  create_by INT NULL,
                  handler VARCHAR(50) NULL,
                  handle_result VARCHAR(500) NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  handle_time DATETIME NULL,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS activity (
                  id INT NOT NULL AUTO_INCREMENT,
                  title VARCHAR(100) NOT NULL,
                  activity_time DATETIME NOT NULL,
                  location VARCHAR(100) NULL,
                  description VARCHAR(500) NULL,
                  notice VARCHAR(255) NULL,
                  status VARCHAR(20) DEFAULT '报名中',
                  create_by INT NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  is_deleted INT DEFAULT 0,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS activity_signup (
                  id INT NOT NULL AUTO_INCREMENT,
                  activity_id INT NOT NULL,
                  customer_id INT NOT NULL,
                  volunteer_id INT NULL,
                  status VARCHAR(20) DEFAULT '已报名',
                  checkin_time DATETIME NULL,
                  service_hours DECIMAL(5,1) DEFAULT 0,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_activity_customer (activity_id, customer_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS nurse_event (
                  id INT NOT NULL AUTO_INCREMENT,
                  customer_id INT NOT NULL,
                  event_type VARCHAR(30) NOT NULL,
                  severity VARCHAR(10) DEFAULT '一般',
                  description VARCHAR(500) NULL,
                  status VARCHAR(20) DEFAULT '待处理',
                  handler_id INT NULL,
                  handle_result VARCHAR(500) NULL,
                  create_by INT NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  handle_time DATETIME NULL,
                  audit_by VARCHAR(50) NULL,
                  audit_time DATETIME NULL,
                  is_deleted INT DEFAULT 0,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS finance_bill (
                  id INT NOT NULL AUTO_INCREMENT,
                  customer_id INT NOT NULL,
                  bill_type VARCHAR(30) NOT NULL,
                  amount DECIMAL(10,2) DEFAULT 0,
                  paid_amount DECIMAL(10,2) DEFAULT 0,
                  status VARCHAR(20) DEFAULT '未支付',
                  period VARCHAR(30) NULL,
                  due_date DATE NULL,
                  invoice_no VARCHAR(50) NULL,
                  remark VARCHAR(255) NULL,
                  is_deleted INT DEFAULT 0,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  update_time DATETIME NULL,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS finance_payment (
                  id INT NOT NULL AUTO_INCREMENT,
                  bill_id INT NOT NULL,
                  amount DECIMAL(10,2) NOT NULL,
                  pay_method VARCHAR(30) DEFAULT '现金',
                  pay_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  operator_id INT NULL,
                  operator_name VARCHAR(50) NULL,
                  remark VARCHAR(255) NULL,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS finance_refund (
                  id INT NOT NULL AUTO_INCREMENT,
                  bill_id INT NOT NULL,
                  customer_id INT NOT NULL,
                  amount DECIMAL(10,2) NOT NULL,
                  reason VARCHAR(255) NULL,
                  status VARCHAR(20) DEFAULT '待审批',
                  apply_by INT NULL,
                  apply_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  audit_by VARCHAR(50) NULL,
                  audit_time DATETIME NULL,
                  audit_remark VARCHAR(255) NULL,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS customer_lead (
                  id INT NOT NULL AUTO_INCREMENT,
                  name VARCHAR(50) NOT NULL,
                  phone VARCHAR(30) NULL,
                  age INT NULL,
                  sex INT NULL,
                  source VARCHAR(30) NULL,
                  intention_level VARCHAR(10) DEFAULT '中',
                  status VARCHAR(20) DEFAULT '新线索',
                  next_follow_time DATE NULL,
                  remark VARCHAR(255) NULL,
                  is_deleted INT DEFAULT 0,
                  create_by INT NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  update_time DATETIME NULL,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS admission_assessment (
                  id INT NOT NULL AUTO_INCREMENT,
                  lead_id INT NULL,
                  customer_id INT NULL,
                  elder_name VARCHAR(50) NOT NULL,
                  age INT NULL,
                  assess_date DATE NOT NULL,
                  selfcare_score INT DEFAULT 0,
                  cognition_score INT DEFAULT 0,
                  mobility_score INT DEFAULT 0,
                  risk_score INT DEFAULT 0,
                  result_level_id INT NULL,
                  result_level_name VARCHAR(50) NULL,
                  suggestion VARCHAR(500) NULL,
                  assessor_id INT NULL,
                  assessor_name VARCHAR(50) NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS medicine (
                  id INT NOT NULL AUTO_INCREMENT,
                  name VARCHAR(100) NOT NULL,
                  spec VARCHAR(100) NULL,
                  unit VARCHAR(20) NULL,
                  stock INT DEFAULT 0,
                  min_stock INT DEFAULT 10,
                  expiry_date DATE NULL,
                  is_special INT DEFAULT 0,
                  manufacturer VARCHAR(100) NULL,
                  remark VARCHAR(255) NULL,
                  is_deleted INT DEFAULT 0,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS medication_plan (
                  id INT NOT NULL AUTO_INCREMENT,
                  customer_id INT NOT NULL,
                  medicine_id INT NOT NULL,
                  dosage VARCHAR(50) NULL,
                  frequency VARCHAR(50) NULL,
                  start_date DATE NULL,
                  end_date DATE NULL,
                  doctor_name VARCHAR(50) NULL,
                  status VARCHAR(20) DEFAULT '执行中',
                  remark VARCHAR(255) NULL,
                  create_by INT NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS medication_record (
                  id INT NOT NULL AUTO_INCREMENT,
                  plan_id INT NOT NULL,
                  customer_id INT NOT NULL,
                  medicine_id INT NOT NULL,
                  quantity INT NOT NULL,
                  administer_time DATETIME NOT NULL,
                  administer_by INT NULL,
                  administer_name VARCHAR(50) NULL,
                  checker_name VARCHAR(50) NULL,
                  status VARCHAR(20) DEFAULT '已执行',
                  remark VARCHAR(255) NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS operation_log (
                  id INT NOT NULL AUTO_INCREMENT,
                  user_id INT NULL,
                  username VARCHAR(50) NULL,
                  nickname VARCHAR(50) NULL,
                  role_id INT NULL,
                  role_name VARCHAR(50) NULL,
                  method VARCHAR(10) NULL,
                  path VARCHAR(255) NULL,
                  module VARCHAR(50) NULL,
                  query_string VARCHAR(500) NULL,
                  status INT NULL,
                  ip VARCHAR(50) NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS bed_type (
                  id INT NOT NULL AUTO_INCREMENT, type_code VARCHAR(30) NULL, type_name VARCHAR(50) NOT NULL,
                  description VARCHAR(255) NULL, features VARCHAR(255) NULL, is_deleted INT DEFAULT 0, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS bed_fault (
                  id INT NOT NULL AUTO_INCREMENT, bed_id INT NOT NULL, room_no INT NULL, customer_id INT NULL,
                  fault_part VARCHAR(50) NULL, severity VARCHAR(20) DEFAULT '一般', description VARCHAR(500) NULL,
                  status VARCHAR(20) DEFAULT '待受理', reporter_id INT NULL, reporter_name VARCHAR(50) NULL,
                  report_time DATETIME DEFAULT CURRENT_TIMESTAMP, repairer_name VARCHAR(50) NULL, repair_start_time DATETIME NULL,
                  repair_finish_time DATETIME NULL, cost DECIMAL(10,2) DEFAULT 0, repair_result VARCHAR(500) NULL,
                  acceptance_by VARCHAR(50) NULL, acceptance_time DATETIME NULL, acceptance_result VARCHAR(255) NULL,
                  remark VARCHAR(255) NULL, is_deleted INT DEFAULT 0, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS bed_fault_log (
                  id INT NOT NULL AUTO_INCREMENT, fault_id INT NOT NULL, action VARCHAR(50) NULL,
                  operator_id INT NULL, operator_name VARCHAR(50) NULL, remark VARCHAR(500) NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS bed_status_log (
                  id INT NOT NULL AUTO_INCREMENT, bed_id INT NOT NULL, old_status VARCHAR(100) NULL, new_status VARCHAR(100) NULL,
                  reason VARCHAR(255) NULL, operator_id INT NULL, operator_name VARCHAR(50) NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS bed_cleaning_record (
                  id INT NOT NULL AUTO_INCREMENT, bed_id INT NOT NULL, cleaning_type VARCHAR(20) DEFAULT 'NORMAL',
                  method VARCHAR(100) NULL, operator_name VARCHAR(50) NULL, start_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  finish_time DATETIME NULL, inspector_name VARCHAR(50) NULL, inspect_time DATETIME NULL,
                  status VARCHAR(20) DEFAULT '待执行', remark VARCHAR(255) NULL, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS special_approval (
                  id INT NOT NULL AUTO_INCREMENT, approval_type VARCHAR(30) NOT NULL, customer_id INT NULL, bed_id INT NULL,
                  reason VARCHAR(500) NULL, status VARCHAR(20) DEFAULT '待审批', apply_by INT NULL, apply_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  audit_by VARCHAR(50) NULL, audit_time DATETIME NULL, audit_remark VARCHAR(255) NULL, effective_until DATE NULL,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS bed_hold (
                  id INT NOT NULL AUTO_INCREMENT, customer_id INT NOT NULL, bed_id INT NULL, hold_type VARCHAR(30) DEFAULT '保留床位',
                  start_date DATE NOT NULL, end_date DATE NOT NULL, fee DECIMAL(10,2) DEFAULT 0, status VARCHAR(20) DEFAULT '生效中',
                  remark VARCHAR(255) NULL, created_by INT NULL, create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS isolation_assessment (
                  id INT NOT NULL AUTO_INCREMENT, customer_id INT NOT NULL, bed_id INT NULL, isolation_type VARCHAR(30) NOT NULL,
                  pathogen VARCHAR(100) NULL, start_date DATE NOT NULL, end_date DATE NULL, status VARCHAR(20) DEFAULT '隔离中',
                  assessor_id INT NULL, assessor_name VARCHAR(50) NULL, approver_name VARCHAR(50) NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP, release_time DATETIME NULL, release_reason VARCHAR(255) NULL,
                  remark VARCHAR(255) NULL, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS customer_care_tag (
                  id INT NOT NULL AUTO_INCREMENT, customer_id INT NOT NULL, tag_name VARCHAR(50) NOT NULL, tag_level VARCHAR(10) DEFAULT '中',
                  remark VARCHAR(255) NULL, is_active INT DEFAULT 1, create_by INT NULL, create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS care_plan (
                  id INT NOT NULL AUTO_INCREMENT, customer_id INT NOT NULL, plan_name VARCHAR(100) NOT NULL, goal VARCHAR(255) NULL,
                  level_id INT NULL, status VARCHAR(20) DEFAULT '生效中', remark VARCHAR(255) NULL, created_by INT NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS care_task (
                  id INT NOT NULL AUTO_INCREMENT, customer_id INT NOT NULL, task_type VARCHAR(30) DEFAULT '其他', title VARCHAR(100) NOT NULL,
                  due_time DATETIME NOT NULL, assigned_user_id INT NULL, assigned_name VARCHAR(50) NULL, status VARCHAR(20) DEFAULT '待执行',
                  complete_time DATETIME NULL, complete_remark VARCHAR(500) NULL, create_by INT NULL, create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS shift_handover (
                  id INT NOT NULL AUTO_INCREMENT, shift_date DATE NOT NULL, shift_name VARCHAR(20) NOT NULL,
                  from_user_id INT NULL, from_name VARCHAR(50) NULL, to_user_id INT NULL, to_name VARCHAR(50) NULL,
                  content VARCHAR(2000) NULL, unresolved VARCHAR(1000) NULL, create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS staff_schedule (
                  id INT NOT NULL AUTO_INCREMENT, staff_id INT NOT NULL, staff_name VARCHAR(50) NULL, work_date DATE NOT NULL,
                  shift_name VARCHAR(20) NOT NULL, remark VARCHAR(255) NULL, create_by INT NULL, create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS price_rule (
                  id INT NOT NULL AUTO_INCREMENT, room_type VARCHAR(30) NOT NULL, daily_rate DECIMAL(10,2) DEFAULT 0,
                  monthly_rate DECIMAL(10,2) DEFAULT 0, deposit DECIMAL(10,2) DEFAULT 0, effective_date DATE NULL,
                  status VARCHAR(20) DEFAULT '启用', remark VARCHAR(255) NULL, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS contract (
                  id INT NOT NULL AUTO_INCREMENT, customer_id INT NOT NULL, contract_no VARCHAR(50) NOT NULL,
                  start_date DATE NOT NULL, end_date DATE NOT NULL, monthly_fee DECIMAL(10,2) DEFAULT 0, deposit DECIMAL(10,2) DEFAULT 0,
                  status VARCHAR(20) DEFAULT '生效中', sign_date DATE NULL, remark VARCHAR(255) NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS consent_form (
                  id INT NOT NULL AUTO_INCREMENT, customer_id INT NOT NULL, consent_type VARCHAR(50) NOT NULL, title VARCHAR(150) NOT NULL,
                  content VARCHAR(1000) NULL, signed_by VARCHAR(50) NULL, relation VARCHAR(30) NULL, sign_time DATETIME NULL,
                  status VARCHAR(20) DEFAULT '待签署', remark VARCHAR(255) NULL, create_by INT NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS visit_restriction (
                  id INT NOT NULL AUTO_INCREMENT, customer_id INT NOT NULL, restriction_type VARCHAR(30) DEFAULT '探视限制',
                  reason VARCHAR(255) NULL, start_date DATE NOT NULL, end_date DATE NULL, status VARCHAR(20) DEFAULT '生效中',
                  create_by INT NULL, create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS notification_record (
                  id INT NOT NULL AUTO_INCREMENT, customer_id INT NULL, user_id INT NULL, notify_type VARCHAR(30) DEFAULT '系统通知',
                  title VARCHAR(150) NOT NULL, content VARCHAR(500) NULL, is_read INT DEFAULT 0,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS device_asset (
                  id INT NOT NULL AUTO_INCREMENT, name VARCHAR(100) NOT NULL, asset_type VARCHAR(30) NULL, asset_code VARCHAR(50) NULL,
                  status VARCHAR(20) DEFAULT '在库', location VARCHAR(100) NULL, remark VARCHAR(255) NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP, is_deleted INT DEFAULT 0, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS device_loan (
                  id INT NOT NULL AUTO_INCREMENT, device_id INT NOT NULL, customer_id INT NULL, borrower_name VARCHAR(50) NULL,
                  loan_time DATETIME DEFAULT CURRENT_TIMESTAMP, expected_return_time DATETIME NULL, actual_return_time DATETIME NULL,
                  status VARCHAR(20) DEFAULT '借出', remark VARCHAR(255) NULL, operator_id INT NULL, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS personal_belonging (
                  id INT NOT NULL AUTO_INCREMENT, customer_id INT NOT NULL, item_name VARCHAR(100) NOT NULL, quantity INT DEFAULT 1,
                  keeper VARCHAR(50) NULL, storage_location VARCHAR(100) NULL, status VARCHAR(20) DEFAULT '在管', register_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  return_time DATETIME NULL, remark VARCHAR(255) NULL, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS personal_medicine (
                  id INT NOT NULL AUTO_INCREMENT, customer_id INT NOT NULL, medicine_name VARCHAR(100) NOT NULL, spec VARCHAR(100) NULL,
                  quantity INT DEFAULT 0, unit VARCHAR(20) NULL, expiry_date DATE NULL, keeper VARCHAR(50) NULL,
                  status VARCHAR(20) DEFAULT '在管', register_time DATETIME DEFAULT CURRENT_TIMESTAMP, remark VARCHAR(255) NULL, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS emergency_plan (
                  id INT NOT NULL AUTO_INCREMENT, plan_type VARCHAR(50) NOT NULL, title VARCHAR(150) NOT NULL,
                  content VARCHAR(2000) NULL, steps VARCHAR(2000) NULL, contact_tree VARCHAR(1000) NULL,
                  status VARCHAR(20) DEFAULT '启用', update_time DATETIME NULL, create_by INT NULL, create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS emergency_drill (
                  id INT NOT NULL AUTO_INCREMENT, plan_id INT NULL, title VARCHAR(150) NOT NULL, drill_date DATE NOT NULL,
                  participants VARCHAR(500) NULL, issues VARCHAR(1000) NULL, rectification VARCHAR(1000) NULL,
                  status VARCHAR(20) DEFAULT '已完成', create_by INT NULL, create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS emergency_supply (
                  id INT NOT NULL AUTO_INCREMENT, name VARCHAR(100) NOT NULL, category VARCHAR(50) NULL, quantity INT DEFAULT 0,
                  unit VARCHAR(20) NULL, location VARCHAR(100) NULL, expiry_date DATE NULL, min_quantity INT DEFAULT 0,
                  status VARCHAR(20) DEFAULT '正常', remark VARCHAR(255) NULL, create_time DATETIME DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS emergency_event (
                  id INT NOT NULL AUTO_INCREMENT, event_type VARCHAR(50) NOT NULL, title VARCHAR(150) NOT NULL,
                  event_level VARCHAR(20) DEFAULT '一般', location VARCHAR(100) NULL, description VARCHAR(1000) NULL,
                  commander VARCHAR(50) NULL, status VARCHAR(20) DEFAULT '处置中', start_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  end_time DATETIME NULL, result VARCHAR(1000) NULL, create_by INT NULL, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS offline_record (
                  id INT NOT NULL AUTO_INCREMENT, record_type VARCHAR(30) DEFAULT '应急登记', content VARCHAR(1000) NOT NULL,
                  operator_name VARCHAR(50) NULL, status VARCHAR(20) DEFAULT '待同步', create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  sync_time DATETIME NULL, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS backup_record (
                  id INT NOT NULL AUTO_INCREMENT, backup_type VARCHAR(30) DEFAULT '自动备份', backup_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  operator_name VARCHAR(50) NULL, status VARCHAR(20) DEFAULT '成功', restore_tested INT DEFAULT 0,
                  restore_time DATETIME NULL, remark VARCHAR(255) NULL, PRIMARY KEY (id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
    }

    private void seedRolesAndAccounts() {
        ensureRole(3, "家属/监护人");
        ensureRole(4, "护士/护士长");
        ensureRole(5, "院长/运营主管");
        ensureRole(6, "前台/客服");
        ensureRole(7, "营养师/膳食管理员");
        ensureRole(8, "财务/收费员");
        ensureRole(9, "入住评估师/销售顾问");
        ensureRole(10, "药房/用药管理员");
        ensureRole(11, "质量/审计/感控员");
        ensureRole(12, "志愿者/活动人员");
        ensureRole(13, "老人本人");
        ensureRole(14, "后勤/维修员");

        ensureMenu("护理工作台", "FirstAidKit", "/nurse/workbench", 4);
        ensureMenu("运营管理", "DataAnalysis", "/director/dashboard", 5);
        ensureMenu("前台工作台", "Service", "/reception/workbench", 6);
        ensureMenu("膳食管理", "Food", "/diet/manage", 7);
        ensureMenu("财务管理", "Money", "/finance/bills", 8);
        ensureMenu("入住评估", "UserFilled", "/assessor/workbench", 9);
        ensureMenu("药房管理", "FirstAidKit", "/pharmacist/workbench", 10);
        ensureMenu("审计监督", "View", "/audit/workbench", 11);
        ensureMenu("志愿服务", "Star", "/volunteer/activities", 12);
        for (int roleId : new int[]{1, 4, 5, 6, 8, 11, 14}) {
            ensureMenu("运营中心", "Setting", "/ops/center", roleId);
        }

        ensureUser("family_liu", "刘茂元家属", "123456", 3, "13800001001", "FAMILY", "27", null);
        ensureUser("family_sun", "孙瑞英家属", "123456", 3, "13800001005", "FAMILY", "40", null);
        ensureUser("nurse_li", "李护士", "123456", 4, "13800001002", "FLOOR", "一楼", null);
        ensureUser("director", "王院长", "123456", 5, "13800001003", "ALL", null, null);
        ensureUser("reception", "前台小陈", "123456", 6, "13800001004", "ALL", null, null);
        ensureUser("dietitian", "营养师小周", "123456", 7, "13800001006", "ALL", null, null);
        ensureUser("finance", "财务小赵", "123456", 8, "13800001007", "ALL", null, null);
        ensureUser("assessor", "评估师小孙", "123456", 9, "13800001008", "ALL", null, null);
        ensureUser("pharmacist", "药师小李", "123456", 10, "13800001009", "ALL", null, null);
        ensureUser("auditor", "质控小周", "123456", 11, "13800001010", "ALL", null, null);
        ensureUser("volunteer", "志愿者小林", "123456", 12, "13800001011", "ALL", null, LocalDateTime.now().plusMonths(6));
        ensureUser("elder_sun", "孙瑞英", "123456", 13, "13800001012", "SELF", "40", null);
        ensureUser("maintenance", "维修员老周", "123456", 14, "13800001013", "ALL", null, null);

        Integer familyLiuId = queryId("SELECT id FROM `user` WHERE username = 'family_liu'");
        if (familyLiuId != null) {
            ensureFamilyLink(familyLiuId, 27, "儿子");
        }
        Integer familySunId = queryId("SELECT id FROM `user` WHERE username = 'family_sun'");
        if (familySunId != null) {
            ensureFamilyLink(familySunId, 40, "女儿");
        }
        Integer elderSunId = queryId("SELECT id FROM `user` WHERE username = 'elder_sun'");
        if (elderSunId != null) {
            ensureFamilyLink(elderSunId, 40, "本人");
        }
    }

    private void seedDemoData() {
        seedPhaseTwoAndThreeDemoData();
        seedActivityAndEventData();
        seedOperationsBaseData();
    }

    private void seedOperationsBaseData() {
        // 房间能力基线：仅首次初始化，按实际床位数初始化后再设置隔离/负压/照护分区能力
        Integer roomInitialized = jdbc.queryForObject("SELECT COUNT(*) FROM room WHERE has_negative_pressure = 1", Integer.class);
        if (roomInitialized == null || roomInitialized == 0) {
            jdbc.update("UPDATE room r SET capacity = (SELECT COUNT(*) FROM bed b WHERE b.room_no = r.room_no), " +
                    "room_type = CASE WHEN (SELECT COUNT(*) FROM bed b WHERE b.room_no = r.room_no) > 1 THEN '双人间' ELSE '单人间' END, " +
                    "isolation_level = 'NONE', has_negative_pressure = 0, gender_policy = '不限', room_status = '正常'");
            jdbc.update("UPDATE room SET room_type = '负压隔离房', capacity = 1, isolation_level = 'AIRBORNE', has_negative_pressure = 1, care_zone = '隔离区' WHERE room_no = 1018");
            jdbc.update("UPDATE room SET room_type = '隔离单间', capacity = 1, isolation_level = 'DROPLET', care_zone = '隔离区' WHERE room_no IN (1016, 2016)");
            jdbc.update("UPDATE room SET care_zone = '认知症照护区' WHERE room_no IN (1007, 1008, 1009)");
            jdbc.update("UPDATE room SET care_zone = '普通照护区' WHERE care_zone IS NULL");
        }

        Integer bedTypeCount = jdbc.queryForObject("SELECT COUNT(*) FROM bed_type WHERE is_deleted = 0", Integer.class);
        if (bedTypeCount == null || bedTypeCount == 0) {
            jdbc.update("INSERT INTO bed_type(type_code, type_name, description, features) VALUES('STANDARD','标准护理床','常规养老护理床','护栏,轮锁,呼叫器')");
            jdbc.update("INSERT INTO bed_type(type_code, type_name, description, features) VALUES('ELECTRIC','电动护理床','电动升降，适合失能/半失能老人','电动升降,护栏,轮锁,呼叫器')");
            jdbc.update("INSERT INTO bed_type(type_code, type_name, description, features) VALUES('AIR_MATTRESS','防压疮气垫床','带气垫泵，适合压疮高风险老人','气垫泵,护栏,轮锁')");
            jdbc.update("INSERT INTO bed_type(type_code, type_name, description, features) VALUES('BARIATRIC','加宽承重床','适合体重较大老人','加宽,承重,护栏,轮锁')");
            jdbc.update("INSERT INTO bed_type(type_code, type_name, description, features) VALUES('ISOLATION','隔离专用床','隔离区专用，便于终末消毒','易消毒,护栏,轮锁')");
        }
        Integer standardTypeId = queryId("SELECT id FROM bed_type WHERE type_code = 'STANDARD' LIMIT 1");
        if (standardTypeId != null) {
            jdbc.update("UPDATE bed SET bed_type_id = ? WHERE bed_type_id IS NULL", standardTypeId);
        }

        Integer priceCount = jdbc.queryForObject("SELECT COUNT(*) FROM price_rule", Integer.class);
        if (priceCount == null || priceCount == 0) {
            jdbc.update("INSERT INTO price_rule(room_type, daily_rate, monthly_rate, deposit, effective_date, status, remark) VALUES('单人间', 280, 7800, 5000, CURDATE(), '启用', '普通单人间')");
            jdbc.update("INSERT INTO price_rule(room_type, daily_rate, monthly_rate, deposit, effective_date, status, remark) VALUES('双人间', 180, 4800, 3000, CURDATE(), '启用', '普通双人间')");
            jdbc.update("INSERT INTO price_rule(room_type, daily_rate, monthly_rate, deposit, effective_date, status, remark) VALUES('隔离单间', 380, 9800, 5000, CURDATE(), '启用', '飞沫/接触隔离')");
            jdbc.update("INSERT INTO price_rule(room_type, daily_rate, monthly_rate, deposit, effective_date, status, remark) VALUES('负压隔离房', 580, 14800, 8000, CURDATE(), '启用', '空气传播隔离')");
            jdbc.update("INSERT INTO price_rule(room_type, daily_rate, monthly_rate, deposit, effective_date, status, remark) VALUES('认知症照护间', 350, 9800, 5000, CURDATE(), '启用', '认知症照护专区')");
        }

        Integer contractCount = jdbc.queryForObject("SELECT COUNT(*) FROM contract", Integer.class);
        if (contractCount == null || contractCount == 0) {
            jdbc.update("INSERT INTO contract(customer_id, contract_no, start_date, end_date, monthly_fee, deposit, status, sign_date, remark) " +
                    "SELECT c.id, CONCAT('HT', LPAD(c.id, 4, '0')), c.checkin_date, c.expiration_date, 7800, 5000, '生效中', c.checkin_date, '系统初始化合同' " +
                    "FROM customer c WHERE c.is_deleted = 0");
        }

        Integer planCount = jdbc.queryForObject("SELECT COUNT(*) FROM emergency_plan", Integer.class);
        if (planCount == null || planCount == 0) {
            jdbc.update("INSERT INTO emergency_plan(plan_type, title, content, steps, contact_tree, status, update_time, create_by) VALUES('火灾','火灾应急处置预案','发现火情后立即报警、组织疏散，优先转移卧床、失能、认知症及隔离老人。','1.按下手动报警并拨打119；2.通知院长和值班护士长；3.按疏散路线转移老人至集合点；4.清点人数并上报。','总指挥：院长 13800001003；现场处置：护士长 13800001002；后勤保障：维修员 13800001013','启用',NOW(),1)");
            jdbc.update("INSERT INTO emergency_plan(plan_type, title, content, steps, contact_tree, status, update_time, create_by) VALUES('停电停水','停电停水应急预案','停电时启用应急照明，检查氧气、吸痰设备和冰箱药品；停水时启用储备用水并联系供水部门。','1.确认停电停水范围；2.启用应急照明和储备物资；3.重点巡查吸氧、卧床老人；4.记录事件并联系维修。','总指挥：院长；后勤保障：维修员 13800001013','启用',NOW(),1)");
            jdbc.update("INSERT INTO emergency_plan(plan_type, title, content, steps, contact_tree, status, update_time, create_by) VALUES('传染病暴发','传染病暴发应急预案','发现聚集性发热/感染病例立即启动隔离、报告、终末消毒和探视管控。','1.病例就地隔离并评估传播途径；2.报告院长和感控员；3.排查密接者；4.加强消毒和防护；5.限制探视并通知家属。','总指挥：院长；感控：质控员 13800001010；护理：护士长 13800001002','启用',NOW(),1)");
        }
        Integer supplyCount = jdbc.queryForObject("SELECT COUNT(*) FROM emergency_supply", Integer.class);
        if (supplyCount == null || supplyCount == 0) {
            jdbc.update("INSERT INTO emergency_supply(name, category, quantity, unit, location, expiry_date, min_quantity, status) VALUES('医用防护服','防护物资',50,'套','应急物资库',DATE_ADD(CURDATE(), INTERVAL 400 DAY),20,'正常')");
            jdbc.update("INSERT INTO emergency_supply(name, category, quantity, unit, location, expiry_date, min_quantity, status) VALUES('应急照明灯','照明设备',10,'个','应急物资库',NULL,5,'正常')");
            jdbc.update("INSERT INTO emergency_supply(name, category, quantity, unit, location, expiry_date, min_quantity, status) VALUES('担架','转运设备',1,'副','一楼库房',NULL,2,'正常')");
            jdbc.update("INSERT INTO emergency_supply(name, category, quantity, unit, location, expiry_date, min_quantity, status) VALUES('氧气袋','医疗耗材',5,'个','护理站',DATE_ADD(CURDATE(), INTERVAL 20 DAY),5,'正常')");
        }
        Integer deviceCount = jdbc.queryForObject("SELECT COUNT(*) FROM device_asset WHERE is_deleted = 0", Integer.class);
        if (deviceCount == null || deviceCount == 0) {
            jdbc.update("INSERT INTO device_asset(name, asset_type, asset_code, status, location, remark) VALUES('轮椅A','轮椅','W-001','在库','一楼辅具间','可折叠')");
            jdbc.update("INSERT INTO device_asset(name, asset_type, asset_code, status, location, remark) VALUES('轮椅B','轮椅','W-002','在库','一楼辅具间','带安全带')");
            jdbc.update("INSERT INTO device_asset(name, asset_type, asset_code, status, location, remark) VALUES('氧气瓶1','氧气瓶','O-001','在库','护理站','需定期检查压力')");
            jdbc.update("INSERT INTO device_asset(name, asset_type, asset_code, status, location, remark) VALUES('吸痰器1','吸痰器','S-001','在库','治疗室','电动')");
        }
    }

    private void seedPhaseTwoAndThreeDemoData() {
        seedBillsFor(27, "刘茂元");
        seedBillsFor(40, "孙瑞英");
        Integer leadCount = jdbc.queryForObject("SELECT COUNT(*) FROM customer_lead WHERE is_deleted = 0", Integer.class);
        if (leadCount == null || leadCount == 0) {
            jdbc.update("INSERT INTO customer_lead(name, phone, age, sex, source, intention_level, status, next_follow_time, remark, create_by) " +
                    "VALUES('张阿姨', '13910002001', 68, 1, '社区推荐', '高', '新线索', DATE_ADD(CURDATE(), INTERVAL 2 DAY), '希望了解二楼双人间和护理级别', 1)");
            jdbc.update("INSERT INTO customer_lead(name, phone, age, sex, source, intention_level, status, next_follow_time, remark, create_by) " +
                    "VALUES('李大爷', '13910002002', 75, 0, '老客户转介绍', '中', '已预约', DATE_ADD(CURDATE(), INTERVAL 4 DAY), '预约周六参观，行动稍不便', 1)");
        }
        Integer medicineCount = jdbc.queryForObject("SELECT COUNT(*) FROM medicine WHERE is_deleted = 0", Integer.class);
        if (medicineCount == null || medicineCount == 0) {
            jdbc.update("INSERT INTO medicine(name, spec, unit, stock, min_stock, expiry_date, is_special, manufacturer, remark) VALUES(?,?,?,?,?,?,?,?,?)",
                    "苯磺酸氨氯地平片", "5mg*7片", "盒", 26, 10, LocalDate.now().plusDays(180), 0, "国药集团", "降压药");
            jdbc.update("INSERT INTO medicine(name, spec, unit, stock, min_stock, expiry_date, is_special, manufacturer, remark) VALUES(?,?,?,?,?,?,?,?,?)",
                    "阿司匹林肠溶片", "100mg*30片", "盒", 8, 10, LocalDate.now().plusDays(20), 0, "拜耳医药", "抗血小板聚集");
            jdbc.update("INSERT INTO medicine(name, spec, unit, stock, min_stock, expiry_date, is_special, manufacturer, remark) VALUES(?,?,?,?,?,?,?,?,?)",
                    "地西泮片", "2.5mg*20片", "盒", 15, 5, LocalDate.now().plusDays(365), 1, "华中药业", "特殊管理药品，需双人复核");
        }
        Integer planCount = jdbc.queryForObject("SELECT COUNT(*) FROM medication_plan", Integer.class);
        if (planCount == null || planCount == 0) {
            Integer medId = queryId("SELECT id FROM medicine WHERE name = '苯磺酸氨氯地平片' ORDER BY id LIMIT 1");
            if (medId != null) {
                jdbc.update("INSERT INTO medication_plan(customer_id, medicine_id, dosage, frequency, start_date, end_date, doctor_name, status, remark, create_by) VALUES(?,?,?,?,CURDATE(),DATE_ADD(CURDATE(), INTERVAL 30 DAY),?, '执行中', ?, 1)",
                        40, medId, "1片", "每日一次", "王医生", "晨起服用");
            }
        }
    }

    private void seedActivityAndEventData() {
        Integer activityCount = jdbc.queryForObject("SELECT COUNT(*) FROM activity WHERE is_deleted = 0", Integer.class);
        if (activityCount == null || activityCount == 0) {
            jdbc.update("INSERT INTO activity(title, activity_time, location, description, notice, status, create_by) VALUES(?, DATE_ADD(NOW(), INTERVAL 2 DAY), ?, ?, ?, '报名中', 6)",
                    "冬季健康养生讲座", "一楼活动室", "讲解冬季心脑血管保养与合理膳食知识", "请穿宽松衣物，行动不便者由护工陪同");
            jdbc.update("INSERT INTO activity(title, activity_time, location, description, notice, status, create_by) VALUES(?, DATE_ADD(NOW(), INTERVAL 5 DAY), ?, ?, ?, '报名中', 6)",
                    "手工剪纸兴趣活动", "二楼活动室", "锻炼手部精细动作，丰富日常文化生活", "活动材料由中心统一提供");
        }
        Integer eventCount = jdbc.queryForObject("SELECT COUNT(*) FROM nurse_event WHERE is_deleted = 0", Integer.class);
        if (eventCount == null || eventCount == 0) {
            Integer nurseId = queryId("SELECT id FROM `user` WHERE username = 'nurse_li'");
            jdbc.update("INSERT INTO nurse_event(customer_id, event_type, severity, description, status, create_by) VALUES(?,?,?,?,?,?)",
                    27, "生命体征异常", "重要", "测量血压偏高，建议复测并关注用药情况", "待处理", nurseId);
        }
    }

    private void seedBillsFor(int customerId, String customerName) {
        Integer billCount = jdbc.queryForObject("SELECT COUNT(*) FROM finance_bill WHERE customer_id = ? AND is_deleted = 0", Integer.class, customerId);
        if (billCount != null && billCount > 0) {
            return;
        }
        LocalDate now = LocalDate.now();
        String period = now.getYear() + "-" + String.format("%02d", now.getMonthValue());
        jdbc.update("INSERT INTO finance_bill(customer_id, bill_type, amount, paid_amount, status, period, due_date, remark) VALUES(?,?,?,?,?,?,?,?)",
                customerId, "床位费", new java.math.BigDecimal("3000.00"), new java.math.BigDecimal("3000.00"), "已支付", period, now.plusDays(-1), "月度床位费（" + customerName + "）");
        jdbc.update("INSERT INTO finance_bill(customer_id, bill_type, amount, paid_amount, status, period, due_date, remark) VALUES(?,?,?,?,?,?,?,?)",
                customerId, "护理费", new java.math.BigDecimal("120.00"), java.math.BigDecimal.ZERO, "未支付", period, now.plusDays(7), "护理服务费（" + customerName + "）");
        Integer paidBillId = queryId("SELECT id FROM finance_bill WHERE customer_id = ? AND status = '已支付' ORDER BY id DESC LIMIT 1", customerId);
        if (paidBillId != null) {
            jdbc.update("INSERT INTO finance_payment(bill_id, amount, pay_method, operator_id, operator_name, remark) VALUES(?,?,?,?,?,?)",
                    paidBillId, new java.math.BigDecimal("3000.00"), "现金", 1, "admin", "初始缴费");
        }
    }

    private void ensureRole(int id, String name) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM role WHERE id = ?", Integer.class, id);
        if (count == null || count == 0) {
            jdbc.update("INSERT INTO role(id, create_time, is_deleted, name) VALUES(?, NOW(6), 0, ?)", id, name);
        } else {
            jdbc.update("UPDATE role SET name = ?, is_deleted = 0 WHERE id = ?", name, id);
        }
    }

    private void ensureMenu(String title, String icon, String path, int roleId) {
        Integer menuId = queryId("SELECT id FROM menu WHERE path = ? LIMIT 1", path);
        if (menuId == null) {
            jdbc.update("INSERT INTO menu(menus_index, title, icon, path, parent_id) VALUES(NULL, ?, ?, ?, 0)", title, icon, path);
            menuId = queryId("SELECT id FROM menu WHERE path = ? ORDER BY id DESC LIMIT 1", path);
        }
        if (menuId != null) {
            Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM rolemenu WHERE role_id = ? AND menu = ?", Integer.class, roleId, menuId);
            if (count == null || count == 0) {
                jdbc.update("INSERT INTO rolemenu(role_id, menu) VALUES(?, ?)", roleId, menuId);
            }
        }
    }

    private void ensureUser(String username, String nickname, String password, int roleId, String phone,
                            String scopeType, String scopeValue, java.time.LocalDateTime expireTime) {
        Integer id = queryId("SELECT id FROM `user` WHERE username = ?", username);
        if (id == null) {
            jdbc.update("INSERT INTO `user`(create_time, create_by, update_time, update_by, is_deleted, nickname, username, password, sex, email, phone_number, role_id, scope_type, scope_value, expire_time) VALUES(CURDATE(),0,CURDATE(),0,0,?,?,?,?,?,?,?,?,?,?)",
                    nickname, username, password, 1, username + "@neusoft.com", phone, roleId, scopeType, scopeValue, expireTime);
        }
    }

    private void ensureFamilyLink(int userId, int customerId, String relation) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM family_customer WHERE user_id = ? AND customer_id = ?", Integer.class, userId, customerId);
        if (count == null || count == 0) {
            jdbc.update("INSERT INTO family_customer(user_id, customer_id, relation, is_default) VALUES(?,?,?,1)", userId, customerId, relation);
        }
    }

    private Integer queryId(String sql, Object... args) {
        java.util.List<Integer> ids = jdbc.queryForList(sql, Integer.class, args);
        return ids.isEmpty() ? null : ids.get(0);
    }
}
