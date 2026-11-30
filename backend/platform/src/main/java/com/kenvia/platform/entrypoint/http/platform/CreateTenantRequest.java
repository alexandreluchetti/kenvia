package com.kenvia.platform.entrypoint.http.platform;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record CreateTenantRequest(
        @NotBlank String slug,
        @NotBlank String name,
        @NotBlank String verticalId,
        @NotBlank String ownerName,
        @NotBlank @Email String ownerEmail,
        @NotBlank String ownerPassword) {
}
