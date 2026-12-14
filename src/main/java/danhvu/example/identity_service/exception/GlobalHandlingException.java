package danhvu.example.identity_service.exception;

import danhvu.example.identity_service.dto.response.ApiResponse;
import danhvu.example.identity_service.enums.ErrorCode;
import jakarta.validation.ConstraintViolation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.ErrorResponse;

@Slf4j
@RestControllerAdvice
public class GlobalHandlingException {
    @ExceptionHandler(AppException.class)
    ResponseEntity<ApiResponse<Void>> applicationError(AppException exception) {
        return error(exception.getErrorCode());
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiResponse<Void>> forbidden(AccessDeniedException exception) {
        return error(ErrorCode.UNAUTHORIZED);
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ApiResponse<Void>> unauthenticated(AuthenticationException exception) {
        return error(ErrorCode.UNAUTHENTICATED);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiResponse<Void>> validationError(MethodArgumentNotValidException exception) {
        var field = exception.getBindingResult().getFieldErrors().getFirst();
        ErrorCode code;
        try {
            code = ErrorCode.valueOf(field.getDefaultMessage());
        } catch (IllegalArgumentException | NullPointerException ignored) {
            code = ErrorCode.INVALID_INPUT;
        }
        String message = code.getMessage();
        try {
            ConstraintViolation<?> constraint = field.unwrap(ConstraintViolation.class);
            for (var attribute : constraint.getConstraintDescriptor().getAttributes().entrySet()) {
                message = message.replace("{" + attribute.getKey() + "}", String.valueOf(attribute.getValue()));
            }
        } catch (IllegalArgumentException ignored) {
            // Non-constraint binding errors use the general input message.
        }
        return ResponseEntity.status(code.getStatusCode())
                .body(ApiResponse.<Void>builder().code(code.getCode()).message(message).build());
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiResponse<Void>> invalidInput(Exception exception) {
        return error(ErrorCode.INVALID_INPUT);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ApiResponse<Void>> conflictingData(DataIntegrityViolationException exception) {
        return error(ErrorCode.DATA_CONFLICT);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiResponse<Void>> unexpectedError(Exception exception) {
        if (exception instanceof ErrorResponse response) {
            return ResponseEntity.status(response.getStatusCode())
                    .body(ApiResponse.<Void>builder().code(ErrorCode.INVALID_INPUT.getCode())
                            .message("Yêu cầu không hợp lệ").build());
        }
        log.error("Request failed", exception);
        return error(ErrorCode.INTERNAL_ERROR);
    }

    private ResponseEntity<ApiResponse<Void>> error(ErrorCode code) {
        return ResponseEntity.status(code.getStatusCode()).body(ApiResponse.from(code));
    }
}
