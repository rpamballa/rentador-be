package com.rentador.notification.internal;

import com.rentador.notification.internal.ChannelSenders.EmailSender;
import com.rentador.notification.internal.ChannelSenders.LoggingEmailSender;
import com.rentador.notification.internal.ChannelSenders.LoggingSmsSender;
import com.rentador.notification.internal.ChannelSenders.PostmarkEmailSender;
import com.rentador.notification.internal.ChannelSenders.SmsSender;
import com.rentador.notification.internal.ChannelSenders.TwilioSmsSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class NotificationSenderConfig {

    private static final Logger log = LoggerFactory.getLogger(NotificationSenderConfig.class);

    @Bean
    EmailSender emailSender(
        @Value("${rentador.postmark.server-token:}") String token,
        @Value("${rentador.postmark.from-address:no-reply@rentador.com}") String from) {
        if (token == null || token.isBlank()) {
            log.warn("No Postmark token configured; emails will be logged, not sent.");
            return new LoggingEmailSender();
        }
        return new PostmarkEmailSender(token, from);
    }

    @Bean
    SmsSender smsSender(
        @Value("${rentador.twilio.account-sid:}") String sid,
        @Value("${rentador.twilio.auth-token:}") String token,
        @Value("${rentador.twilio.from-number:}") String from) {
        if (sid == null || sid.isBlank() || token == null || token.isBlank()) {
            log.warn("No Twilio credentials configured; SMS will be logged, not sent.");
            return new LoggingSmsSender();
        }
        return new TwilioSmsSender(sid, token, from);
    }
}
