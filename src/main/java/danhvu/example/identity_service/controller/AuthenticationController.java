package danhvu.example.identity_service.controller;

import danhvu.example.identity_service.dto.request.AuthenticationRequest;
import danhvu.example.identity_service.dto.request.IntrospectRequest;
import danhvu.example.identity_service.dto.request.LogoutRequest;
import danhvu.example.identity_service.dto.request.RefreshRequest;
import danhvu.example.identity_service.dto.response.ApiResponse;
import danhvu.example.identity_service.dto.response.AuthenticationResponse;
import danhvu.example.identity_service.dto.response.IntrospectResponse;
import danhvu.example.identity_service.enums.ApiResponseCode;
import danhvu.example.identity_service.service.AuthenticationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthenticationController {
    private final AuthenticationService authenticationService;

    @PostMapping({"/token", "/log-in"})
    public ApiResponse<AuthenticationResponse> login(@Valid @RequestBody AuthenticationRequest request) {
        return ApiResponse.from(ApiResponseCode.LOGIN_SUCCESS, authenticationService.authenticate(request));
    }

    @PostMapping("/introspect")
    public ApiResponse<IntrospectResponse> introspect(@Valid @RequestBody IntrospectRequest request) {
        return ApiResponse.from(ApiResponseCode.SUCCESS, authenticationService.introspect(request));
    }

    @PostMapping("/refresh")
    public ApiResponse<AuthenticationResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return ApiResponse.from(ApiResponseCode.SUCCESS, authenticationService.refreshToken(request));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(@Valid @RequestBody LogoutRequest request) {
        authenticationService.logout(request);
        return ApiResponse.from(ApiResponseCode.LOGOUT_SUCCESS);
    }
}
