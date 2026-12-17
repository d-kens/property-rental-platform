package com.example.backend.auth.service;

import com.example.backend.auth.entity.RefreshToken;
import com.example.backend.auth.repository.RefreshTokenRepository;
import com.example.backend.config.JwtConfig;
import com.example.backend.config.JwtProperties;
import com.example.backend.user.entity.Role;
import com.example.backend.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class TokenServiceTest {

    private TokenService tokenService;
    private NimbusJwtDecoder decoder;
    private RefreshTokenRepository refreshTokenRepository;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        RSAPublicKey publicKey = (RSAPublicKey) keyPair.getPublic();

        JwtProperties properties = new JwtProperties(
                "test-issuer", Duration.ofMinutes(15), Duration.ofDays(7), publicKey, (RSAPrivateKey) keyPair.getPrivate());
        refreshTokenRepository = mock(RefreshTokenRepository.class);
        tokenService = new TokenService(new JwtConfig().jwtEncoder(properties), properties, refreshTokenRepository);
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

    @Test
    void createsRefreshTokenAndStoresOnlyItsHash() {
        User user = new User();
        user.setId(42L);

        String rawToken = tokenService.createRefreshToken(user);

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());
        RefreshToken saved = captor.getValue();

        assertThat(rawToken).hasSize(43).matches("[A-Za-z0-9_-]+");
        assertThat(saved.getUser()).isSameAs(user);
        assertThat(saved.getSessionId()).hasSize(36);
        assertThat(saved.getTokenHash()).isEqualTo(tokenService.hashToken(rawToken)).isNotEqualTo(rawToken);
        assertThat(saved.getExpiresAt()).isCloseTo(LocalDateTime.now().plusDays(7), within(Duration.ofSeconds(5)));
        assertThat(saved.getRevokedAt()).isNull();
    }

    @Test
    void keepsSessionWhenRotatingRefreshToken() {
        tokenService.createRefreshToken(new User(), "session");

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());
        assertThat(captor.getValue().getSessionId()).isEqualTo("session");
    }

    @Test
    void createsDifferentRefreshTokensEachTime() {
        User user = new User();

        assertThat(tokenService.createRefreshToken(user)).isNotEqualTo(tokenService.createRefreshToken(user));
    }

    @Test
    void hashesRefreshTokenAsSha256Hex() {
        assertThat(tokenService.hashToken("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }
}
