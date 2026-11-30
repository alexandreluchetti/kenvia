package com.kenvia.platform.entrypoint.http.auth;

import com.kenvia.platform.entrypoint.http.user.UserResponse;

import java.time.Instant;

public record LoginResponse(String accessToken, String tokenType, Instant expiresAt, UserResponse user) {
}
