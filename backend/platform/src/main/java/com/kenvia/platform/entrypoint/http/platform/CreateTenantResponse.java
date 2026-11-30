package com.kenvia.platform.entrypoint.http.platform;

import com.kenvia.platform.entrypoint.http.user.UserResponse;

public record CreateTenantResponse(TenantResponse tenant, UserResponse owner) {
}
