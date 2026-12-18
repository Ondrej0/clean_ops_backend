package com.example.backend_clean_ops.controller;

import com.example.backend_clean_ops.entity.Tenant;
import com.example.backend_clean_ops.entity.User;
import com.example.backend_clean_ops.enums.UserRole;
import com.example.backend_clean_ops.repository.UserRepository;
import com.example.backend_clean_ops.service.CurrentEmployee;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/profile")
@RequiredArgsConstructor
@Transactional
public class ProfileController {
    private final CurrentEmployee current;
    private final UserRepository users;
    private final PasswordEncoder passwords;

    public record Personal(@NotBlank @Size(max=100) String firstName,
                           @NotBlank @Size(max=100) String lastName,
                           @NotBlank @Email @Size(max=255) String email,
                           @Size(max=50) String phone, @Size(max=500) String address) {
        static Personal from(User u) {
            return new Personal(u.getFirstName(), u.getLastName(), u.getEmail(), u.getPhone(), u.getAddress());
        }
    }

    private static String optional(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    @GetMapping
    public Personal personal() {
        return Personal.from(current.get());
    }

    @PutMapping
    public Personal savePersonal(@Valid @RequestBody Personal p) {
        User u = current.get();
        if (users.findAllByTenantIdAndEmailIgnoreCaseAndActiveTrue(u.getTenant().getId(), p.email())
                .stream().anyMatch(other -> !other.getId().equals(u.getId()))) {
            throw new ResponseStatusException(CONFLICT);
        }
        u.setFirstName(p.firstName().strip());
        u.setLastName(p.lastName().strip());
        u.setEmail(p.email());
        u.setPhone(optional(p.phone()));
        u.setAddress(optional(p.address()));
        return Personal.from(u);
    }

    public record Business(@NotBlank @Size(max=255) String name, @Size(max=50) String companyNumber,
                           @NotBlank @Size(max=255) String contactName,
                           @NotBlank @Email @Size(max=255) String contactEmail,
                           @Size(max=50) String contactPhone,
                           @NotBlank @Size(max=255) String addressLine1, @Size(max=255) String addressLine2,
                           @NotBlank @Size(max=100) String city, @NotBlank @Size(max=20) String postcode,
                           @NotBlank @Size(max=100) String country) {
        static Business from(Tenant t) {
            return new Business(t.getName(), t.getCompanyNumber(), t.getContactName(), t.getContactEmail(),
                    t.getContactPhone(), t.getAddressLine1(), t.getAddressLine2(), t.getCity(),
                    t.getPostcode(), t.getCountry());
        }
    }

    @GetMapping("/business")
    public Business business() {
        return Business.from(current.require(UserRole.MANAGER).getTenant());
    }

    @PutMapping("/business")
    public Business saveBusiness(@Valid @RequestBody Business b) {
        Tenant t = current.require(UserRole.MANAGER).getTenant();
        t.setName(b.name().strip());
        t.setCompanyNumber(optional(b.companyNumber()));
        t.setContactName(b.contactName().strip());
        t.setContactEmail(b.contactEmail());
        t.setContactPhone(optional(b.contactPhone()));
        t.setAddressLine1(b.addressLine1().strip());
        t.setAddressLine2(optional(b.addressLine2()));
        t.setCity(b.city().strip());
        t.setPostcode(b.postcode().strip());
        t.setCountry(b.country().strip());
        return Business.from(t);
    }

    public record PasswordChange(@NotBlank String currentPassword, @NotBlank String newPassword) {
        @Override public String toString() { return "PasswordChange[redacted]"; }
    }

    @PutMapping("/password")
    @ResponseStatus(NO_CONTENT)
    public void changePassword(@Valid @RequestBody PasswordChange request) {
        User u = current.get();
        String next = request.newPassword();
        if (next.codePointCount(0, next.length()) < 12 || next.getBytes(UTF_8).length > 72
                || request.currentPassword().getBytes(UTF_8).length > 72
                || next.equals(request.currentPassword())) {
            throw new ResponseStatusException(BAD_REQUEST);
        }
        if (!passwords.matches(request.currentPassword(), u.getPasswordHash())) {
            throw new ResponseStatusException(FORBIDDEN);
        }
        u.setPasswordHash(passwords.encode(next));
    }
}
