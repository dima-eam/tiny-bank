package org.eam.tinybank.security;

import java.util.Collection;
import java.util.List;
import org.jspecify.annotations.NonNull;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

/**
 * Extracts the roles from JWT and converts them to Spring Security
 * {@link org.springframework.security.core.GrantedAuthority}s. JWT payload format follows the one provided by Keycloak
 * with custom roles mapper, or Microsoft Entra ID: a 'roles' claim with a list of role names.
 * <p>
 * A token without the list is rejected with {@link InvalidBearerTokenException}, so the request fails with 401 and the
 * reason in the WWW-Authenticate header. Spring Security handles only authentication exceptions this way, any other
 * exception would end up as 500.
 */
@Component
public class JwtAuthorityConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    private static final String ROLES_CLAIM = "roles";
    private static final String ROLE_PREFIX = "ROLE_";

    @Override
    public Collection<GrantedAuthority> convert(@NonNull Jwt source) {
        if (!(source.getClaim(ROLES_CLAIM) instanceof List<?> roles)) {
            throw new InvalidBearerTokenException("Token must have '" + ROLES_CLAIM + "' claim with a list of roles");
        }

        // Elements are concatenated as strings, so a list of other types does not fail with ClassCastException
        return roles.stream()
            .<GrantedAuthority>map(r -> new SimpleGrantedAuthority(ROLE_PREFIX + r))
            .toList();
    }

}