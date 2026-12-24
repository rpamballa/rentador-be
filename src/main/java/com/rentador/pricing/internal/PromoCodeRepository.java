package com.rentador.pricing.internal;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PromoCodeRepository extends JpaRepository<PromoCode, UUID> {

    Optional<PromoCode> findByCode(String code);

    Page<PromoCode> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<PromoCode> findByActiveOrderByCreatedAtDesc(boolean active, Pageable pageable);
}
