package com.kenvia.platform.entrypoint.http.user;

import com.kenvia.platform.core.usecase.CreateUserUseCase;
import com.kenvia.platform.core.usecase.ListUsersUseCase;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Users of the caller's own tenant (owner only). */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final ListUsersUseCase listUsers;
    private final CreateUserUseCase createUser;

    public UserController(ListUsersUseCase listUsers, CreateUserUseCase createUser) {
        this.listUsers = listUsers;
        this.createUser = createUser;
    }

    @GetMapping
    public List<UserResponse> list() {
        return listUsers.execute().stream().map(UserResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse create(@Valid @RequestBody CreateUserRequest request) {
        return UserResponse.from(createUser.execute(
                new CreateUserUseCase.Command(request.name(), request.email(), request.password(), request.role())));
    }
}
