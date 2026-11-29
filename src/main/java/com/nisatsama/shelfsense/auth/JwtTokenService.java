package com.nisatsama.shelfsense.auth;

import com.nisatsama.shelfsense.account.Account;
import com.nisatsama.shelfsense.account.AccountRole;
import java.time.Instant;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.stereotype.Service;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

@Service
public class JwtTokenService {
    private final JwtEncoder encoder;
    private final String issuer;
    private final Duration lifetime;
    private final Duration demoLifetime;

    public JwtTokenService(JwtEncoder encoder, @Value("${shelfsense.security.jwt.issuer}") String issuer,
                           @Value("${shelfsense.security.jwt.expiration}") Duration lifetime,
                           DemoProperties demoProperties) {
        this.encoder = encoder;
        this.issuer = issuer;
        this.lifetime = lifetime;
        this.demoLifetime = demoProperties.getTokenExpiration();
    }

    public IssuedToken issue(Authentication authentication) {
        String role = authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_")).map(a -> a.substring(5)).findFirst().orElse("USER");
        return encodeToken(authentication.getName(), role, false, lifetime);
    }

    /**
     * Issues a short-lived, read-only demo JWT for the verified USER-scoped demo account.
     */
    public IssuedToken issueDemo(Account demoAccount) {
        if (demoAccount == null || !demoAccount.isEnabled() || demoAccount.getRole() != AccountRole.USER) {
            throw new AccessDeniedException("Demo session cannot be issued for this account.");
        }
        return encodeToken(demoAccount.getLoginIdentifier(), AccountRole.USER.name(), true, demoLifetime);
    }

    private IssuedToken encodeToken(String subject, String role, boolean demo, Duration ttl) {
        Instant now = Instant.now();
        Instant expires = now.plus(ttl);
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(subject)
                .issuedAt(now)
                .expiresAt(expires)
                .claim("role", role);
        if (demo) {
            claims.claim("demo", true);
        }
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return new IssuedToken(encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue(), expires);
    }

    public record IssuedToken(String value, Instant expiresAt) { }
}
