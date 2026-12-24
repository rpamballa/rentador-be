package com.rentador.booking.internal;

import com.rentador.booking.Booking;
import com.rentador.booking.BookingService;
import com.rentador.booking.api.BookingDtos.AssignVehicleRequest;
import com.rentador.shared.error.ConflictException;
import com.rentador.vehicle.VehicleInfo;
import com.rentador.vehicle.VehicleService;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Dev-only convenience: a short while after a booking is CONFIRMED, automatically assign an
 * available vehicle of the booked class and activate it (which starts an IN_PROGRESS trip), so the
 * customer has a live trip to watch without an admin manually dispatching. Reuses the real
 * admin/service methods ({@link BookingService#assignVehicle} and {@link BookingService#activate})
 * — no logic is duplicated. Strictly dev profile; never alters prod behavior.
 *
 * <p>Rather than activating immediately on the {@code BookingConfirmed} event, this runs as a
 * polling job: a CONFIRMED booking is left to "rest" at CONFIRMED for {@link #ACTIVATE_AFTER}
 * (a realistic "reserved, awaiting delivery" state the customer can still cancel) before
 * transitioning to an active trip. This also gives the live-status polling a real progression to
 * show. The poll is idempotent — it only acts on CONFIRMED bookings that have no vehicle assigned
 * yet, so once activated (or assigned by an admin) a booking is no longer picked up.
 */
@Component
@Profile("dev")
class DevBookingAutoActivator {

    private static final Logger log = LoggerFactory.getLogger(DevBookingAutoActivator.class);

    /** How long a booking rests at CONFIRMED before the dev poller auto-activates it. */
    private static final Duration ACTIVATE_AFTER = Duration.ofSeconds(30);

    private final BookingRepository bookings;
    private final BookingService bookingService;
    private final VehicleService vehicleService;
    private final Clock clock;

    DevBookingAutoActivator(
        BookingRepository bookings,
        BookingService bookingService,
        VehicleService vehicleService,
        Clock clock) {
        this.bookings = bookings;
        this.bookingService = bookingService;
        this.vehicleService = vehicleService;
        this.clock = clock;
    }

    /**
     * Polls every 10s for CONFIRMED bookings (with no vehicle yet) that have rested for at least
     * {@link #ACTIVATE_AFTER}, and activates each. Dev profile only, so no ShedLock is needed —
     * dev runs single-instance.
     */
    @Scheduled(fixedDelayString = "PT10S", initialDelayString = "PT10S")
    void activateRestedBookings() {
        var confirmedBefore = clock.instant().minus(ACTIVATE_AFTER);
        for (Booking booking : bookings.findConfirmedAwaitingActivation(confirmedBefore)) {
            tryActivate(booking.getId(), booking.getVehicleClassId());
        }
    }

    private void tryActivate(UUID bookingId, UUID vehicleClassId) {
        try {
            List<VehicleInfo> available = vehicleService.findAvailableByClass(vehicleClassId);
            if (available.isEmpty()) {
                log.warn(
                    "Dev auto-activate: no available vehicle in class {} for booking {}; left CONFIRMED.",
                    vehicleClassId,
                    bookingId);
                return;
            }

            UUID vehicleId = available.get(0).id();
            bookingService.assignVehicle(bookingId, new AssignVehicleRequest(vehicleId));
            bookingService.activate(bookingId);
            log.warn(
                "Dev auto-activate: booking {} assigned vehicle {} and activated (trip IN_PROGRESS) "
                    + "after ~{}s — dev profile only.",
                bookingId,
                vehicleId,
                ACTIVATE_AFTER.toSeconds());
        } catch (ConflictException e) {
            // e.g. the customer already has an active booking (ALREADY_ACTIVE), the booking moved
            // out of CONFIRMED (cancelled / no-show), or a race assigned the vehicle first. Leave
            // the booking as-is; not fatal in dev.
            log.warn(
                "Dev auto-activate skipped for booking {}: {} ({}).",
                bookingId,
                e.getMessage(),
                e.getClass().getSimpleName());
        } catch (RuntimeException e) {
            log.warn("Dev auto-activate failed for booking {}: {}", bookingId, e.toString());
        }
    }
}
