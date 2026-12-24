package com.rentador.shared.config;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Fails the application fast, under the {@code prod} profile only, if any REQUIRED production
 * secret is blank or absent. All such secrets come from {@code ${ENV:}} placeholders in
 * {@code application.yml}.
 *
 * <p>Background: several external-service beans ({@code PaymentGatewayConfig},
 * {@code IdentityProviderConfig}, {@code StorageConfig}, {@code NotificationSenderConfig}) silently
 * fall back to in-memory mocks when their secret is blank. That fallback is intentional and correct
 * for dev/test, but in production a single missing secret would silently run a mock (e.g. payments
 * that never charge, emails that are only logged) instead of failing. This validator centralizes a
 * startup gate so that misconfiguration aborts the boot with one aggregated error rather than
 * surfacing as silent mock behavior at runtime.
 *
 * <p>{@code JwtKeyProvider} and {@code FieldCipher} already self-gate under {@code prod} (they throw
 * during construction). They are re-validated here so the operator sees the full set of missing keys
 * in a single message; the duplication is harmless because both checks examine the same property.
 *
 * <p>Strictly {@code @Profile("prod")}: dev and test are completely unaffected and keep their mock
 * fallbacks. The validator runs via {@link InitializingBean#afterPropertiesSet()} during context
 * refresh, so a thrown exception aborts {@code ApplicationContext} startup before the server begins
 * serving traffic.
 */
@Configuration
@Profile("prod")
class ProductionSecretsValidator implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(ProductionSecretsValidator.class);

    /**
     * Payments are core to launch; a mock gateway must never run in prod. Drives both the Stripe
     * payment gateway and the Stripe Identity provider (same key).
     */
    @Value("${rentador.stripe.secret-key:}")
    private String stripeSecretKey;

    /** Verifies inbound Stripe payment webhooks; without it events are rejected/unverified. */
    @Value("${rentador.stripe.webhook-secret:}")
    private String stripeWebhookSecret;

    /** Verifies inbound Stripe Identity webhooks (verification results). */
    @Value("${rentador.stripe.identity-webhook-secret:}")
    private String stripeIdentityWebhookSecret;

    @Value("${rentador.storage.r2-account-id:}")
    private String r2AccountId;

    @Value("${rentador.storage.r2-access-key:}")
    private String r2AccessKey;

    @Value("${rentador.storage.r2-secret-key:}")
    private String r2SecretKey;

    @Value("${rentador.storage.r2-bucket:}")
    private String r2Bucket;

    @Value("${rentador.storage.r2-public-base-url:}")
    private String r2PublicBaseUrl;

    @Value("${rentador.jwt.private-key-pem:}")
    private String jwtPrivateKeyPem;

    @Value("${rentador.jwt.public-key-pem:}")
    private String jwtPublicKeyPem;

    @Value("${rentador.cipher.key-base64:}")
    private String cipherKeyBase64;

    @Value("${rentador.postmark.server-token:}")
    private String postmarkServerToken;

    @Value("${rentador.twilio.account-sid:}")
    private String twilioAccountSid;

    @Value("${rentador.twilio.auth-token:}")
    private String twilioAuthToken;

    @Value("${rentador.twilio.from-number:}")
    private String twilioFromNumber;

    @Override
    public void afterPropertiesSet() {
        List<String> missing = new ArrayList<>();

        // Payments + identity (Stripe). The secret key backs both the payment gateway and the
        // identity provider, so a blank value would silently mock both.
        requireSecret(missing, "rentador.stripe.secret-key", stripeSecretKey);
        requireSecret(missing, "rentador.stripe.webhook-secret", stripeWebhookSecret);
        requireSecret(missing, "rentador.stripe.identity-webhook-secret", stripeIdentityWebhookSecret);

        // Object storage (Cloudflare R2). StorageConfig falls back to a mock that hands out
        // placeholder presigned URLs when any of access-key/secret-key/bucket is blank; account-id
        // and public-base-url are also required to produce working upload/public URLs.
        requireSecret(missing, "rentador.storage.r2-account-id", r2AccountId);
        requireSecret(missing, "rentador.storage.r2-access-key", r2AccessKey);
        requireSecret(missing, "rentador.storage.r2-secret-key", r2SecretKey);
        requireSecret(missing, "rentador.storage.r2-bucket", r2Bucket);
        requireSecret(missing, "rentador.storage.r2-public-base-url", r2PublicBaseUrl);

        // Signing/encryption keys. JwtKeyProvider and FieldCipher also self-gate in prod; included
        // here so all missing keys are reported at once.
        requireSecret(missing, "rentador.jwt.private-key-pem", jwtPrivateKeyPem);
        requireSecret(missing, "rentador.jwt.public-key-pem", jwtPublicKeyPem);
        requireSecret(missing, "rentador.cipher.key-base64", cipherKeyBase64);

        // Notification senders. Transactional email/SMS (booking confirmations, verification codes)
        // are required for launch; logging-only senders are unacceptable in prod.
        requireSecret(missing, "rentador.postmark.server-token", postmarkServerToken);
        requireSecret(missing, "rentador.twilio.account-sid", twilioAccountSid);
        requireSecret(missing, "rentador.twilio.auth-token", twilioAuthToken);
        requireSecret(missing, "rentador.twilio.from-number", twilioFromNumber);

        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                "Refusing to start under the 'prod' profile: the following required secrets are "
                    + "blank or absent. Each maps to an external service that would otherwise "
                    + "silently fall back to a mock. Set the corresponding environment variable(s) "
                    + "and restart. Missing: "
                    + String.join(", ", missing));
        }

        log.info("Production secrets validation passed: all required secrets are present.");
    }

    private static void requireSecret(List<String> missing, String propertyKey, String value) {
        if (value == null || value.isBlank()) {
            missing.add(propertyKey);
        }
    }
}
