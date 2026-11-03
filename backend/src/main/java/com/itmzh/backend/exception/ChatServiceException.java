package com.itmzh.backend.exception;

public class ChatServiceException extends RuntimeException {

    public static final String CODE = "MODEL_SERVICE_ERROR";
    public static final String USER_MESSAGE = "模型服务暂时不可用，请稍后重试";

    public ChatServiceException(Throwable cause) {
        super(USER_MESSAGE, cause);
    }
}
