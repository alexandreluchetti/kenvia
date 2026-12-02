package com.kenvia.tenancy;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.Role;
import com.kenvia.platform.core.usecase.CreateTenantUseCase;
import com.kenvia.platform.dataprovider.persistence.tenant.TenantJpaEntity;
import com.kenvia.platform.dataprovider.persistence.tenant.TenantJpaRepository;
import com.kenvia.platform.dataprovider.persistence.user.UserJpaEntity;
import com.kenvia.platform.dataprovider.persistence.user.UserJpaRepository;
import com.kenvia.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Proves isolation at the DATABASE level: queries below have no tenant filter at all
 * ({@code findAll}, raw SQL), so whatever is hidden is hidden by PostgreSQL RLS.
 */
class TenantIsolationIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    CreateTenantUseCase createTenant;
    @Autowired
    UserJpaRepository userRepository;
    @Autowired
    TenantJpaRepository tenantRepository;
    @Autowired
    JdbcTemplate jdbc;

    private UUID tenantA;
    private UUID tenantB;

    @BeforeEach
    void createTwoTenants() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        tenantA = createTenant.execute(new CreateTenantUseCase.Command("tenant-a-" + suffix, "Tenant A",
                "restaurant", "Owner A", "owner-a-" + suffix + "@example.com", "password-a")).tenant().id();
        tenantB = createTenant.execute(new CreateTenantUseCase.Command("tenant-b-" + suffix, "Tenant B",
                "restaurant", "Owner B", "owner-b-" + suffix + "@example.com", "password-b")).tenant().id();
    }

    @AfterEach
    void clearScope() {
        TenantContextHolder.clear();
    }

    @Test
    void applicationConnectsWithRoleSubjectToRls() {
        Map<String, Object> role = jdbc.queryForMap(
                "select current_user as name, rolsuper, rolbypassrls from pg_roles where rolname = current_user");

        assertThat(role.get("name")).isEqualTo(APP_ROLE);
        assertThat(role.get("rolsuper")).isEqualTo(false);
        assertThat(role.get("rolbypassrls")).isEqualTo(false);
    }

    /** Guard for new tables: anything with a tenant_id column must have RLS enabled AND forced, with a policy. */
    @Test
    void everyTenantTableHasForcedRowLevelSecurity() {
        List<String> unprotected = jdbc.queryForList("""
                select c.relname
                  from pg_class c
                  join pg_namespace n on n.oid = c.relnamespace
                 where n.nspname = 'public' and c.relkind = 'r'
                   and exists (select 1 from information_schema.columns col
                                where col.table_schema = 'public' and col.table_name = c.relname
                                  and col.column_name = 'tenant_id')
                   and (not c.relrowsecurity or not c.relforcerowsecurity
                        or not exists (select 1 from pg_policies p where p.schemaname = 'public'
                                                                      and p.tablename = c.relname))
                """, String.class);

        assertThat(unprotected).isEmpty();
        assertThat(jdbc.queryForList("select tablename from pg_policies where schemaname = 'public'", String.class))
                .contains("carts", "orders", "order_events", "payment_charges", "daily_menus", "conversations", "users");
    }

    @Test
    void tenantSeesOnlyItsOwnUsers() {
        List<UserJpaEntity> seenByA = TenantContextHolder.callInTenant(tenantA, userRepository::findAll);
        List<UserJpaEntity> seenByB = TenantContextHolder.callInTenant(tenantB, userRepository::findAll);

        assertThat(seenByA).isNotEmpty().allSatisfy(u -> assertThat(u.getTenantId()).isEqualTo(tenantA));
        assertThat(seenByB).isNotEmpty().allSatisfy(u -> assertThat(u.getTenantId()).isEqualTo(tenantB));
    }

    @Test
    void tenantSeesOnlyItsOwnTenantRow() {
        List<TenantJpaEntity> seenByA = TenantContextHolder.callInTenant(tenantA, tenantRepository::findAll);

        assertThat(seenByA).extracting(TenantJpaEntity::getId).containsExactly(tenantA);
    }

    @Test
    void tenantCannotReadAnotherTenantById() {
        boolean found = TenantContextHolder.callInTenant(tenantA, () -> tenantRepository.findById(tenantB).isPresent());

        assertThat(found).isFalse();
    }

    @Test
    void rawSqlIsAlsoFiltered() {
        Integer otherTenantUsers = TenantContextHolder.callInTenant(tenantA, () -> jdbc.queryForObject(
                "select count(*) from users where tenant_id = ?", Integer.class, tenantB));

        assertThat(otherTenantUsers).isZero();
    }

    @Test
    void withoutScopeNothingIsVisible() {
        assertThat(userRepository.findAll()).isEmpty();
        assertThat(tenantRepository.findAll()).isEmpty();
    }

    @Test
    void platformAdminIsInvisibleToTenants() {
        Integer admins = TenantContextHolder.callInTenant(tenantA, () -> jdbc.queryForObject(
                "select count(*) from users where role = 'PLATFORM_ADMIN'", Integer.class));
        Integer adminsInSystemScope = TenantContextHolder.callAsSystem(() -> jdbc.queryForObject(
                "select count(*) from users where role = 'PLATFORM_ADMIN'", Integer.class));

        assertThat(admins).isZero();
        assertThat(adminsInSystemScope).isEqualTo(1);
    }

    @Test
    void tenantCannotInsertRowsIntoAnotherTenant() {
        UserJpaEntity intruder = new UserJpaEntity(UUID.randomUUID(), tenantB, "intruder-" + UUID.randomUUID()
                + "@example.com", "hash", "Intruder", Role.TENANT_ATTENDANT, true, Instant.now(), true);

        assertThatThrownBy(() -> TenantContextHolder.runInTenant(tenantA, () -> userRepository.saveAndFlush(intruder)))
                .rootCause().hasMessageContaining("row-level security policy");
    }

    @Test
    void tenantCannotUpdateAnotherTenantRows() {
        Integer updated = TenantContextHolder.callInTenant(tenantA, () -> jdbc.update(
                "update users set name = 'hacked' where tenant_id = ?", tenantB));

        assertThat(updated).isZero();
    }
}
