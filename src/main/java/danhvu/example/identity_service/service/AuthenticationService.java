package danhvu.example.identity_service.service;

import java.text.ParseException;

import danhvu.example.identity_service.dto.request.AuthenticationRequest;
import danhvu.example.identity_service.dto.request.IntrospectRequest;
import danhvu.example.identity_service.dto.request.LogoutRequest;
import danhvu.example.identity_service.dto.request.RefreshRequest;
import danhvu.example.identity_service.dto.response.AuthenticationResponse;
import danhvu.example.identity_service.dto.response.IntrospectResponse;
import danhvu.example.identity_service.enums.ErrorCode;
import danhvu.example.identity_service.exception.AppException;
import danhvu.example.identity_service.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthenticationService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokens;

    @Transactional(readOnly = true)
    public AuthenticationResponse authenticate(AuthenticationRequest request) {
        var user = userRepository.findByUsername(request.getUsername())
                .orElseThrow(() -> new AppException(ErrorCode.UNAUTHENTICATED));
        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }
        return AuthenticationResponse.builder().token(tokens.issue(user)).authenticated(true).build();
    }

    public IntrospectResponse introspect(IntrospectRequest request) {
        try {
            tokens.verify(request.getToken(), false);
            return IntrospectResponse.builder().valid(true).build();
        } catch (AppException exception) {
            return IntrospectResponse.builder().valid(false).build();
        }
    }

    @Transactional
    public AuthenticationResponse refreshToken(RefreshRequest request) {
        var jwt = tokens.verify(request.getToken(), true);
        try {
            var user = userRepository.findById(jwt.getJWTClaimsSet().getSubject())
                    .orElseThrow(() -> new AppException(ErrorCode.UNAUTHENTICATED));
            tokens.invalidate(jwt);
            return AuthenticationResponse.builder().token(tokens.issue(user)).authenticated(true).build();
        } catch (ParseException exception) {
            throw new AppException(ErrorCode.INVALID_TOKEN);
        }
    }

    public void logout(LogoutRequest request) {
        try {
            tokens.invalidate(tokens.verify(request.getToken(), true));
        } catch (AppException exception) {
            // Logging out again has the same result as the first logout.
        }
    }
}
