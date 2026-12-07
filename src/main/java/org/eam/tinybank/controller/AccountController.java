package org.eam.tinybank.controller;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

import lombok.AllArgsConstructor;
import org.eam.tinybank.api.ApiResponse;
import org.eam.tinybank.api.CreateAccountRequest;
import org.eam.tinybank.api.DepositRequest;
import org.eam.tinybank.api.TransferRequest;
import org.eam.tinybank.api.WithdrawRequest;
import org.eam.tinybank.service.AccountService;
import org.eam.tinybank.service.IdempotencyService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Encapsulates endpoints for account operations, such as create and deposit. User must have a user profile created
 * beforehand. NOTE that there are only two possible HTTP statuses in responses: 200 OK and 400 BAD REQUEST, even though
 * 201 CREATED might be useful.
 */
@RestController
@RequestMapping("/api/account")
@AllArgsConstructor
class AccountController implements RestSupport {

    /**
     * Header with a key the client creates for each operation and sends again when it retries the operation, see
     * {@link IdempotencyService}. Required by the endpoints that move money, because without a key the server can't
     * tell a retry from a new operation with the same amount. The other endpoints can be safely repeated.
     */
    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final AccountService accountService;
    private final IdempotencyService idempotencyService;

    @PreAuthorize("hasRole('USER')")
    @PostMapping(path = "create", consumes = APPLICATION_JSON_VALUE, produces = APPLICATION_JSON_VALUE)
    ResponseEntity<ApiResponse> create(@RequestBody CreateAccountRequest request) {
        return responseFrom(accountService.created(request));
    }

    @PreAuthorize("hasRole('USER')")
    @PostMapping(path = "deposit", consumes = APPLICATION_JSON_VALUE, produces = APPLICATION_JSON_VALUE)
    ResponseEntity<ApiResponse> deposit(@RequestHeader(IDEMPOTENCY_KEY) String key,
                                        @RequestBody DepositRequest request) {
        return responseFrom(idempotencyService.once(key, request, () -> accountService.deposited(request)));
    }

    @PreAuthorize("hasRole('USER')")
    @PostMapping(path = "withdraw", consumes = APPLICATION_JSON_VALUE, produces = APPLICATION_JSON_VALUE)
    ResponseEntity<ApiResponse> withdraw(@RequestHeader(IDEMPOTENCY_KEY) String key,
                                         @RequestBody WithdrawRequest request) {
        return responseFrom(idempotencyService.once(key, request, () -> accountService.withdrawn(request)));
    }

    @PreAuthorize("hasRole('USER')")
    @PostMapping(path = "transfer", consumes = APPLICATION_JSON_VALUE, produces = APPLICATION_JSON_VALUE)
    ResponseEntity<ApiResponse> transfer(@RequestHeader(IDEMPOTENCY_KEY) String key,
                                         @RequestBody TransferRequest request) {
        return responseFrom(idempotencyService.once(key, request, () -> accountService.transferred(request)));
    }

    @PreAuthorize("hasRole('USER')")
    @GetMapping(path = "balance", produces = APPLICATION_JSON_VALUE)
    ResponseEntity<ApiResponse> balance(@RequestParam String email) {
        return responseFrom(accountService.balance(email));
    }

    @PreAuthorize("hasRole('USER')")
    @GetMapping(path = "history", produces = APPLICATION_JSON_VALUE)
    ResponseEntity<ApiResponse> history(@RequestParam String email) {
        return responseFrom(accountService.history(email));
    }

}