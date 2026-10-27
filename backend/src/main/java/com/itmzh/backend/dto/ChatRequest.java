package com.itmzh.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChatRequest(
        @NotBlank(message = "会话编号不能为空")
        @Size(max = 100, message = "会话编号长度不能超过 100")
        String conversationId,

        @NotBlank(message = "消息不能为空")
        @Size(max = 2000, message = "消息长度不能超过 2000")
        String message
) {
}