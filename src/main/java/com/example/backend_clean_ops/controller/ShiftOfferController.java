package com.example.backend_clean_ops.controller;

import com.example.backend_clean_ops.dto.responses.GetShiftOffersResponse;
import com.example.backend_clean_ops.dto.responses.GetShiftsResponse;
import com.example.backend_clean_ops.service.ResourceAccess;
import com.example.backend_clean_ops.service.ShiftService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/shift-offers")
@RequiredArgsConstructor
public class ShiftOfferController {
    private final ResourceAccess access;
    private final ShiftService shifts;

    @GetMapping
    public GetShiftOffersResponse availableOffers() {
        UUID cleanerId = access.cleaner(null);
        return shifts.getAvailableOffers(access.tenant(null), cleanerId);
    }

    @PostMapping("/{shiftId}/claim")
    public GetShiftsResponse.ShiftDetails claim(@PathVariable UUID shiftId) {
        UUID cleanerId = access.cleaner(null);
        return shifts.claimOffer(access.tenant(null), cleanerId, shiftId);
    }
}
