package com.rentador.pricing;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "rentador.pricing")
public record PricingProperties(
    int quoteTtlMinutes, int taxRateBps, long depositMinCents, int depositPercentBps) {

    public PricingProperties {
        if (quoteTtlMinutes <= 0) {
            quoteTtlMinutes = 15;
        }
    }
}
