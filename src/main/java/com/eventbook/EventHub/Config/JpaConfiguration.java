package com.eventbook.EventHub.Config;

import com.eventbook.EventHub.Config.ReadReplicaRoutingDataSource.DataSourceType;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.flyway.FlywayDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.jdbc.datasource.LazyConnectionDataSourceProxy;

import javax.sql.DataSource;
import java.util.Map;

@Configuration
@EnableJpaAuditing
public class JpaConfiguration {

    private HikariDataSource replicaPoolToClose;

    @Bean(destroyMethod = "close")
    @FlywayDataSource
    public HikariDataSource primaryDataSource(
            @Value("${spring.datasource.url}") String url,
            @Value("${spring.datasource.username}") String username,
            @Value("${spring.datasource.password:}") String password,
            @Value("${spring.datasource.driver-class-name:}") String driverClassName,
            @Value("${spring.datasource.hikari.maximum-pool-size:10}") int maxPoolSize) {
        return createHikariPool("EventHub-Primary-Pool", url, username, password, driverClassName, maxPoolSize, false);
    }

    @Bean
    @Primary
    public DataSource dataSource(
            @Qualifier("primaryDataSource") HikariDataSource primaryDataSource,
            @Value("${spring.datasource.url}") String primaryUrl,
            @Value("${app.datasource.replica.url:}") String replicaUrl,
            @Value("${app.datasource.replica.username:${spring.datasource.username}}") String replicaUsername,
            @Value("${app.datasource.replica.password:${spring.datasource.password:}}") String replicaPassword,
            @Value("${spring.datasource.driver-class-name:}") String driverClassName,
            @Value("${app.datasource.replica.hikari.maximum-pool-size:${spring.datasource.hikari.maximum-pool-size:10}}") int replicaMaxPoolSize) {

        DataSource replicaTarget = primaryDataSource;
        if (replicaUrl != null && !replicaUrl.isBlank() && !replicaUrl.equals(primaryUrl)) {
            HikariDataSource replicaPool = createHikariPool(
                    "EventHub-Replica-Pool",
                    replicaUrl.trim(),
                    replicaUsername,
                    replicaPassword,
                    driverClassName,
                    replicaMaxPoolSize,
                    true
            );
            this.replicaPoolToClose = replicaPool;
            replicaTarget = replicaPool;
        }

        ReadReplicaRoutingDataSource routingDataSource = new ReadReplicaRoutingDataSource();
        routingDataSource.setDefaultTargetDataSource(primaryDataSource);
        routingDataSource.setTargetDataSources(Map.of(
                DataSourceType.PRIMARY, primaryDataSource,
                DataSourceType.REPLICA, replicaTarget
        ));
        routingDataSource.afterPropertiesSet();

        return new LazyConnectionDataSourceProxy(routingDataSource);
    }

    private HikariDataSource createHikariPool(
            String poolName,
            String url,
            String username,
            String password,
            String driverClassName,
            int maxPoolSize,
            boolean readOnly) {
        HikariDataSource dataSource = new HikariDataSource();
        dataSource.setPoolName(poolName);
        dataSource.setJdbcUrl(url);
        dataSource.setUsername(username);
        dataSource.setPassword(password);
        if (driverClassName != null && !driverClassName.isBlank()) {
            dataSource.setDriverClassName(driverClassName);
        }
        dataSource.setMaximumPoolSize(maxPoolSize);
        dataSource.setReadOnly(readOnly);
        return dataSource;
    }

    @PreDestroy
    public void closeReplicaPool() {
        if (replicaPoolToClose != null) {
            replicaPoolToClose.close();
        }
    }
}
