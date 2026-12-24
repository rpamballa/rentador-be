package com.rentador.shared.security.staff;

import com.rentador.shared.error.ConflictException;
import com.rentador.shared.error.ResourceNotFoundException;
import com.rentador.shared.error.ValidationException;
import com.rentador.shared.id.IdGenerator;
import com.rentador.shared.security.CurrentUser;
import com.rentador.shared.security.Role;
import com.rentador.shared.security.staff.StaffDtos.CreateStaffRequest;
import com.rentador.shared.security.staff.StaffDtos.StaffResponse;
import com.rentador.shared.security.staff.StaffDtos.UpdateStaffRequest;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Admin management of staff (privileged) accounts. */
@Service
public class StaffService {

    private final StaffUserRepository staff;
    private final PasswordEncoder passwordEncoder;
    private final IdGenerator idGenerator;

    public StaffService(
        StaffUserRepository staff, PasswordEncoder passwordEncoder, IdGenerator idGenerator) {
        this.staff = staff;
        this.passwordEncoder = passwordEncoder;
        this.idGenerator = idGenerator;
    }

    @Transactional(readOnly = true)
    public Page<StaffResponse> list(Pageable pageable) {
        return staff.findAll(pageable).map(StaffService::toResponse);
    }

    @Transactional
    public StaffResponse create(CreateStaffRequest request) {
        String email = request.email().trim();
        if (staff.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("STAFF_EMAIL_TAKEN", "A staff user with that email already exists.");
        }
        StaffUser user =
            new StaffUser(
                idGenerator.newId(),
                email,
                passwordEncoder.encode(request.password()),
                request.firstName().trim(),
                request.lastName().trim(),
                request.role());
        return toResponse(staff.save(user));
    }

    @Transactional
    public StaffResponse update(UUID id, UpdateStaffRequest request) {
        StaffUser user = staff.findById(id).orElseThrow(() -> ResourceNotFoundException.of("StaffUser", id));

        boolean editingSelf = id.equals(CurrentUser.find().map(p -> p.id()).orElse(null));

        if (request.role() != null) {
            if (editingSelf && request.role() != Role.ADMIN && user.getRole() == Role.ADMIN) {
                throw new ValidationException(
                    "STAFF_SELF_DEMOTE", "You cannot remove your own ADMIN role.");
            }
            user.setRole(request.role());
        }

        if (request.active() != null) {
            if (editingSelf && !request.active()) {
                throw new ValidationException(
                    "STAFF_SELF_DEACTIVATE", "You cannot deactivate your own account.");
            }
            user.setActive(request.active());
        }

        return toResponse(user);
    }

    private static StaffResponse toResponse(StaffUser u) {
        return new StaffResponse(
            u.getId(), u.getEmail(), u.getFirstName(), u.getLastName(), u.getRole(), u.isActive());
    }
}
