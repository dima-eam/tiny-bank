package org.eam.tinybank.integration;

import static org.eam.tinybank.util.Jackson.fromString;
import static reactor.netty.http.HttpConnectionLiveness.log;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.eam.tinybank.config.properties.ThroughputTestProperties;
import org.junit.jupiter.api.Assertions;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.SslBundleKey;
import org.springframework.boot.ssl.jks.JksSslStoreBundle;
import org.springframework.boot.ssl.jks.JksSslStoreDetails;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

/**
 * Encapsulates TLS and OAuth2 enabled HTTP client to be used in integration tests.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public class TestHttpClient {

    private static final String CLIENT_ALIAS = "it";
    // Gets a new token this long before the current one expires, so a request does not reach the app with an expired one
    private static final Duration TOKEN_RENEWAL_MARGIN = Duration.ofSeconds(30);

    private final HttpClient client;
    private final ThroughputTestProperties properties;

    private String accessToken;
    private Instant tokenRenewalTime = Instant.MIN;

    public static TestHttpClient from(ThroughputTestProperties properties) {
        var password = properties.getStorePassword();
        var stores = new JksSslStoreBundle(
            new JksSslStoreDetails("JKS", null, properties.getKeyStore(), password),
            new JksSslStoreDetails("JKS", null, properties.getTrustStore(), password)
        );
        var sslContext = SslBundle.of(stores, SslBundleKey.of(password, CLIENT_ALIAS)).createSslContext();

        return new TestHttpClient(HttpClient.newBuilder().sslContext(sslContext).build(), properties);
    }

    /**
     * Returns the access token of the test user, and gets a new one from Keycloak with the password grant when there is
     * none yet or the current one is about to expire. Keycloak tokens live 5 minutes by default, which a long run
     * outlasts.
     */
    @SneakyThrows
    public String token() {
        if (Instant.now().isBefore(tokenRenewalTime)) {
            return accessToken;
        }

        var form = Map.of(
                "grant_type", "password",
                "client_id", properties.getClientId(),
                "client_secret", properties.getClientSecret(),
                "username", properties.getUsername(),
                "password", properties.getPassword()
            ).entrySet().stream()
            .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
            .collect(Collectors.joining("&"));
        var request = HttpRequest.newBuilder()
            .uri(URI.create(properties.getTokenUrl()))
            .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_FORM_URLENCODED_VALUE)
            .POST(HttpRequest.BodyPublishers.ofString(form))
            .build();
        var requested = Instant.now();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != HttpStatus.OK.value()) {
            Assertions.fail("Token request failed: response=" + response.body());
        }

        var token = fromString(response.body(), TokenResponse.class);
        accessToken = token.accessToken();
        tokenRenewalTime = requested.plusSeconds(token.expiresIn()).minus(TOKEN_RENEWAL_MARGIN);
        log.info("Got access token: username={}, expiresInSeconds={}", properties.getUsername(), token.expiresIn());

        return accessToken;
    }

    @SneakyThrows
    public <T> HttpResponse<T> send(HttpRequest request, BodyHandler<T> handler) {
        return client.send(request, handler);
    }

    /**
     * Fields of the Keycloak token response that the test uses.
     */
    private record TokenResponse(@JsonProperty("access_token") String accessToken,
                                 @JsonProperty("expires_in") long expiresIn) {

    }

}