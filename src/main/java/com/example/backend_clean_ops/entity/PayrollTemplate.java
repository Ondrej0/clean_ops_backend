package com.example.backend_clean_ops.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Getter @Setter
@Table(name = "payroll_export_template", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id","name"}))
public class PayrollTemplate extends BaseEntity {
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(nullable = false, length = 100) private String name;
    @Column(nullable = false, columnDefinition = "text") private String configuration;
    @Column(nullable = false) private int configurationVersion = 1;
    @Column(nullable = false, updatable = false) private UUID createdBy;
    @CreationTimestamp private LocalDateTime createdAt;
    @UpdateTimestamp private LocalDateTime updatedAt;
    @Version private long version;
}
