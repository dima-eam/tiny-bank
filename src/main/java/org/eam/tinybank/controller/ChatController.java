package org.eam.tinybank.controller;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

import jakarta.servlet.http.HttpSession;
import lombok.AllArgsConstructor;
import lombok.SneakyThrows;
import org.eam.tinybank.api.ApiResponse;
import org.eam.tinybank.service.ChatService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Encapsulates endpoints for the AI bank assistant. The conversation is the caller's own session, so a caller never
 * continues the conversation of another caller.
 */
@Profile("ai")
@RestController
@RequestMapping("api/chat")
@AllArgsConstructor
public class ChatController implements RestSupport {

    private final ChatService chatService;

    @SneakyThrows
    @PreAuthorize("hasRole('USER')")
    @PostMapping("inquire")
    String inquire(@RequestParam String prompt, HttpSession session) {
        return chatService.answered(prompt, session.getId());
    }

    @PreAuthorize("hasRole('USER')")
    @GetMapping(path = "history", produces = APPLICATION_JSON_VALUE)
    ResponseEntity<ApiResponse> history(@RequestParam String email, HttpSession session) {
        return responseFrom(chatService.history(email, session.getId()));
    }

}