package com.ecom.backend.user.model;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Document(collection = "users")
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class User {

    @Id
    private String id;
    private String name;
    private String email;
    private String password;
    private Role role;
    private Instant createdAt;
    // clean constructor for register a new user 
    public User(String name , String email , String password , Role role ){
        this.name = name ;
        this.email = email ;
        this.password = password ;
        this.role = role ;
        this.createdAt = Instant.now() ;
    }

}