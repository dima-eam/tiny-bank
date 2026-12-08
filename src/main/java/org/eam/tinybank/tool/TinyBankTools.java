package org.eam.tinybank.tool;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eam.tinybank.api.ApiResponse;
import org.eam.tinybank.api.CreateAccountRequest;
import org.eam.tinybank.api.CreateUserRequest;
import org.eam.tinybank.service.AccountService;
import org.eam.tinybank.service.UserService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

@Component
@AllArgsConstructor
@Slf4j
public class TinyBankTools {

    private static final String ANON = "Anon"; // TODO decide later how to activate user

    private final AccountService accountService;
    private final UserService userService;

    @Tool(description = """
        Step 1 of 2 to open a new bank account: creates the user for the email. When a customer asks for a new account
        or user and gives an email, call this tool first, then call createAccount with the same email. If the customer
        gave no email, do not call any tool, ask for the email instead.""")
    public ApiResponse createAnonymousUser(String email) { // TODO return ApiResponse.noEmail() when no email provided
        log.info("Creating anonymous user tool: email={}", email);

        return userService.created(new CreateUserRequest(ANON, ANON, email));
    }

    @Tool(description = """
        Step 2 of 2 to open a new bank account: creates the account for the email. Call this tool only after
        createAnonymousUser was called for the same email and succeeded. Never call it before createAnonymousUser, the
        account cannot be created without the user.""")
    public ApiResponse createAccount(String email) {
        log.info("Creating anonymous user account tool: email={}", email);

        return accountService.created(new CreateAccountRequest(email));
    }

    @Tool(description = "This tool should be called when a customer requests account balance and provided the email.")
    public ApiResponse balance(String email) {
        log.info("Requesting balance tool: email={}", email);

        return accountService.balance(email);
    }

}