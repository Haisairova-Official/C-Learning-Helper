package com.cassist.identity;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@Profile("installed")
public class LocalAdminInitializer implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final String initialPassword;

    public LocalAdminInitializer(JdbcTemplate jdbc, PasswordEncoder encoder,
            @Value("${app.bootstrap.admin.password:}") String initialPassword) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.initialPassword = initialPassword;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM app_user)", Boolean.class))) {
            return;
        }
        if (initialPassword.isBlank()) {
            throw new IllegalStateException("首次启动缺少管理员初始密码，请检查 initial-accounts.env。");
        }
        jdbc.update("""
                INSERT INTO app_user (id,username,display_name,password_hash,role,enabled,created_at)
                VALUES (?, 'admin', '管理员', ?, 'ADMIN', TRUE, UTC_TIMESTAMP())
                """, UUID.randomUUID().toString(), encoder.encode(initialPassword));
    }
}
