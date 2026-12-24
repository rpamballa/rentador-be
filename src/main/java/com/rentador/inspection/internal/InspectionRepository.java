package com.rentador.inspection.internal;

import com.rentador.inspection.InspectionEnums.Phase;
import com.rentador.inspection.InspectionEnums.ReviewStatus;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;

public interface InspectionRepository extends JpaRepository<Inspection, UUID> {

    boolean existsByTripIdAndPhase(UUID tripId, Phase phase);

    List<Inspection> findByTripId(UUID tripId);

    /**
     * Admin queue. Filters are optional: a null {@code phase} matches any phase; a null
     * {@code reviewStatus} combined with {@code pendingOnly=true} restricts to unreviewed
     * inspections (review_status IS NULL); otherwise {@code reviewStatus} matches exactly.
     */
    @Query(
        """
        select i from Inspection i
        where (:phase is null or i.phase = :phase)
          and (
            (:pendingOnly = true and i.reviewStatus is null)
            or (:pendingOnly = false and (:reviewStatus is null or i.reviewStatus = :reviewStatus))
          )
        """)
    Page<Inspection> findQueue(
        @Param("phase") Phase phase,
        @Param("reviewStatus") ReviewStatus reviewStatus,
        @Param("pendingOnly") boolean pendingOnly,
        Pageable pageable);
}
