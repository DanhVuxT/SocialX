package danhvu.example.identity_service.config;

import java.util.HashSet;
import java.util.List;

import danhvu.example.identity_service.constant.PredefinedPermission;
import danhvu.example.identity_service.constant.PredefinedRole;
import danhvu.example.identity_service.entity.Permission;
import danhvu.example.identity_service.entity.Role;
import danhvu.example.identity_service.entity.User;
import danhvu.example.identity_service.repository.PermissionRepository;
import danhvu.example.identity_service.repository.RoleRepository;
import danhvu.example.identity_service.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class ApplicationInitConfig implements ApplicationRunner {
    private final RoleRepository roles;
    private final PermissionRepository permissions;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.admin.username:admin}")
    private String adminUsername;
    @Value("${app.admin.password:}")
    private String adminPassword;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Permission roleRead = permissions.findById(PredefinedPermission.ROLE_READ)
                .orElseGet(() -> permissions.save(Permission.builder().name(PredefinedPermission.ROLE_READ).build()));
        if (!roles.existsById(PredefinedRole.USER_ROLE)) {
            roles.save(Role.builder().name(PredefinedRole.USER_ROLE)
                    .permissions(new HashSet<>(List.of(roleRead))).build());
        }
        Role adminRole = roles.findById(PredefinedRole.ADMIN_ROLE)
                .orElseGet(() -> roles.save(Role.builder().name(PredefinedRole.ADMIN_ROLE)
                        .permissions(new HashSet<>()).build()));
        if (!adminPassword.isBlank() && !users.existsByUsername(adminUsername)) {
            users.save(User.builder().username(adminUsername)
                    .password(passwordEncoder.encode(adminPassword))
                    .roles(new HashSet<>(List.of(adminRole))).build());
        }
    }
}
