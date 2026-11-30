package com.kenvia.platform.configuration;

import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.dataprovider.persistence.SpringTransactionGateway;
import com.kenvia.platform.dataprovider.persistence.tenancy.TenantAwareDataSource;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;

/**
 * The application connects with a non-owner, non-superuser role so that PostgreSQL Row-Level Security applies.
 * Flyway uses its own (owner) credentials: {@code spring.flyway.user/password}.
 *
 * <p>The pool ({@link HikariDataSource}) is wrapped by {@link TenantAwareDataSource}, which is the primary
 * {@link DataSource} used by JPA/JDBC. Nothing should use the raw pool directly.</p>
 */
@Configuration(proxyBeanMethods = false)
public class PersistenceConfiguration {

    @Bean
    @ConfigurationProperties("spring.datasource.hikari")
    HikariDataSource hikariPool(DataSourceProperties properties) {
        return properties.initializeDataSourceBuilder().type(HikariDataSource.class).build();
    }

    /** The pool bean is closed by its own lifecycle, hence no destroy method here. */
    @Bean(destroyMethod = "")
    @Primary
    DataSource dataSource(HikariDataSource hikariPool) {
        return new TenantAwareDataSource(hikariPool);
    }

    @Bean
    TransactionGateway transactionGateway(PlatformTransactionManager transactionManager) {
        return new SpringTransactionGateway(new TransactionTemplate(transactionManager));
    }
}
