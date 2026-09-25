package com.eventbook.EventHub.repositories;

import com.eventbook.EventHub.domain.entity.TicketType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface TicketTypeRepository extends JpaRepository<TicketType, UUID> {

    @Query("SELECT tt FROM TicketType tt WHERE tt.id = :id")
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<TicketType> findByIdWithLock(@Param("id") UUID id);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE TicketType tt SET tt.availableQuantity = tt.availableQuantity - 1, " +
            "tt.version = tt.version + 1 WHERE tt.id = :id AND tt.availableQuantity > 0")
    int reserveOne(@Param("id") UUID id);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE TicketType tt SET tt.availableQuantity = tt.availableQuantity + 1, " +
            "tt.version = tt.version + 1 WHERE tt.id = :id " +
            "AND tt.availableQuantity < tt.totalAvailable")
    int releaseOne(@Param("id") UUID id);
}
