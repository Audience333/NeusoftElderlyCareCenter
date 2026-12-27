package com.neusoft.elderlycare.config;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;

/**
 * Flyway 版本化迁移：
 *  - 存量库（含线上库）按 {@link DataUpgradeV2} 升级到 V2 结构后，以版本 2 建立基线（baseline）；
 *  - 之后所有 DDL 变更以 classpath:db/migration/V3+__*.sql 版本化脚本管理，启动时自动执行并记录到 flyway_schema_history；
 *  - 新库同样先由 SchemaUpgrade/DataUpgradeV2 建立完整结构与回填，再以 V2 为基线继续迁移，因此新老库路径一致。
 */
@Component
@Order(3)
public class FlywayUpgrade implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(FlywayUpgrade.class);

    private final DataSource dataSource;

    public FlywayUpgrade(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run(String... args) {
        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .locations("classpath:db/migration")
                    .baselineOnMigrate(true)
                    .baselineVersion("2")
                    .validateOnMigrate(false)
                    .table("flyway_schema_history")
                    .load();
            MigrateResult result = flyway.migrate();
            log.info("Flyway 迁移完成：本次执行 {} 个脚本，当前版本 {}，目标版本 {}", result.migrationsExecuted,
                    result.targetSchemaVersion == null ? result.initialSchemaVersion : result.targetSchemaVersion,
                    result.targetSchemaVersion);
        } catch (Exception e) {
            log.error("Flyway 迁移失败（请检查 db/migration 脚本）：{}", e.getMessage(), e);
        }
    }
}
