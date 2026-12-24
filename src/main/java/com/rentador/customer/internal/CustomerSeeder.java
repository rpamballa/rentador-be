package com.rentador.customer.internal;

import com.rentador.customer.CustomerService;
import java.time.LocalDate;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

/**
 * Seeds a VERIFIED + ACTIVE customer in dev so the booking flow is immediately exercisable
 * (a verified, active customer is required by {@code Customer.canBook()}). Idempotent:
 * verifies-or-creates the account on every boot. Dev profile only — never runs in prod.
 */
@Configuration
@Profile("dev")
public class CustomerSeeder {

    private static final Logger log = LoggerFactory.getLogger(CustomerSeeder.class);

    static final String DEFAULT_EMAIL = "customer@rentador.local";
    private static final String DEFAULT_PASSWORD = "MatadorDev123!";
    private static final String DEFAULT_PHONE = "+19195550100";
    private static final String DEFAULT_FIRST_NAME = "Dev";
    private static final String DEFAULT_LAST_NAME = "Customer";
    private static final LocalDate DEFAULT_DOB = LocalDate.of(1990, 1, 1);

    /** Runs before the payment-method seeder (which is ordered after this). */
    static final int ORDER = 0;

    @Bean
    @Order(ORDER)
    ApplicationRunner seedDevVerifiedCustomer(CustomerService customerService) {
        return new OrderedRunner(customerService);
    }

    /** Ordered so the payment-method seeder, which depends on this customer, runs afterwards. */
    private record OrderedRunner(CustomerService customerService)
        implements ApplicationRunner, Ordered {

        @Override
        public void run(org.springframework.boot.ApplicationArguments args) {
            UUID id =
                customerService.ensureDevVerifiedCustomer(
                    DEFAULT_EMAIL,
                    DEFAULT_PHONE,
                    DEFAULT_PASSWORD,
                    DEFAULT_FIRST_NAME,
                    DEFAULT_LAST_NAME,
                    DEFAULT_DOB);
            log.warn(
                "Seeded dev VERIFIED+ACTIVE customer {} / {} (id={}) — dev profile only.",
                DEFAULT_EMAIL,
                DEFAULT_PASSWORD,
                id);
        }

        @Override
        public int getOrder() {
            return ORDER;
        }
    }
}
