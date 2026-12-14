package danhvu.example.identity_service.service;

import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Instant;
import java.util.Date;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import danhvu.example.identity_service.entity.InvalidatedToken;
import danhvu.example.identity_service.entity.User;
import danhvu.example.identity_service.enums.ErrorCode;
import danhvu.example.identity_service.exception.AppException;
import danhvu.example.identity_service.repository.InvalidatedTokenRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class JwtTokenService {
    private final byte[] signingKey;
    private final long validDuration;
    private final long refreshableDuration;
    private final InvalidatedTokenRepository invalidatedTokens;

    public JwtTokenService(
            @Value("${jwt.signerKey}") String signingKey,
            @Value("${jwt.valid-duration}") long validDuration,
            @Value("${jwt.refreshable-duration}") long refreshableDuration,
            InvalidatedTokenRepository invalidatedTokens) {
        this.signingKey = signingKey.getBytes(StandardCharsets.UTF_8);
        if (this.signingKey.length < 64 || validDuration <= 0 || refreshableDuration < validDuration) {
            throw new IllegalArgumentException("JWT key must contain at least 64 bytes; refresh duration must cover token duration");
        }
        this.validDuration = validDuration;
        this.refreshableDuration = refreshableDuration;
        this.invalidatedTokens = invalidatedTokens;
    }

    public String issue(User user) {
        Instant now = Instant.now();
        Set<String> authorities = new TreeSet<>();
        if (user.getRoles() != null) {
            user.getRoles().forEach(role -> {
                authorities.add("ROLE_" + role.getName());
                if (role.getPermissions() != null) {
                    role.getPermissions().forEach(permission -> authorities.add(permission.getName()));
                }
            });
        }
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(user.getId())
                .issuer("socialx")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(validDuration)))
                .jwtID(UUID.randomUUID().toString())
                .claim("scope", String.join(" ", authorities))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS512), claims);
        try {
            jwt.sign(new MACSigner(signingKey));
            return jwt.serialize();
        } catch (JOSEException exception) {
            throw new IllegalStateException("Cannot sign JWT", exception);
        }
    }

    public SignedJWT verify(String token, boolean forRefresh) {
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            if (!JWSAlgorithm.HS512.equals(jwt.getHeader().getAlgorithm())
                    || !jwt.verify(new MACVerifier(signingKey))) {
                throw new AppException(ErrorCode.INVALID_TOKEN);
            }
            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            Instant now = Instant.now();
            if (!"socialx".equals(claims.getIssuer())
                    || claims.getSubject() == null || claims.getSubject().isBlank()
                    || claims.getJWTID() == null || claims.getJWTID().isBlank()
                    || claims.getIssueTime() == null || claims.getExpirationTime() == null
                    || claims.getIssueTime().toInstant().isAfter(now)
                    || !claims.getExpirationTime().after(claims.getIssueTime())) {
                throw new AppException(ErrorCode.INVALID_TOKEN);
            }
            Instant deadline = forRefresh
                    ? claims.getIssueTime().toInstant().plusSeconds(refreshableDuration)
                    : claims.getExpirationTime().toInstant();
            if (!now.isBefore(deadline)) {
                throw new AppException(ErrorCode.TOKEN_EXPIRED);
            }
            if (invalidatedTokens.existsById(claims.getJWTID())) {
                throw new AppException(ErrorCode.INVALID_TOKEN);
            }
            return jwt;
        } catch (ParseException | JOSEException | IllegalArgumentException exception) {
            throw new AppException(ErrorCode.INVALID_TOKEN);
        }
    }

    public void invalidate(SignedJWT jwt) {
        try {
            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            // Keep the entry until this token can no longer be used for refresh.
            Date expiresAt = Date.from(claims.getIssueTime().toInstant().plusSeconds(refreshableDuration));
            InvalidatedToken token = InvalidatedToken.builder()
                    .id(claims.getJWTID()).expiryTime(expiresAt).build();
            if (invalidatedTokens.existsById(token.getId())) {
                throw new AppException(ErrorCode.INVALID_TOKEN);
            }
            invalidatedTokens.saveAndFlush(token);
        } catch (ParseException | DataIntegrityViolationException exception) {
            throw new AppException(ErrorCode.INVALID_TOKEN);
        }
    }
}
