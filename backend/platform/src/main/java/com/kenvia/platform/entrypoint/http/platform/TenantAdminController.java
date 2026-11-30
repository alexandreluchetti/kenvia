package com.kenvia.platform.entrypoint.http.platform;

import com.kenvia.platform.core.usecase.CreateTenantUseCase;
import com.kenvia.platform.core.usecase.ListTenantsUseCase;
import com.kenvia.platform.entrypoint.http.user.UserResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** PLATFORM_ADMIN area: tenant registration. */
@RestController
@RequestMapping("/api/platform/tenants")
public class TenantAdminController {

    private final CreateTenantUseCase createTenant;
    private final ListTenantsUseCase listTenants;

    public TenantAdminController(CreateTenantUseCase createTenant, ListTenantsUseCase listTenants) {
        this.createTenant = createTenant;
        this.listTenants = listTenants;
    }

    @GetMapping
    public List<TenantResponse> list() {
        return listTenants.execute().stream().map(TenantResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreateTenantResponse create(@Valid @RequestBody CreateTenantRequest request) {
        CreateTenantUseCase.Result result = createTenant.execute(new CreateTenantUseCase.Command(
                request.slug(), request.name(), request.verticalId(),
                request.ownerName(), request.ownerEmail(), request.ownerPassword()));
        return new CreateTenantResponse(TenantResponse.from(result.tenant()), UserResponse.from(result.owner()));
    }
}
