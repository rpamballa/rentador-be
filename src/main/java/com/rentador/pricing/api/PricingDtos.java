package com.rentador.pricing.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.UUID;

public final class PricingDtos {

    private PricingDtos() {}

    public record CreateRateRequest(
        @NotNull UUID vehicleClassId,
        @Min(0) long dailyRateCents,
        @Min(0) long deliveryFeeCents,
        @Min(0) long outOfZoneDropoffFeeCents,
        @NotBlank String insuranceTier,
        @Min(0) long insuranceDailyCents,
        Instant effectiveFrom) {}

    public record RateResponse(UUID id, UUID vehicleClassId, long dailyRateCents) {}

    /** Full pricing-rate projection for the admin list/detail views. */
    public record RateDetail(
        UUID id,
        UUID vehicleClassId,
        long dailyRateCents,
        long deliveryFeeCents,
        long outOfZoneDropoffFeeCents,
        String insuranceTier,
        long insuranceDailyCents,
        Instant effectiveFrom,
        Instant effectiveTo,
        boolean active,
        Instant createdAt,
        UUID createdBy) {}

    /**
     * Pricing rates are versioned, immutable snapshots referenced by historical quotes; their
     * pricing fields cannot be edited in place. The only supported mutation is closing the rate's
     * effective window (expiring it). Send {@code effectiveTo} to set the end bound; null leaves it
     * open. To change a price, create a new rate.
     */
    public record UpdateRateRequest(Instant effectiveTo) {}

    public record CreatePromoRequest(
        @NotBlank String code,
        @NotBlank String discountType,
        @Min(1) int discountValue,
        Integer maxUses,
        Instant startsAt,
        Instant expiresAt) {}

    public record PromoResponse(UUID id, String code, String discountType, int discountValue) {}

    /** Full promo-code projection for the admin list/detail views. */
    public record PromoDetail(
        UUID id,
        String code,
        String discountType,
        int discountValue,
        Integer maxUses,
        int usedCount,
        Instant startsAt,
        Instant expiresAt,
        boolean active,
        Instant createdAt) {}

    /** All fields optional; only non-null fields are applied. Used to deactivate or adjust window. */
    public record UpdatePromoRequest(
        Boolean active, Integer maxUses, Instant startsAt, Instant expiresAt) {}
}
