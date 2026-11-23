package com.example.backend_clean_ops.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import java.time.LocalDateTime;

@Entity
@Table(name = "shift_correction")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ShiftCorrection extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "shift_id", nullable = false)
    private Shift shift;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "original_user_id", nullable = false)
    private User originalUser;
    private LocalDateTime originalActualStart;
    private LocalDateTime originalActualEnd;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "corrected_user_id", nullable = false)
    private User correctedUser;
    private LocalDateTime correctedActualStart;
    private LocalDateTime correctedActualEnd;
    @Lob @Column(nullable = false, columnDefinition = "text") private String reason;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "corrected_by_user_id", nullable = false)
    private User correctedBy;
    @CreationTimestamp @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
