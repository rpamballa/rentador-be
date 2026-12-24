package com.rentador.shared.security.staff;

import com.rentador.shared.security.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Request/response shapes for admin staff management. Never exposes the password hash. */
public final class StaffDtos {

    private StaffDtos() {}

    public record StaffResponse(
        UUID id, String email, String firstName, String lastName, Role role, boolean active) {}

    public record CreateStaffRequest(
        @Email @NotBlank String email,
        @NotBlank String firstName,
        @NotBlank String lastName,
        @NotNull Role role,
        @NotBlank @Size(min = 8, max = 200) String password) {}

    /** Both fields optional; supply role to change role, active to enable/disable. */
    public record UpdateStaffRequest(Role role, Boolean active) {}
}
