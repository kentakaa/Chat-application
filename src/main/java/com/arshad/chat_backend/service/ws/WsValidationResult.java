package com.arshad.chat_backend.service.ws;

public sealed interface WsValidationResult permits WsValidationResult.Allowed, WsValidationResult.Rejected {

    record Allowed() implements WsValidationResult {
    }

    record Rejected(String code, String message, boolean notifyClient) implements WsValidationResult {
    }

    static WsValidationResult allowed() {
        return new Allowed();
    }

    static WsValidationResult rejected(String code, String message, boolean notifyClient) {
        return new Rejected(code, message, notifyClient);
    }
}
