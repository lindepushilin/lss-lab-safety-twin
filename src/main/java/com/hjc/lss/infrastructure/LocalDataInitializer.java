package com.hjc.lss.infrastructure;

import java.sql.Connection;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;

/**
 * 本地持久化库的建表与种子数据初始化（仅 local profile）。
 *
 * <p>为什么不用 {@code spring.sql.init}：文件库是持久化的，第二次启动时
 * {@code data-h2.sql} 里的 INSERT 会撞主键，Spring 的自动初始化会直接让应用起不来。
 * 这里改成“建表每次都跑（脚本本身是 CREATE TABLE IF NOT EXISTS）、种子数据只在空库时灌一次”，
 * 既幂等又能让 IDEA 里的数据一直保留。</p>
 *
 * <p>执行顺序用 {@code @Order(1)} 保证在 {@link PasswordSeeder} 之前完成灌数，
 * 否则口令会以 {@code PLAINTEXT:} 原样留在库里，登录必然失败。</p>
 */
@Component
@Profile("local")
@Order(1)
public class LocalDataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LocalDataInitializer.class);

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    public LocalDataInitializer(DataSource dataSource, JdbcTemplate jdbcTemplate) {
        this.dataSource = dataSource;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        execute("db/schema-h2.sql", "建表");
        Integer roles = jdbcTemplate.queryForObject("select count(*) from sys_role", Integer.class);
        if (roles != null && roles > 0) {
            log.info("本地库已存在 {} 个角色，跳过种子数据（保留既有数据）", roles);
            return;
        }
        execute("db/data-h2.sql", "种子数据");
        log.info("本地库首次初始化完成：角色/账号/实验室/网关/设备/测点/规则已灌入");
    }

    private void execute(String script, String what) throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource(script));
        }
        log.info("{} 脚本执行成功：{}", what, script);
    }
}
