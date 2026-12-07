package com.eventbook.EventHub.Config;

import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class ShedLockIntegrationTest {

    @Autowired
    private LockProvider lockProvider;

    @Test
    void onlyOneServerCanHoldScheduledLockAtATime() {
        LockConfiguration config = new LockConfiguration(
                Instant.now(),
                "test_shedlock_coordination",
                Duration.ofSeconds(30),
                Duration.ofSeconds(0)
        );

        Optional<SimpleLock> firstServerLock = lockProvider.lock(config);
        assertTrue(firstServerLock.isPresent(), "First server should acquire the ShedLock");

        Optional<SimpleLock> secondServerLock = lockProvider.lock(config);
        assertFalse(secondServerLock.isPresent(), "Second server must be blocked while first holds the lock");

        firstServerLock.get().unlock();

        Optional<SimpleLock> thirdAttemptLock = lockProvider.lock(config);
        assertTrue(thirdAttemptLock.isPresent(), "Lock should be available again after unlock");
        thirdAttemptLock.get().unlock();
    }
}
