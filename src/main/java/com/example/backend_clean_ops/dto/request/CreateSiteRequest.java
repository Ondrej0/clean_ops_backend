package com.example.backend_clean_ops.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

public record CreateSiteRequest(
        UUID tenantId,
        String name,
        String addressLine1,
        String city,
        String postcode,
        @NotNull @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal hourlyRate
) {}