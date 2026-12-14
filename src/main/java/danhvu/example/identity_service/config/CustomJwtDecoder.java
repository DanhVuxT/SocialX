package danhvu.example.identity_service.config;

import java.text.ParseException;

import danhvu.example.identity_service.exception.AppException;
import danhvu.example.identity_service.service.JwtTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CustomJwtDecoder implements JwtDecoder {
    private final JwtTokenService tokens;

    @Override
    public Jwt decode(String token) throws JwtException {
        try {
            var signed = tokens.verify(token, false);
            var claims = signed.getJWTClaimsSet();
            return Jwt.withTokenValue(token)
                    .headers(headers -> headers.putAll(signed.getHeader().toJSONObject()))
                    .claims(values -> values.putAll(claims.getClaims()))
                    .issuedAt(claims.getIssueTime().toInstant())
                    .expiresAt(claims.getExpirationTime().toInstant())
                    .build();
        } catch (AppException | ParseException exception) {
            throw new BadJwtException("Invalid bearer token", exception);
        }
    }
}
