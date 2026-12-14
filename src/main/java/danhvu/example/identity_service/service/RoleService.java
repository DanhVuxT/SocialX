package danhvu.example.identity_service.service;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import danhvu.example.identity_service.dto.request.RoleRequest;
import danhvu.example.identity_service.dto.response.RoleResponse;
import danhvu.example.identity_service.enums.ErrorCode;
import danhvu.example.identity_service.exception.AppException;
import danhvu.example.identity_service.constant.PredefinedRole;
import danhvu.example.identity_service.mapper.RoleMapper;
import danhvu.example.identity_service.repository.PermissionRepository;
import danhvu.example.identity_service.repository.RoleRepository;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@Transactional
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Slf4j
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RoleService {
    RoleRepository roleRepository;
    PermissionRepository permissionRepository;
    RoleMapper roleMapper;

    public RoleResponse create(RoleRequest request) {
        var role = roleMapper.toRole(request);

        var names = request.getPermissions() == null ? Set.<String>of() : request.getPermissions();
        var permissions = permissionRepository.findAllById(names);
        if (permissions.size() != names.size()) {
            throw new AppException(ErrorCode.PERMISSION_NOT_FOUND);
        }
        role.setPermissions(new HashSet<>(permissions));

        role = roleRepository.save(role);
        return roleMapper.toRoleResponse(role);
    }

    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'READ')")
    public List<RoleResponse> getAll() {
        return roleRepository.findAll().stream().map(roleMapper::toRoleResponse).toList();
    }

    public void delete(String role) {
        if (Set.of(PredefinedRole.ADMIN_ROLE, PredefinedRole.USER_ROLE).contains(role)) {
            throw new AppException(ErrorCode.INVALID_INPUT);
        }
        roleRepository.deleteById(role);
    }
}
