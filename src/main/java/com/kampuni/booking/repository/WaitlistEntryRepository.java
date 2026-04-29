package com.kampuni.booking.repository;

import com.kampuni.booking.domain.WaitlistEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface WaitlistEntryRepository extends JpaRepository<WaitlistEntry, UUID> {
}

