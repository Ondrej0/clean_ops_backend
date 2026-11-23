package com.example.backend_clean_ops.repository;

import com.example.backend_clean_ops.entity.ShiftCorrection;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface ShiftCorrectionRepository extends JpaRepository<ShiftCorrection, UUID> {}
