package com.rentador.shared.security.staff;

import com.rentador.shared.security.staff.StaffDtos.CreateStaffRequest;
import com.rentador.shared.security.staff.StaffDtos.StaffResponse;
import com.rentador.shared.security.staff.StaffDtos.UpdateStaffRequest;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Admin management of staff accounts. ADMIN-only: these are privileged accounts. */
@RestController
@RequestMapping("/api/admin/staff")
@Tag(name = "Admin-Settings")
public class AdminStaffController {

    private final StaffService staffService;

    public AdminStaffController(StaffService staffService) {
        this.staffService = staffService;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List staff", description = "Paginated list of staff accounts.")
    public Page<StaffResponse> list(@PageableDefault(size = 20) Pageable pageable) {
        return staffService.list(pageable);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create staff", description = "Create a staff account with an initial password.")
    public StaffResponse create(@Valid @RequestBody CreateStaffRequest request) {
        return staffService.create(request);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update staff", description = "Change a staff member's role and/or active status.")
    public StaffResponse update(
        @PathVariable UUID id, @Valid @RequestBody UpdateStaffRequest request) {
        return staffService.update(id, request);
    }
}
