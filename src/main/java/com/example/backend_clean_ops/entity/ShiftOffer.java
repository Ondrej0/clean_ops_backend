package com.example.backend_clean_ops.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/** A temporary offer for one dated shift, independent of its recurring schedule. */
@Entity
@Table(name = "shift_offer")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ShiftOffer extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shift_id", nullable = false, unique = true)
    private Shift shift;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "offered_by_user_id", nullable = false)
    private User offeredBy;

    @Column(name = "offered_at", nullable = false)
    private LocalDateTime offeredAt;
}
