package com.example.backend_clean_ops.repository;

import com.example.backend_clean_ops.entity.PayrollTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface PayrollTemplateRepository extends JpaRepository<PayrollTemplate, UUID> {
    Optional<PayrollTemplate> findByTenantIdAndId(UUID tenantId, UUID id);
    List<PayrollTemplate> findByTenantIdOrderByName(UUID tenantId);
}
