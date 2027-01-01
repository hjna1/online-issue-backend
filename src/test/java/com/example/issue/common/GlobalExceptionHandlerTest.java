package com.example.issue.common;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void shouldMapBizExceptionToHttpStatus() {
        assertStatus(ErrorCode.BAD_REQUEST, HttpStatus.BAD_REQUEST);
        assertStatus(ErrorCode.UNAUTHORIZED, HttpStatus.UNAUTHORIZED);
        assertStatus(ErrorCode.NO_FUNCTION_PERMISSION, HttpStatus.FORBIDDEN);
        assertStatus(ErrorCode.NO_NODE_PERMISSION, HttpStatus.FORBIDDEN);
        assertStatus(ErrorCode.TRANSITION_CONDITION_FAILED, HttpStatus.CONFLICT);
        assertStatus(ErrorCode.PUBLISH_VALIDATION_FAILED, HttpStatus.UNPROCESSABLE_ENTITY);
        assertStatus(ErrorCode.AUTH_METHOD_DISABLED, HttpStatus.NOT_IMPLEMENTED);
    }

    @Test
    void shouldKeepBizMessageAndDetails() {
        ResponseEntity<Result<Object>> response = handler.handleBiz(
                new BizException(ErrorCode.PUBLISH_VALIDATION_FAILED, "流程发布校验失败", "缺少必填字段"));
        assertEquals(422, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals(42201, response.getBody().code());
        assertEquals("流程发布校验失败", response.getBody().message());
        assertEquals("缺少必填字段", response.getBody().data());
    }

    @Test
    void shouldMapValidationErrorsToBadRequest() {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "form");
        bindingResult.addError(new FieldError("form", "title", "不能为空"));
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(null, bindingResult);
        ResponseEntity<Result<Object>> response = handler.handleValidation(ex);
        assertEquals(400, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertTrue(String.valueOf(response.getBody().message()).contains("title: 不能为空"));
    }

    @Test
    void shouldMapAccessDeniedToForbidden() {
        ResponseEntity<Result<Object>> response = handler.handleAccessDenied(new AccessDeniedException("denied"));
        assertEquals(403, response.getStatusCode().value());
        assertEquals(40301, response.getBody().code());
    }

    @Test
    void shouldHideInternalErrorMessage() {
        ResponseEntity<Result<Object>> response = handler.handleUnexpected(new IllegalStateException("db down"));
        assertEquals(500, response.getStatusCode().value());
        assertEquals(50000, response.getBody().code());
        assertEquals("服务内部错误", response.getBody().message());
    }

    private void assertStatus(ErrorCode code, HttpStatus expected) {
        ResponseEntity<Result<Object>> response = handler.handleBiz(new BizException(code));
        assertEquals(expected, response.getStatusCode());
        assertEquals(code.getCode(), response.getBody().code());
    }
}
