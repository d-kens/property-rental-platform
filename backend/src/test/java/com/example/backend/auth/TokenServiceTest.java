package com.example.backend.auth;

import com.example.backend.config.JwtConfig;
import com.example.backend.config.JwtProperties;
import com.example.backend.user.Role;
import com.example.backend.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class TokenServiceTest {

    private TokenService tokenService;
    private NimbusJwtDecoder decoder;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        RSAPublicKey publicKey = (RSAPublicKey) keyPair.getPublic();

        JwtProperties properties = new JwtProperties(
                "test-issuer", Duration.ofMinutes(15), publicKey, (RSAPrivateKey) keyPair.getPrivate());
        tokenService = new TokenService(new JwtConfig().jwtEncoder(properties), properties);
        decoder = NimbusJwtDecoder.withPublicKey(publicKey).build();
    }

    @Test
    void generatesSignedTokenWithUserClaims() {
        User user = new User();
        user.setId(42L);
        user.setEmail("jane@example.com");
        user.setRoles(Set.of(Role.TENANT, Role.LANDLORD));

        Jwt jwt = decoder.decode(tokenService.generateAccessToken(user));

        assertThat(jwt.getSubject()).isEqualTo("42");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("test-issuer");
        assertThat(jwt.getClaimAsString("email")).isEqualTo("jane@example.com");
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("LANDLORD", "TENANT");
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void reportsTtlInSeconds() {
        assertThat(tokenService.accessTokenTtlSeconds()).isEqualTo(900);
    }
}
