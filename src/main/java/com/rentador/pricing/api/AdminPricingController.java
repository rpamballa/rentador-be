package com.rentador.pricing.api;

import com.rentador.pricing.PricingService;
import com.rentador.pricing.api.PricingDtos.CreatePromoRequest;
import com.rentador.pricing.api.PricingDtos.CreateRateRequest;
import com.rentador.pricing.api.PricingDtos.PromoDetail;
import com.rentador.pricing.api.PricingDtos.PromoResponse;
import com.rentador.pricing.api.PricingDtos.RateDetail;
import com.rentador.pricing.api.PricingDtos.RateResponse;
import com.rentador.pricing.api.PricingDtos.UpdatePromoRequest;
import com.rentador.pricing.api.PricingDtos.UpdateRateRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
@Tag(name = "Admin-Settings")
public class AdminPricingController {

    private final PricingService pricingService;

    public AdminPricingController(PricingService pricingService) {
        this.pricingService = pricingService;
    }

    @PostMapping("/pricing/rates")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create rate", description = "Add a pricing rate for a vehicle class.")
    public RateResponse createRate(@Valid @RequestBody CreateRateRequest request) {
        return pricingService.createRate(request);
    }

    @GetMapping("/rates")
    @PreAuthorize("hasAnyRole('ADMIN','DISPATCHER','SUPPORT','READONLY')")
    @Operation(summary = "List rates", description = "Paginated list of pricing rates.")
    public Page<RateDetail> listRates(
        @RequestParam(required = false) UUID vehicleClassId,
        @PageableDefault(size = 20) Pageable pageable) {
        return pricingService.listRates(vehicleClassId, pageable);
    }

    @PatchMapping("/rates/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
        summary = "Update rate",
        description =
            "Pricing rates are immutable versioned snapshots; only the effective window can be"
                + " changed. Sets effectiveTo to expire the rate. To change a price, create a new"
                + " rate.")
    public RateDetail updateRate(
        @PathVariable UUID id, @Valid @RequestBody UpdateRateRequest request) {
        return pricingService.updateRate(id, request);
    }

    @PostMapping("/pricing/promos")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create promo", description = "Create a promo code.")
    public PromoResponse createPromo(@Valid @RequestBody CreatePromoRequest request) {
        return pricingService.createPromo(request);
    }

    @GetMapping("/promos")
    @PreAuthorize("hasAnyRole('ADMIN','DISPATCHER','SUPPORT','READONLY')")
    @Operation(summary = "List promos", description = "Paginated list of promo codes.")
    public Page<PromoDetail> listPromos(
        @RequestParam(required = false) Boolean active,
        @PageableDefault(size = 20) Pageable pageable) {
        return pricingService.listPromos(active, pageable);
    }

    @PatchMapping("/promos/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
        summary = "Update promo",
        description = "Deactivate or adjust a promo's usage cap and active window.")
    public PromoDetail updatePromo(
        @PathVariable UUID id, @Valid @RequestBody UpdatePromoRequest request) {
        return pricingService.updatePromo(id, request);
    }
}
