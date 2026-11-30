package com.kenvia.platform.dataprovider.persistence.tenancy;

import com.kenvia.api.tenant.TenantContextHolder;
import org.springframework.jdbc.datasource.DelegatingDataSource;

import javax.sql.DataSource;
import java.io.Closeable;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

/**
 * Binds every borrowed connection to the scope in {@link TenantContextHolder} by setting the PostgreSQL
 * session variables read by the Row-Level Security policies:
 * <ul>
 *     <li>{@code app.tenant_id}: current tenant, or empty (no tenant rows visible)</li>
 *     <li>{@code app.bypass_rls}: {@code on} only in system scope</li>
 * </ul>
 * Values are always overwritten on checkout, so a pooled connection never leaks a previous tenant.
 */
public class TenantAwareDataSource extends DelegatingDataSource implements Closeable {

    private static final String BIND_SCOPE_SQL =
            "select set_config('app.tenant_id', ?, false), set_config('app.bypass_rls', ?, false)";

    public TenantAwareDataSource(DataSource targetDataSource) {
        super(targetDataSource);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return bindScope(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return bindScope(super.getConnection(username, password));
    }

    private Connection bindScope(Connection connection) throws SQLException {
        String tenantId = TenantContextHolder.currentTenantId().map(Object::toString).orElse("");
        String bypass = TenantContextHolder.isSystemScope() ? "on" : "off";
        try (PreparedStatement statement = connection.prepareStatement(BIND_SCOPE_SQL)) {
            statement.setString(1, tenantId);
            statement.setString(2, bypass);
            statement.execute();
            if (!connection.getAutoCommit()) {
                connection.commit();
            }
            return connection;
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
    }

    @Override
    public void close() throws IOException {
        if (getTargetDataSource() instanceof Closeable closeable) {
            closeable.close();
        }
    }
}
