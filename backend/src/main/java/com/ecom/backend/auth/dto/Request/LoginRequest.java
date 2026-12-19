package com.ecom.backend.auth.dto.Request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Null;

public record  LoginRequest(
    @NotNull
    @Email
    String email ,

    @NotNull
    String passworWord 
){}