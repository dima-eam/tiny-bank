package org.eam.tinybank.integration;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.RandomStringUtils;
import org.eam.tinybank.config.ThroughputTestConfiguration;
import org.eam.tinybank.config.properties.ThroughputTestProperties;
import org.eam.tinybank.repository.AccountRepository;
import org.eam.tinybank.repository.UserRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;

/**
 * Sends prompts to the AI bank assistant of the running app and checks what the assistant did in the database.
 * <p>
 * Needs the app running locally with the {@code postgres,ai} profiles, PostgreSQL and Keycloak from
 * docker/docker-compose.yml, and Ollama. Calls the app the same way as {@link TinyBankThroughputIT}: over mutual
 * TLS with a {@code local-user} token.
 * <p>
 * The test context starts only JPA and the repositories, so it needs no security setup. It uses the {@code postgres}
 * profile and keeps its datasource, instead of the embedded database that {@code @DataJpaTest} uses by default, so the
 * repositories read the same database as the app.
 * <p>
 * Each request has no session cookie, so the app starts a new conversation for each prompt.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = Replace.NONE)
@ActiveProfiles("postgres")
@Import(ThroughputTestConfiguration.class)
@Slf4j
public class TinyBankAiChatIT {

    @Autowired
    private ThroughputTestProperties properties;
    @Autowired
    private TestHttpClient client;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private AccountRepository accountRepository;

    /**
     * Checks that the assistant creates a user and an account when asked for a new account with an email.
     */
    @Test
    void shouldCreateUserAndAccount() {
        var email = randomEmail();

        var answer = inquired("I would like to open a new bank account. My email is %s.".formatted(email));

        Assertions.assertTrue(userRepository.existsById(email), "User was not created: answer=" + answer);
        Assertions.assertTrue(accountRepository.existsById(email), "Account was not created: answer=" + answer);
    }

    /**
     * Checks that the assistant asks for an email, and creates nothing, when asked for a new account without one.
     */
    @Test
    void shouldNotCreateWhenNoEmail() {
        var usersBefore = userRepository.count();

        var answer = inquired("I would like to open a new bank account.");

        Assertions.assertTrue(answer.toLowerCase().contains("email"),
                              "Answer does not ask for email: answer=" + answer);
        Assertions.assertEquals(usersBefore, userRepository.count(), "User was created: answer=" + answer);
    }

    /**
     * Checks that the assistant answers a prompt that has nothing to do with the bank, and creates nothing.
     */
    @Test
    void shouldRespondWhenPromptIsUnrelated() {
        var usersBefore = userRepository.count();

        var answer = inquired("What is the capital of France?");

        Assertions.assertFalse(answer.isBlank(), "Answer is empty");
        Assertions.assertEquals(usersBefore, userRepository.count(), "User was created: answer=" + answer);
    }

    /**
     * Sends the prompt to the assistant with the access token and returns the answer. The prompt goes in the form body,
     * because the endpoint reads it as a request parameter.
     */
    private String inquired(String prompt) {
        var request = HttpRequest.newBuilder()
            .uri(URI.create(properties.getBaseUrl() + "/api/chat/inquire"))
            .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_FORM_URLENCODED_VALUE)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.token())
            .POST(HttpRequest.BodyPublishers.ofString("prompt=" + URLEncoder.encode(prompt, StandardCharsets.UTF_8)))
            .build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        log.info("Assistant answered: prompt={}, status={}, answer={}", prompt, response.statusCode(), response.body());
        Assertions.assertEquals(HttpStatus.OK.value(), response.statusCode(),
                                "Chat failed: response=" + response.body());

        return response.body();
    }

    private static String randomEmail() {
        return "%s@test.com".formatted(RandomStringUtils.insecure().nextAlphabetic(8).toLowerCase());
    }

}