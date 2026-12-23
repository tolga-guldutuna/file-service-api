package com.fileservice.common.exception;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"UNAUTHORIZED", "FORBIDDEN", "NOT_FOUND"})
    void preservesExplicitClientErrorStatus(HttpStatus status) {
        var response = handler.handleBusinessException(new BusinessException(status, "Operation denied"));

        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody()).isEqualTo("Operation denied");
    }

    @Test
    void returnsPublicMessageWithoutInternalCause() {
        var exception = new BusinessException("File could not be stored", new IllegalStateException("internal path"));
        var response = handler.handleBusinessException(exception);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isEqualTo("File could not be stored");
    }
}
