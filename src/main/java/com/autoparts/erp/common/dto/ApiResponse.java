package com.autoparts.erp.common.dto;

/**
 * Standard success response envelope for API endpoints that return
 * a data payload and a human-readable message.
 */
public record ApiResponse<T>(
        boolean success,
        T data,
        String message
) {
    public static <T> ApiResponse<T> success(T data, String message) {
        return new ApiResponse<>(true, data, message);
    }
}
