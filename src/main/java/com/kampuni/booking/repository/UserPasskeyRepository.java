package com.kampuni.booking.repository;

import com.kampuni.booking.domain.UserPasskey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserPasskeyRepository extends JpaRepository<UserPasskey, UUID> {

    @Query("SELECT p FROM UserPasskey p WHERE p.user.email = :email AND p.revokedAt IS NULL")
    List<UserPasskey> findActiveByUserEmail(@Param("email") String email);

    @Query("SELECT p FROM UserPasskey p WHERE p.user.id = :userId AND p.revokedAt IS NULL")
    List<UserPasskey> findActiveByUserId(@Param("userId") UUID userId);

    Optional<UserPasskey> findByCredentialId(byte[] credentialId);
}

