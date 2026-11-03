package com.itmzh.backend.exception;

import com.itmzh.backend.dto.ErrorResponse;
import com.itmzh.backend.document.DocumentError;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        var fieldError = exception.getBindingResult().getFieldError();
        String message = fieldError == null ? "请求参数不合法" : fieldError.getDefaultMessage();
        return json(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException exception, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        return json(HttpStatus.BAD_REQUEST, "INVALID_REQUEST_BODY",
                "请求体无法读取，请检查 JSON 格式和字段类型");
    }

    @ExceptionHandler(DocumentError.class)
    public ResponseEntity<Object> handleDocumentError(DocumentError exception) {
        return json(exception.status(), exception.code(), exception.getMessage());
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
            MaxUploadSizeExceededException exception, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        return json(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "PDF 文件超过大小限制");
    }

    @ExceptionHandler(ChatServiceException.class)
    public ResponseEntity<Object> handleModelError(ChatServiceException exception) {
        return json(HttpStatus.BAD_GATEWAY, ChatServiceException.CODE,
                ChatServiceException.USER_MESSAGE);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception exception) {
        // 不记录异常原文：上游异常可能含密钥、请求内容或响应正文。
        log.error("Unexpected request failure type={}", exception.getClass().getSimpleName());
        return json(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "服务内部错误，请稍后重试");
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        HttpHeaders responseHeaders = new HttpHeaders();
        responseHeaders.putAll(headers);
        responseHeaders.setContentType(MediaType.APPLICATION_JSON);
        return new ResponseEntity<>(new ErrorResponse("REQUEST_ERROR", "请求无法处理，请检查路径、方法和请求格式"),
                responseHeaders, status);
    }

    private ResponseEntity<Object> json(HttpStatus status, String code, String message) {
        // 即使请求 Accept 为 text/event-stream，开始推流前的错误也明确返回 JSON。
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON)
                .body(new ErrorResponse(code, message));
    }
}
