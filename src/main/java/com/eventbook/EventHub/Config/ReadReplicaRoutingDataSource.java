package com.eventbook.EventHub.Config;

import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Routes read-only transactions (@Transactional(readOnly = true)) to the read replica
 * and all write / lock transactions to the primary PostgreSQL database.
 */
public class ReadReplicaRoutingDataSource extends AbstractRoutingDataSource {

    public enum DataSourceType {
        PRIMARY,
        REPLICA
    }

    public static DataSourceType currentTarget() {
        return TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                ? DataSourceType.REPLICA
                : DataSourceType.PRIMARY;
    }

    @Override
    protected Object determineCurrentLookupKey() {
        return currentTarget();
    }
}
