package org.eam.tinybank.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;

class JwtAuthorityConverterTest {

    private final JwtAuthorityConverter converter = new JwtAuthorityConverter();

    @Test
    void shouldConvertRolesToAuthorities() {
        var jwt = jwt(b -> b.claim("roles", List.of("admin", "user")));

        assertEquals(List.of("ROLE_admin", "ROLE_user"), authorities(jwt));
    }

    /**
     * Checks that list elements of other types are converted to strings and do not fail with ClassCastException.
     */
    @Test
    void shouldConvertNonStringRoles() {
        var jwt = jwt(b -> b.claim("roles", List.of("admin", 42)));

        assertEquals(List.of("ROLE_admin", "ROLE_42"), authorities(jwt));
    }

    @Test
    void shouldRejectTokenWithoutRolesClaim() {
        var jwt = jwt(b -> b.claim("sub", "user"));

        assertThrows(InvalidBearerTokenException.class, () -> converter.convert(jwt));
    }

    /**
     * Checks that a single role that is not in a list is rejected, e.g. when the Keycloak roles mapper is not
     * multivalued.
     */
    @Test
    void shouldRejectRolesClaimThatIsNotList() {
        var jwt = jwt(b -> b.claim("roles", "admin"));

        assertThrows(InvalidBearerTokenException.class, () -> converter.convert(jwt));
    }

    /**
     * Checks that a token without roles fails the request with 401 and the reason in the WWW-Authenticate header, not
     * with 500. Uses the same Spring Security classes as the filter chain in SecurityConfiguration.
     */
    @Test
    void shouldAnswerUnauthorizedForTokenWithoutRoles() {
        var authenticationConverter = new JwtAuthenticationConverter();
        authenticationConverter.setJwtGrantedAuthoritiesConverter(converter);
        var provider = new JwtAuthenticationProvider(token -> jwt(b -> b.claim("sub", "user")));
        provider.setJwtAuthenticationConverter(authenticationConverter);

        var exception = assertThrows(AuthenticationException.class,
                                     () -> provider.authenticate(new BearerTokenAuthenticationToken("token")));
        var response = new MockHttpServletResponse();
        new BearerTokenAuthenticationEntryPoint().commence(new MockHttpServletRequest(), response, exception);

        assertEquals(401, response.getStatus());
        var header = response.getHeader("WWW-Authenticate");
        assertNotNull(header);
        assertTrue(header.contains("error=\"invalid_token\""), header);
        assertTrue(header.contains("'roles' claim"), header);
    }

    private List<String> authorities(Jwt jwt) {
        return Objects.requireNonNull(converter.convert(jwt)).stream().map(GrantedAuthority::getAuthority).toList();
    }

    private static Jwt jwt(UnaryOperator<Jwt.Builder> claims) {
        return claims.apply(Jwt.withTokenValue("token").header("alg", "none")).build();
    }

}