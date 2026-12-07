package org.eam.tinybank.service;

import com.google.common.annotations.VisibleForTesting;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import org.eam.tinybank.api.ApiResponse;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Asks the AI bank assistant. Each conversation has its own id, e.g. the caller's session, so callers never see each
 * other's conversations.
 */
@Profile("ai")
@Component
@AllArgsConstructor
@Slf4j
public class ChatService {

    private static final int MAX_EMAIL_LENGTH = 254;
    private static final Pattern SAFE_EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+");

    private final ChatClient chatClient;

    public String answered(@NonNull String prompt, @NonNull String conversationId) {
        log.info("General inquiry: prompt={}", prompt);

        var response = chatClient.prompt()
            .user(prompt)
            .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
            .call()
            .content();
        log.info("AI response: message={}", response);

        return response;
    }

    /**
     * Asks about the account history of the email. A malformed or dangerous email gets an error and never reaches the
     * log, the vector store or the model.
     */
    public ApiResponse history(@NonNull String email, @NonNull String conversationId) {
        return sanitized(email)
            .map(filter -> ApiResponse.chatAnswer(history(email, filter, conversationId)))
            .orElseGet(() -> ApiResponse.invalidEmail(email));
    }

    private String history(String email, String filter, String conversationId) {
        log.info("Account history: email={}, conversationId={}", email, conversationId);

        var response = chatClient.prompt()
            .user("Retrieve account history for email %s".formatted(email))
            .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
            .advisors(a -> a.param(QuestionAnswerAdvisor.FILTER_EXPRESSION, filter))
            .call()
            .content();
        log.info("AI response: conversationId={}, message={}", conversationId, response);

        return response;
    }

    /**
     * Returns the vector store filter that matches the email, as text, because the advisor takes only text, or empty if
     * the email is malformed or dangerous. Only letters, digits and {@code . _ % + -} are allowed around the {@code @},
     * and the domain needs a dot, so the email has no quote or backslash to break out of the filter string, e.g.
     * {@code x' || email != 'x} that would match the history of every account, no space or line break to write
     * instructions to the model or fake log lines, and no more than 254 characters, the longest valid address.
     */
    @VisibleForTesting
    static Optional<String> sanitized(@NonNull String email) {
        return Optional.of(email)
            .filter(e -> e.length() <= MAX_EMAIL_LENGTH)
            .filter(e -> SAFE_EMAIL.matcher(e).matches())
            .map("email == '%s'"::formatted);
    }

}