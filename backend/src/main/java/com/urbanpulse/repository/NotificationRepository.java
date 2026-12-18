package com.urbanpulse.repository;

import com.urbanpulse.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    Page<Notification> findByRecipientId(UUID recipientId, Pageable pageable);
    Page<Notification> findByRecipientIdAndReadFalse(UUID recipientId, Pageable pageable);
    long countByRecipientIdAndReadFalse(UUID recipientId);
}
