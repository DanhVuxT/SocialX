package danhvu.example.identity_service.service;

import java.util.HashSet;
import java.util.List;
import java.nio.charset.StandardCharsets;

import danhvu.example.identity_service.constant.PredefinedRole;
import danhvu.example.identity_service.dto.request.UserCreateRequest;
import danhvu.example.identity_service.dto.request.UserUpdateRequest;
import danhvu.example.identity_service.dto.response.UserResponse;
import danhvu.example.identity_service.entity.Role;
import danhvu.example.identity_service.entity.User;
import danhvu.example.identity_service.enums.ErrorCode;
import danhvu.example.identity_service.exception.AppException;
import danhvu.example.identity_service.mapper.UserMapper;
import danhvu.example.identity_service.repository.RoleRepository;
import danhvu.example.identity_service.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {
    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final RoleRepository roleRepository;

    @Transactional
    public UserResponse createUser(UserCreateRequest request) {
        validatePasswordLength(request.getPassword());
        if (userRepository.existsByUsername(request.getUsername())) {
            throw new AppException(ErrorCode.USER_EXISTED);
        }
        User user = userMapper.toUser(request);
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        Role userRole = roleRepository.findById(PredefinedRole.USER_ROLE)
                .orElseThrow(() -> new IllegalStateException("USER role has not been initialized"));
        user.setRoles(new HashSet<>(List.of(userRole)));
        try {
            return userMapper.toUserResponse(userRepository.saveAndFlush(user));
        } catch (DataIntegrityViolationException exception) {
            throw new AppException(ErrorCode.USER_EXISTED);
        }
    }

    public UserResponse getMyInfo() {
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        return userMapper.toUserResponse(findUser(userId));
    }

    @PreAuthorize("#userId == authentication.name or hasRole('ADMIN')")
    @Transactional
    public UserResponse updateUser(String userId, UserUpdateRequest request) {
        if (request.getRoles() != null && !isAdmin()) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        if (request.getPassword() != null) {
            validatePasswordLength(request.getPassword());
        }
        User user = findUser(userId);
        if (request.getUsername() != null && !request.getUsername().equals(user.getUsername())
                && userRepository.existsByUsername(request.getUsername())) {
            throw new AppException(ErrorCode.USER_EXISTED);
        }
        if (request.getRoles() != null) {
            var names = new HashSet<>(request.getRoles());
            var roles = roleRepository.findAllById(names);
            if (roles.size() != names.size()) {
                throw new AppException(ErrorCode.ROLE_NOT_FOUND);
            }
            user.setRoles(new HashSet<>(roles));
        }
        userMapper.updateUser(user, request);
        if (request.getPassword() != null) {
            user.setPassword(passwordEncoder.encode(request.getPassword()));
        }
        try {
            return userMapper.toUserResponse(userRepository.saveAndFlush(user));
        } catch (DataIntegrityViolationException exception) {
            throw new AppException(ErrorCode.USER_EXISTED);
        }
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public void deleteUser(String userId) {
        userRepository.delete(findUser(userId));
    }

    @PreAuthorize("hasRole('ADMIN')")
    public List<UserResponse> getUsers() {
        return userRepository.findAll().stream().map(userMapper::toUserResponse).toList();
    }

    @PreAuthorize("#id == authentication.name or hasRole('ADMIN')")
    public UserResponse getUser(String id) {
        return userMapper.toUserResponse(findUser(id));
    }

    private User findUser(String id) {
        return userRepository.findById(id).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_EXISTED));
    }

    private boolean isAdmin() {
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN"));
    }

    private void validatePasswordLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new AppException(ErrorCode.INVALID_PASSWORD);
        }
    }
}
