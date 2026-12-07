package com.eventbook.EventHub.Config;

import com.eventbook.EventHub.Config.ReadReplicaRoutingDataSource.DataSourceType;
import com.eventbook.EventHub.services.OrganizerAnalyticsService;
import com.eventbook.EventHub.services.impl.EventServiceImpl;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:eventhub_primary_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=VALUE",
        "app.datasource.replica.url=jdbc:h2:mem:eventhub_replica_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=VALUE"
})
class ReadReplicaRoutingIntegrationTest {

    private static final String REPLICA_JDBC_URL =
            "jdbc:h2:mem:eventhub_replica_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=VALUE";

    @Autowired DataSource dataSource;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired EventServiceImpl eventService;
    @Autowired OrganizerAnalyticsService analyticsService;

    @Test
    void readOnlyTransactionsRouteToReplicaAndWritesRouteToPrimary() {
        TransactionTemplate readOnlyTx = new TransactionTemplate(transactionTemplate.getTransactionManager());
        readOnlyTx.setReadOnly(true);

        String primaryUrl = transactionTemplate.execute(status -> {
            assertEquals(DataSourceType.PRIMARY, ReadReplicaRoutingDataSource.currentTarget());
            try (Connection conn = dataSource.getConnection()) {
                return conn.getMetaData().getURL();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        String replicaUrl = readOnlyTx.execute(status -> {
            assertEquals(DataSourceType.REPLICA, ReadReplicaRoutingDataSource.currentTarget());
            try (Connection conn = dataSource.getConnection()) {
                return conn.getMetaData().getURL();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        assertTrue(primaryUrl.contains("eventhub_primary_test"));
        assertTrue(replicaUrl.contains("eventhub_replica_test"));
        assertNotEquals(primaryUrl, replicaUrl);
    }

    @Test
    void searchAndOrganizerAnalyticsQueryTheReplicaDatabase() throws Exception {
        // Run Flyway migrations directly against the separate replica H2 database
        Flyway.configure()
                .dataSource(REPLICA_JDBC_URL, "sa", "")
                .locations("classpath:db/migration")
                .load()
                .migrate();

        UUID organizerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());

        // Seed 1 published event ONLY inside the replica database (NOT in primary!)
        try (Connection conn = DriverManager.getConnection(REPLICA_JDBC_URL, "sa", "")) {
            try (PreparedStatement userPs = conn.prepareStatement(
                    "INSERT INTO users (id, name, email, role, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)")) {
                userPs.setObject(1, organizerId);
                userPs.setString(2, "Replica Organizer");
                userPs.setString(3, "replica-" + organizerId + "@example.com");
                userPs.setString(4, "ROLE_ORGANIZER");
                userPs.setTimestamp(5, now);
                userPs.setTimestamp(6, now);
                userPs.executeUpdate();
            }
            try (PreparedStatement eventPs = conn.prepareStatement(
                    "INSERT INTO events (id, name, venue, status, organizer_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                eventPs.setObject(1, eventId);
                eventPs.setString(2, "Replica Only Concert");
                eventPs.setString(3, "Replica Arena");
                eventPs.setString(4, "PUBLISHED");
                eventPs.setObject(5, organizerId);
                eventPs.setTimestamp(6, now);
                eventPs.setTimestamp(7, now);
                eventPs.executeUpdate();
            }
        }

        // Because both methods are @Transactional(readOnly = true), they read from REPLICA and find the row!
        var searchResult = eventService.searchPublishedEvents("Replica Only", PageRequest.of(0, 10));
        assertEquals(1, searchResult.getTotalElements());
        assertEquals("Replica Only Concert", searchResult.getContent().get(0).getName());

        var analytics = analyticsService.getAnalyticsForOrganizer(organizerId);
        assertEquals(1L, analytics.getTotalEvents());
        assertEquals(1L, analytics.getPublishedEvents());
    }
}
