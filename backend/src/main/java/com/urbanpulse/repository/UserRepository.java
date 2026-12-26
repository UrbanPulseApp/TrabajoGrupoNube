package com.urbanpulse.repository;

import com.urbanpulse.entity.User;
import com.urbanpulse.enums.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmailIgnoreCase(String email);
    boolean existsByEmailIgnoreCase(String email);
    Page<User> findByRoleAndActiveTrue(Role role, Pageable pageable);
    boolean existsByIdAndRoleAndActiveTrue(UUID id, Role role);
}
