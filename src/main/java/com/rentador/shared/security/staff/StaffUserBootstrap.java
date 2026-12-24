package com.rentador.shared.security.staff;

import com.rentador.shared.id.IdGenerator;
import com.rentador.shared.security.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.util.StringUtils;

/**
 * Provisions the first admin account in production.
 *
 * <p>Dev uses {@link StaffUserSeeder} (hard-coded default admin); production has no such default,
 * so this runner bootstraps a single admin from environment-provided config the first time the
 * application starts against an empty {@code staff_user} table.
 *
 * <p>Behaviour:
 *
 * <ul>
 *   <li>Staff users already exist &rarr; no-op (never overwrites or creates duplicates).
 *   <li>No staff users AND both {@code RENTADOR_BOOTSTRAP_ADMIN_EMAIL} /
 *       {@code RENTADOR_BOOTSTRAP_ADMIN_PASSWORD} are set &rarr; create one {@link Role#ADMIN}. Only
 *       the email is logged; the password is never logged.
 *   <li>No staff users AND the vars are blank &rarr; log a WARNING naming the env vars to set and
 *       continue. Startup is intentionally <em>non-fatal</em>: a fresh deploy may set the vars on a
 *       later restart, and failing startup would take the whole service down (including healthy
 *       customer/webhook traffic) just because an admin has not been seeded yet.
 * </ul>
 */
@Configuration
@Profile("prod")
public class StaffUserBootstrap {

    private static final Logger log = LoggerFactory.getLogger(StaffUserBootstrap.class);

    @Bean
    ApplicationRunner bootstrapAdmin(
        StaffUserRepository repository,
        PasswordEncoder passwordEncoder,
        IdGenerator idGenerator,
        @Value("${rentador.bootstrap-admin.email:}") String email,
        @Value("${rentador.bootstrap-admin.password:}") String password) {
        return args -> {
            if (repository.count() > 0) {
                return;
            }
            if (!StringUtils.hasText(email) || !StringUtils.hasText(password)) {
                log.warn(
                    "No staff users exist and no bootstrap admin is configured. The admin API is"
                        + " unusable until an admin exists. Set RENTADOR_BOOTSTRAP_ADMIN_EMAIL and"
                        + " RENTADOR_BOOTSTRAP_ADMIN_PASSWORD and restart to provision the first"
                        + " admin.");
                return;
            }
            repository.save(
                new StaffUser(
                    idGenerator.newId(),
                    email,
                    passwordEncoder.encode(password),
                    "Bootstrap",
                    "Admin",
                    Role.ADMIN));
            log.info("Bootstrapped initial admin account {} from environment config.", email);
        };
    }
}
