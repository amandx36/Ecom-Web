package com.ecom.backend.auth.dto.Request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public  record  RegisterRequest(
    @NotNull
    @Size(max= 25 , min= 4)
    String name,
    
    @NotNull
    String  email ,

    @NotNull
    @Size(min=5,max=50)
    String password 

){}