package com.kenvia.platform.core.usecase;

import com.kenvia.platform.core.domain.User;
import com.kenvia.platform.core.exception.NotFoundException;
import com.kenvia.platform.core.gateway.UserGateway;

import java.util.UUID;

/** Returns the logged-in user. Runs in the caller's scope, so a tenant user can only ever see itself. */
public class GetCurrentUserUseCase {

    private final UserGateway userGateway;

    public GetCurrentUserUseCase(UserGateway userGateway) {
        this.userGateway = userGateway;
    }

    public User execute(UUID userId) {
        return userGateway.findById(userId).orElseThrow(() -> new NotFoundException("Usuário não encontrado."));
    }
}
