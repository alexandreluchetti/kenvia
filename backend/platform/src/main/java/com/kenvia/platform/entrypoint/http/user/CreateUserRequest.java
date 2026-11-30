package com.kenvia.platform.entrypoint.http.user;

import com.kenvia.platform.core.domain.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateUserRequest(@NotBlank String name, @NotBlank @Email String email, @NotBlank String password,
                                @NotNull Role role) {
}
