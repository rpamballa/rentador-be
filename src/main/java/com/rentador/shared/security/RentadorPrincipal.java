package com.rentador.shared.security;

import java.util.UUID;

/**
 * Common contract for the authenticated subject, regardless of whether the request
 * was authenticated by JWT (customer) or session cookie (staff).
 */
public interface RentadorPrincipal {

    UUID id();

    Role role();
}
