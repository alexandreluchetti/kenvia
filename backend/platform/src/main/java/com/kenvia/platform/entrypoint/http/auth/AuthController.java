package com.kenvia.platform.entrypoint.http.auth;

import com.kenvia.platform.core.usecase.AuthenticateUserUseCase;
import com.kenvia.platform.core.usecase.GetCurrentUserUseCase;
import com.kenvia.platform.entrypoint.http.user.UserResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api")
public class AuthController {

    private final AuthenticateUserUseCase authenticateUser;
    private final GetCurrentUserUseCase getCurrentUser;

    public AuthController(AuthenticateUserUseCase authenticateUser, GetCurrentUserUseCase getCurrentUser) {
        this.authenticateUser = authenticateUser;
        this.getCurrentUser = getCurrentUser;
    }

    @PostMapping("/auth/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        AuthenticateUserUseCase.Result result = authenticateUser.execute(request.email(), request.password());
        return new LoginResponse(result.token().value(), "Bearer", result.token().expiresAt(),
                UserResponse.from(result.user()));
    }

    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
        return UserResponse.from(getCurrentUser.execute(UUID.fromString(jwt.getSubject())));
    }
}
