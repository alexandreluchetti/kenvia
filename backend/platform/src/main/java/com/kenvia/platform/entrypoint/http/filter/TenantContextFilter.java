package com.kenvia.platform.entrypoint.http.filter;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.Role;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * Translates the authenticated JWT into the data-access scope ({@link TenantContextHolder}):
 * tenant users get their tenant scope; platform admins get system scope; anonymous requests get none.
 * Must run after the bearer token authentication filter.
 */
public class TenantContextFilter extends OncePerRequestFilter {

    public static final String MDC_TENANT = "tenantId";
    public static final String MDC_USER = "userId";

    private final String tenantClaim;
    private final String rolesClaim;

    public TenantContextFilter(String tenantClaim, String rolesClaim) {
        this.tenantClaim = tenantClaim;
        this.rolesClaim = rolesClaim;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        TenantContextHolder.clear();
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof Jwt jwt) {
                bindScope(jwt);
            }
            chain.doFilter(request, response);
        } finally {
            TenantContextHolder.clear();
            MDC.remove(MDC_TENANT);
            MDC.remove(MDC_USER);
        }
    }

    private void bindScope(Jwt jwt) {
        MDC.put(MDC_USER, jwt.getSubject());
        List<String> roles = jwt.getClaimAsStringList(rolesClaim);
        String tenantId = jwt.getClaimAsString(tenantClaim);
        if (roles != null && roles.contains(Role.PLATFORM_ADMIN.name())) {
            TenantContextHolder.setSystem();
        } else if (tenantId != null) {
            TenantContextHolder.setTenant(UUID.fromString(tenantId));
            MDC.put(MDC_TENANT, tenantId);
        }
    }
}
