package com.example.backend_clean_ops.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ManagerAttendanceRequest(@NotBlank @Size(max = 1000) String reason) {}
