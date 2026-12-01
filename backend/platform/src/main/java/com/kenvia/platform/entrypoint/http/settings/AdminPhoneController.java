package com.kenvia.platform.entrypoint.http.settings;

import com.kenvia.platform.core.domain.messaging.AdminPhone;
import com.kenvia.platform.core.usecase.messaging.AdminPhoneUseCases;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Tenant owner: WhatsApp numbers that manage the store by message (admin agent). */
@RestController
@RequestMapping("/api/settings/admin-phones")
public class AdminPhoneController {

    public record AdminPhoneDto(@NotBlank String phone, String name) {

        static AdminPhoneDto from(AdminPhone phone) {
            return new AdminPhoneDto(phone.phone(), phone.name());
        }
    }

    private final AdminPhoneUseCases adminPhones;

    public AdminPhoneController(AdminPhoneUseCases adminPhones) {
        this.adminPhones = adminPhones;
    }

    @GetMapping
    public List<AdminPhoneDto> list() {
        return adminPhones.list().stream().map(AdminPhoneDto::from).toList();
    }

    @PutMapping
    public List<AdminPhoneDto> replace(@Valid @RequestBody List<@Valid AdminPhoneDto> request) {
        return adminPhones.replaceAll(request.stream()
                        .map(p -> new AdminPhoneUseCases.Entry(p.phone(), p.name())).toList())
                .stream().map(AdminPhoneDto::from).toList();
    }
}
