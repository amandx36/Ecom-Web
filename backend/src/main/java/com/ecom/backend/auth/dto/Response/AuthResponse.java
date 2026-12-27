package com.ecom.backend.auth.dto.Response;

public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        String userId,
        String name,
        String email,
        String role
) {
}