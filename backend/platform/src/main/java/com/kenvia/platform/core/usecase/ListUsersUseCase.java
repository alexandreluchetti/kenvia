package com.kenvia.platform.core.usecase;

import com.kenvia.platform.core.domain.User;
import com.kenvia.platform.core.gateway.UserGateway;

import java.util.List;

/** Lists the users of the current tenant. */
public class ListUsersUseCase {

    private final UserGateway userGateway;

    public ListUsersUseCase(UserGateway userGateway) {
        this.userGateway = userGateway;
    }

    public List<User> execute() {
        return userGateway.findAllByTenantId(CurrentTenant.require());
    }
}
