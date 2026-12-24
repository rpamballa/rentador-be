package com.rentador.payment.internal;

import com.rentador.customer.CustomerService;
import com.rentador.payment.PaymentService;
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
 * Dev-only: attaches a default (mock) payment method to the seeded dev customer so the booking
 * deposit-hold step succeeds end-to-end without a real Stripe card-setup flow. With the mock
 * gateway, attaching a method also yields a deterministic mock card. Idempotent — skips if the
 * customer already has a payment method. Runs after the customer seeder ({@code @Order}).
 */
@Configuration
@Profile("dev")
public class PaymentMethodSeeder {

    private static final Logger log = LoggerFactory.getLogger(PaymentMethodSeeder.class);
    private static final String DEV_CUSTOMER_EMAIL = "customer@rentador.local";

    /** Runs after the customer seeder (order 0) so the dev customer already exists. */
    private static final int ORDER = 100;

    @Bean
    @Order(ORDER)
    ApplicationRunner seedDevPaymentMethod(
        PaymentService paymentService, CustomerService customerService) {
        return new OrderedRunner(paymentService, customerService);
    }

    private record OrderedRunner(PaymentService paymentService, CustomerService customerService)
        implements ApplicationRunner, Ordered {

        @Override
        public void run(org.springframework.boot.ApplicationArguments args) {
            UUID customerId = customerService.findIdByEmail(DEV_CUSTOMER_EMAIL).orElse(null);
            if (customerId == null) {
                log.warn("Dev customer {} not found; skipping payment-method seed.", DEV_CUSTOMER_EMAIL);
                return;
            }
            if (paymentService.hasPaymentMethod(customerId)) {
                return;
            }
            // Deterministic mock payment-method id; the mock gateway describes it as a visa card.
            String stripePaymentMethodId = "pm_dev_" + customerId.toString().replace("-", "");
            paymentService.attachPaymentMethod(customerId, stripePaymentMethodId, true);
            log.warn(
                "Seeded dev default payment method for customer {} — dev profile only.", customerId);
        }

        @Override
        public int getOrder() {
            return ORDER;
        }
    }
}
