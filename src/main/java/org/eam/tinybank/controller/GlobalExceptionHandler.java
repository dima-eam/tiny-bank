package org.eam.tinybank.controller;

import org.eam.tinybank.api.ApiResponse;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Processes all exceptions/errors to produce same {@link ApiResponse} as for regular calls. Standard Spring MVC
 * exceptions, such as unreadable JSON, a missing request parameter, or an unsupported method, keep their HTTP status
 * (mostly 400 BAD REQUEST); optimistic locking failures are 409 CONFLICT; everything else is 500 INTERNAL SERVER ERROR.
 */
@ControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    /**
     * Another request changed the same entity after this request read it, see {@code UserEntity#version}. Nothing was
     * saved, and the client can repeat the request.
     */
    @ExceptionHandler(value = OptimisticLockingFailureException.class)
    public ResponseEntity<ApiResponse> conflict(OptimisticLockingFailureException exception) {
        var response = ApiResponse.conflict();
        return new ResponseEntity<>(response, response.statusCode());
    }

    @ExceptionHandler(value = Throwable.class)
    public ResponseEntity<ApiResponse> exception(Throwable exception) {
        return new ResponseEntity<>(ApiResponse.error(exception), HttpStatus.INTERNAL_SERVER_ERROR);
    }

    /**
     * Replaces the default problem detail body with {@link ApiResponse}, keeping status and headers.
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception exception,
                                                             Object body,
                                                             HttpHeaders headers,
                                                             HttpStatusCode statusCode,
                                                             WebRequest request) {
        var response = super.handleExceptionInternal(exception, body, headers, statusCode, request);
        if (response == null) { // response is already committed
            return null;
        }

        var apiResponse = statusCode.is4xxClientError()
            ? ApiResponse.invalidRequest(exception)
            : ApiResponse.error(exception);

        return new ResponseEntity<>(apiResponse, response.getHeaders(), response.getStatusCode());
    }

}