package org.eam.tinybank.config;

import java.util.Collection;
import org.eam.tinybank.config.properties.ApplicationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableMethodSecurity
@Import(ApplicationProperties.class)
public class SecurityConfiguration {

    private static final String AUDIENCE_CLAIM = "azp";

    @Bean
    SecurityFilterChain oauth2JwtFilterChain(HttpSecurity http,
                                             Converter<Jwt, AbstractAuthenticationToken> jwtRoleConverter) {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/error").permitAll()
                .anyRequest().authenticated())
            .csrf(AbstractHttpConfigurer::disable)
            .oauth2ResourceServer(conf -> conf
                .jwt(customizer -> customizer.jwtAuthenticationConverter(jwtRoleConverter)));

        return http.build();
    }

    @Bean
    JwtAuthenticationConverter jwtRoleConverter(Converter<Jwt, Collection<GrantedAuthority>> jwtAuthorityConverter) {
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwtAuthorityConverter);

        return converter;
    }

    @Bean
    OAuth2TokenValidator<Jwt> jwtTokenValidator(ApplicationProperties properties) {
        return new JwtClaimValidator<String>(AUDIENCE_CLAIM, c -> c.equals(properties.getAudience()));
    }

}