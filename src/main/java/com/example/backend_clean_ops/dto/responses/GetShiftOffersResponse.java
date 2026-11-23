package com.example.backend_clean_ops.dto.responses;

import java.time.OffsetDateTime;
import java.util.List;

public record GetShiftOffersResponse(String timezone, List<OfferDetails> offers) {
    public record OfferDetails(GetShiftsResponse.ShiftDetails shift, OffsetDateTime offeredAt,
                               GetShiftsResponse.EmployeeDetails offeredBy) {}
}
