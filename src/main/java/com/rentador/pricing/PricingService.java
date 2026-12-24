package com.rentador.pricing;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rentador.pricing.api.PricingDtos.CreatePromoRequest;
import com.rentador.pricing.api.PricingDtos.CreateRateRequest;
import com.rentador.pricing.api.PricingDtos.PromoDetail;
import com.rentador.pricing.api.PricingDtos.PromoResponse;
import com.rentador.pricing.api.PricingDtos.RateDetail;
import com.rentador.pricing.api.PricingDtos.RateResponse;
import com.rentador.pricing.api.PricingDtos.UpdatePromoRequest;
import com.rentador.pricing.api.PricingDtos.UpdateRateRequest;
import com.rentador.pricing.internal.PricingQuoteEntity;
import com.rentador.pricing.internal.PricingQuoteRepository;
import com.rentador.pricing.internal.PricingRate;
import com.rentador.pricing.internal.PricingRateRepository;
import com.rentador.pricing.internal.PromoCode;
import com.rentador.pricing.internal.PromoCodeRepository;
import com.rentador.shared.error.ResourceNotFoundException;
import com.rentador.shared.error.ValidationException;
import com.rentador.shared.id.IdGenerator;
import com.rentador.shared.security.CurrentUser;
import com.rentador.vehicle.VehicleClassInfo;
import com.rentador.vehicle.VehicleService;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

/** Public API for the pricing module. */
@Service
public class PricingService {

    private final PricingQuoteRepository quotes;
    private final PricingRateRepository rates;
    private final PromoCodeRepository promos;
    private final VehicleService vehicleService;
    private final PricingProperties properties;
    private final ObjectMapper objectMapper;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public PricingService(
        PricingQuoteRepository quotes,
        PricingRateRepository rates,
        PromoCodeRepository promos,
        VehicleService vehicleService,
        PricingProperties properties,
        ObjectMapper objectMapper,
        IdGenerator idGenerator,
        Clock clock) {
        this.quotes = quotes;
        this.rates = rates;
        this.promos = promos;
        this.vehicleService = vehicleService;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    @Transactional
    public QuoteInfo createQuote(QuoteRequest request) {
        VehicleClassInfo vehicleClass = vehicleService.requireClass(request.vehicleClassId());
        Instant now = clock.instant();
        String tier = request.insuranceTierOrDefault();

        Optional<PricingRate> rate =
            rates
                .findActiveRate(request.vehicleClassId(), tier, now, Limit.of(1))
                .stream()
                .findFirst();

        long dailyRate = rate.map(PricingRate::getDailyRateCents).orElse(vehicleClass.baseDailyRateCents());
        long deliveryFee = rate.map(PricingRate::getDeliveryFeeCents).orElse(0L);
        long insuranceDaily = rate.map(PricingRate::getInsuranceDailyCents).orElse(0L);

        int days = PricingCalculator.billableDays(request.pickupAt(), request.dropoffAt());
        long outOfZone = request.dropoffInZone() ? 0 : request.outOfZoneFeeCents();
        long grossSubtotal = dailyRate * days + deliveryFee + insuranceDaily * days + outOfZone;

        long discount = 0;
        String promoLabel = null;
        if (request.promoCode() != null && !request.promoCode().isBlank()) {
            PromoCode promo =
                promos
                    .findByCode(request.promoCode())
                    .filter(p -> p.isValid(now))
                    .orElseThrow(
                        () -> new ValidationException("INVALID_PROMO", "Promo code is not valid."));
            discount = promo.discountFor(grossSubtotal);
            promoLabel = promo.getCode();
        }

        QuoteComputation computation =
            PricingCalculator.calculate(
                new PricingCalculator.Inputs(
                    request.pickupAt(),
                    request.dropoffAt(),
                    dailyRate,
                    deliveryFee,
                    insuranceDaily,
                    vehicleClass.name(),
                    request.dropoffInZone(),
                    request.outOfZoneFeeCents(),
                    discount,
                    promoLabel,
                    properties.taxRateBps(),
                    properties.depositMinCents(),
                    properties.depositPercentBps()));

        Instant expiresAt = now.plus(properties.quoteTtlMinutes(), ChronoUnit.MINUTES);
        PricingQuoteEntity entity =
            new PricingQuoteEntity(
                idGenerator.newId(),
                request.customerId(),
                request.vehicleClassId(),
                request.pickupAt(),
                request.dropoffAt(),
                request.dropoffInZone(),
                tier,
                writeLineItems(computation.lineItems()),
                computation.subtotalCents(),
                computation.taxCents(),
                computation.totalCents(),
                computation.depositCents(),
                promoLabel,
                computation.discountCents(),
                expiresAt,
                now);
        quotes.save(entity);
        return toInfo(entity, computation.lineItems());
    }

    @Transactional(readOnly = true)
    public QuoteInfo getQuote(UUID quoteId) {
        PricingQuoteEntity q = requireQuote(quoteId);
        return toInfo(q, readLineItems(q.getLineItems()));
    }

    @Transactional(readOnly = true)
    public boolean isQuoteValid(UUID quoteId) {
        return quotes
            .findById(quoteId)
            .map(q -> q.getExpiresAt().isAfter(clock.instant()))
            .orElse(false);
    }

    /** Increments the promo usage counter when a booking using this quote is confirmed. */
    @Transactional
    public void consumePromoForQuote(UUID quoteId) {
        PricingQuoteEntity q = requireQuote(quoteId);
        if (q.getPromoCode() != null) {
            promos.findByCode(q.getPromoCode()).ifPresent(PromoCode::incrementUse);
        }
    }

    // ---- Admin ----

    @Transactional
    public RateResponse createRate(CreateRateRequest req) {
        PricingRate rate =
            new PricingRate(
                idGenerator.newId(),
                req.vehicleClassId(),
                req.dailyRateCents(),
                req.deliveryFeeCents(),
                req.outOfZoneDropoffFeeCents(),
                req.insuranceTier(),
                req.insuranceDailyCents(),
                req.effectiveFrom() == null ? clock.instant() : req.effectiveFrom(),
                clock.instant(),
                CurrentUser.find().map(u -> u.id()).orElse(CurrentUser.SYSTEM_ID));
        rates.save(rate);
        return new RateResponse(rate.getId(), rate.getVehicleClassId(), rate.getDailyRateCents());
    }

    @Transactional(readOnly = true)
    public Page<RateDetail> listRates(UUID vehicleClassId, Pageable pageable) {
        Page<PricingRate> page =
            vehicleClassId == null
                ? rates.findAllByOrderByEffectiveFromDesc(pageable)
                : rates.findByVehicleClassIdOrderByEffectiveFromDesc(vehicleClassId, pageable);
        return page.map(this::toRateDetail);
    }

    @Transactional
    public RateDetail updateRate(UUID id, UpdateRateRequest req) {
        PricingRate rate =
            rates.findById(id).orElseThrow(() -> ResourceNotFoundException.of("PricingRate", id));
        rate.expire(req.effectiveTo());
        rates.save(rate);
        return toRateDetail(rate);
    }

    @Transactional(readOnly = true)
    public Page<PromoDetail> listPromos(Boolean active, Pageable pageable) {
        Page<PromoCode> page =
            active == null
                ? promos.findAllByOrderByCreatedAtDesc(pageable)
                : promos.findByActiveOrderByCreatedAtDesc(active, pageable);
        return page.map(this::toPromoDetail);
    }

    @Transactional
    public PromoDetail updatePromo(UUID id, UpdatePromoRequest req) {
        PromoCode promo =
            promos.findById(id).orElseThrow(() -> ResourceNotFoundException.of("PromoCode", id));
        if (req.active() != null) {
            promo.setActive(req.active());
        }
        if (req.maxUses() != null) {
            promo.setMaxUses(req.maxUses());
        }
        if (req.startsAt() != null) {
            promo.setStartsAt(req.startsAt());
        }
        if (req.expiresAt() != null) {
            promo.setExpiresAt(req.expiresAt());
        }
        promos.save(promo);
        return toPromoDetail(promo);
    }

    private RateDetail toRateDetail(PricingRate r) {
        boolean active = r.getEffectiveTo() == null || r.getEffectiveTo().isAfter(clock.instant());
        return new RateDetail(
            r.getId(),
            r.getVehicleClassId(),
            r.getDailyRateCents(),
            r.getDeliveryFeeCents(),
            r.getOutOfZoneDropoffFeeCents(),
            r.getInsuranceTier(),
            r.getInsuranceDailyCents(),
            r.getEffectiveFrom(),
            r.getEffectiveTo(),
            active,
            r.getCreatedAt(),
            r.getCreatedBy());
    }

    private PromoDetail toPromoDetail(PromoCode p) {
        return new PromoDetail(
            p.getId(),
            p.getCode(),
            p.getDiscountType(),
            p.getDiscountValue(),
            p.getMaxUses(),
            p.getUsedCount(),
            p.getStartsAt(),
            p.getExpiresAt(),
            p.isActive(),
            p.getCreatedAt());
    }

    @Transactional
    public PromoResponse createPromo(CreatePromoRequest req) {
        if (promos.findByCode(req.code()).isPresent()) {
            throw new ValidationException("PROMO_EXISTS", "Promo code already exists.");
        }
        PromoCode promo =
            new PromoCode(
                idGenerator.newId(),
                req.code(),
                req.discountType(),
                req.discountValue(),
                req.maxUses(),
                req.startsAt() == null ? clock.instant() : req.startsAt(),
                req.expiresAt(),
                clock.instant());
        promos.save(promo);
        return new PromoResponse(promo.getId(), req.code(), req.discountType(), req.discountValue());
    }

    // ---- helpers ----

    private PricingQuoteEntity requireQuote(UUID quoteId) {
        return quotes.findById(quoteId).orElseThrow(() -> ResourceNotFoundException.of("Quote", quoteId));
    }

    private QuoteInfo toInfo(PricingQuoteEntity q, List<LineItem> lineItems) {
        return new QuoteInfo(
            q.getId(),
            q.getVehicleClassId(),
            q.getPickupAt(),
            q.getDropoffAt(),
            q.isDropoffInZone(),
            q.getInsuranceTier(),
            lineItems,
            q.getSubtotalCents(),
            q.getDiscountCents(),
            q.getTaxCents(),
            q.getTotalCents(),
            q.getDepositCents(),
            q.getExpiresAt());
    }

    private String writeLineItems(List<LineItem> items) {
        try {
            return objectMapper.writeValueAsString(items);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize line items", e);
        }
    }

    private List<LineItem> readLineItems(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<List<LineItem>>() {});
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read line items", e);
        }
    }
}
