//package com.spidlily.urlshortener.exception;
//
//import org.springframework.http.HttpStatus;
//import org.springframework.web.bind.MethodArgumentNotValidException;
//import org.springframework.web.bind.annotation.*;
//
//import java.util.HashMap;
//import java.util.Map;
//
//@RestControllerAdvice
//public class GlobalExceptionHandler {
//
//    @ExceptionHandler(MethodArgumentNotValidException.class)
//    @ResponseStatus(HttpStatus.BAD_REQUEST)
//    public Map<String, String> handleValidationException(MethodArgumentNotValidException ex) {
//
//        Map<String, String> errors = new HashMap<>();
//
//        ex.getBindingResult().getFieldErrors().forEach(error ->
//                errors.put(error.getField(), error.getDefaultMessage())
//        );
//
//        return errors;
//    }
//
//    @ExceptionHandler(UrlNotFoundException.class)
//    @ResponseStatus(HttpStatus.NOT_FOUND)
//    public Map<String, String> handleUrlNotFound(UrlNotFoundException ex) {
//        return Map.of(
//                "error", ex.getMessage()
//        );
//    }
//
//    @ExceptionHandler(UrlExpiredException.class)
//    @ResponseStatus(HttpStatus.GONE)
//    public Map<String, String> handleUrlExpired(UrlExpiredException ex) {
//        return Map.of(
//                "error", ex.getMessage()
//        );
//    }
//
//    @ExceptionHandler(UrlInactiveException.class)
//    @ResponseStatus(HttpStatus.GONE)
//    public Map<String, String> handleUrlInactive(UrlInactiveException ex) {
//        return Map.of(
//                "error", ex.getMessage()
//        );
//    }
//
//    @ExceptionHandler(AccountLockedException.class)
//    @ResponseStatus(HttpStatus.LOCKED)
//    public Map<String, String> handleAccountLocked(AccountLockedException ex) {
//        return Map.of("error", ex.getMessage());
//    }
//
//    @ExceptionHandler(TooManyRequestsException.class)
//    @ResponseStatus(HttpStatus.TOO_MANY_REQUESTS)
//    public Map<String, String> handleTooManyRequests(TooManyRequestsException ex) {
//        return Map.of("error", ex.getMessage());
//    }
//
//    @ExceptionHandler(SlugConflictException.class)
//    @ResponseStatus(HttpStatus.CONFLICT)
//    public Map<String, String> handleSlugConflict(SlugConflictException ex) {
//        return Map.of("error", ex.getMessage());
//    }
//
//    @ExceptionHandler(UnsafeUrlException.class)
//    @ResponseStatus(HttpStatus.BAD_REQUEST)
//    public Map<String, String> handleUnsafeUrl(UnsafeUrlException ex) {
//        return Map.of("error", ex.getMessage());
//    }
//
//    @ExceptionHandler(PasswordRequiredException.class)
//    @ResponseStatus(HttpStatus.UNAUTHORIZED)
//    public Map<String, String> handlePasswordRequired(PasswordRequiredException ex) {
//        return Map.of("error", ex.getMessage());
//    }
//
//    @ExceptionHandler(InvalidPasswordException.class)
//    @ResponseStatus(HttpStatus.UNAUTHORIZED)
//    public Map<String, String> handleInvalidPassword(InvalidPasswordException ex) {
//        return Map.of("error", ex.getMessage());
//    }
//
//    @ExceptionHandler(Exception.class)
//    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
//    public Map<String, String> handleGenericException(Exception ex) {
//        return Map.of(
//                "error", "Internal server error"
//        );
//    }
//}

package com.spidlily.urlshortener.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // Validation

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleValidationException(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(error ->
                errors.put(error.getField(), error.getDefaultMessage())
        );
        return errors;
    }

    // Auth 401

    @ExceptionHandler(BadCredentialsException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public Map<String, String> handleBadCredentials(BadCredentialsException ex) {
        return Map.of("error", "Invalid username or password");
    }

    @ExceptionHandler(UsernameNotFoundException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public Map<String, String> handleUsernameNotFound(UsernameNotFoundException ex) {
        return Map.of("error", "Invalid username or password");
    }

    @ExceptionHandler(InvalidRefreshTokenException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public Map<String, String> handleInvalidRefreshToken(InvalidRefreshTokenException ex) {
        return Map.of("error", ex.getMessage());
    }

    @ExceptionHandler(IncorrectPasswordException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public Map<String, String> handleIncorrectPassword(IncorrectPasswordException ex) {
        return Map.of("error", ex.getMessage());
    }

    @ExceptionHandler(PasswordRequiredException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public Map<String, String> handlePasswordRequired(PasswordRequiredException ex) {
        return Map.of("error", ex.getMessage());
    }

    @ExceptionHandler(InvalidPasswordException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public Map<String, String> handleInvalidPassword(InvalidPasswordException ex) {
        return Map.of("error", ex.getMessage());
    }

    // Auth 409

    @ExceptionHandler(UsernameAlreadyTakenException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> handleUsernameAlreadyTaken(UsernameAlreadyTakenException ex) {
        return Map.of("error", ex.getMessage());
    }

    //  Auth 423 

    @ExceptionHandler(AccountLockedException.class)
    @ResponseStatus(HttpStatus.LOCKED)
    public Map<String, String> handleAccountLocked(AccountLockedException ex) {
        return Map.of("error", ex.getMessage());
    }

    //  URL  400 

    @ExceptionHandler(UnsafeUrlException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleUnsafeUrl(UnsafeUrlException ex) {
        return Map.of("error", ex.getMessage());
    }

    //  URL  404 

    @ExceptionHandler(UrlNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> handleUrlNotFound(UrlNotFoundException ex) {
        return Map.of("error", ex.getMessage());
    }

    //  URL  409 

    @ExceptionHandler(SlugConflictException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> handleSlugConflict(SlugConflictException ex) {
        return Map.of("error", ex.getMessage());
    }

    //  URL  410 

    @ExceptionHandler(UrlExpiredException.class)
    @ResponseStatus(HttpStatus.GONE)
    public Map<String, String> handleUrlExpired(UrlExpiredException ex) {
        return Map.of("error", ex.getMessage());
    }

    @ExceptionHandler(UrlInactiveException.class)
    @ResponseStatus(HttpStatus.GONE)
    public Map<String, String> handleUrlInactive(UrlInactiveException ex) {
        return Map.of("error", ex.getMessage());
    }

    //  Rate limit  429

    @ExceptionHandler(TooManyRequestsException.class)
    @ResponseStatus(HttpStatus.TOO_MANY_REQUESTS)
    public Map<String, String> handleTooManyRequests(TooManyRequestsException ex) {
        return Map.of("error", ex.getMessage());
    }

    //  Spring MVC  400

    @ExceptionHandler(MissingServletRequestParameterException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> handleMissingParam(MissingServletRequestParameterException ex) {
        return Map.of("error", "Missing required parameter: " + ex.getParameterName());
    }

    //  Spring MVC  409

    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, String> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        return Map.of("error", "Resource already exists or constraint violated");
    }

    //  Spring MVC  415

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    @ResponseStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
    public Map<String, String> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException ex) {
        return Map.of("error", "Content-Type not supported. Use application/json");
    }

    //  Spring Security  401 

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public Map<String, String> handleAccessDenied(org.springframework.security.access.AccessDeniedException ex) {
        return Map.of("error", "Authentication required");
    }

    //  Catch-all  500 

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public Map<String, String> handleGenericException(Exception ex) {
        log.error("Unhandled exception: {}", ex.getMessage(), ex);
        return Map.of("error", "Internal server error");
    }
}