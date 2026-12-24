package com.rentador.booking.internal;

import com.rentador.booking.Booking;
import com.rentador.booking.BookingStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingRepository extends JpaRepository<Booking, UUID> {

    Page<Booking> findByCustomerIdOrderByCreatedAtDesc(UUID customerId, Pageable pageable);

    @Query(
        """
        select b from Booking b
        where (:status is null or b.status = :status)
          and (:customerId is null or b.customerId = :customerId)
          and (:vehicleId is null or b.assignedVehicleId = :vehicleId)
        """)
    Page<Booking> search(
        @Param("status") BookingStatus status,
        @Param("customerId") UUID customerId,
        @Param("vehicleId") UUID vehicleId,
        Pageable pageable);

    /** Count reservations for a class overlapping the window in capacity-consuming states. */
    @Query(
        """
        select count(b) from Booking b
        where b.vehicleClassId = :classId
          and b.status in (com.rentador.booking.BookingStatus.PENDING_PAYMENT,
                           com.rentador.booking.BookingStatus.CONFIRMED,
                           com.rentador.booking.BookingStatus.ACTIVATED)
          and b.pickupAt < :dropoffAt
          and b.dropoffAt > :pickupAt
        """)
    long countOverlapping(
        @Param("classId") UUID classId,
        @Param("pickupAt") Instant pickupAt,
        @Param("dropoffAt") Instant dropoffAt);

    boolean existsByCustomerIdAndStatus(UUID customerId, BookingStatus status);

    @Query(
        """
        select b from Booking b
        where b.status = com.rentador.booking.BookingStatus.CONFIRMED
          and b.pickupAt < :threshold
        """)
    List<Booking> findConfirmedPastPickup(@Param("threshold") Instant threshold);

    /**
     * Dev-only: CONFIRMED bookings with no vehicle yet that have been confirmed (i.e. last touched)
     * before the given instant. Used by the dev delayed auto-activator to leave a confirm-rest
     * window before activating. {@code updatedAt} reflects the confirm transaction commit.
     */
    @Query(
        """
        select b from Booking b
        where b.status = com.rentador.booking.BookingStatus.CONFIRMED
          and b.assignedVehicleId is null
          and b.updatedAt < :confirmedBefore
        """)
    List<Booking> findConfirmedAwaitingActivation(@Param("confirmedBefore") Instant confirmedBefore);

    @Query(value = "select nextval('booking_number_seq')", nativeQuery = true)
    long nextBookingSequence();
}
