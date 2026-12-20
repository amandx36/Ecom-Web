package com.ecom.backend.config;

// this class is responsible for generating the cryptographic configuration 

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import org.springframework.beans.factory.annotation.Value;
import java.util.*;



@Configuration
public class jwtConfig{
    
    @Bean
    public SecretKey jwtSecretKey(
        @Value("${app.jwt.secret}") String secret ){
        byte[] decodedKey ;

        try {
              decodedKey = Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException  e) {
            System.err.println("error while retriving the jwt ");
            throw new IllegalStateException(
                "JWT_SECRET must be a valid Base64 value",
                     e  
            );
        }
         if (decodedKey.length < 32) {
            throw new IllegalStateException(
                    "JWT secret must contain at least 32 decoded bytes"
            );
        }

        return new SecretKeySpec(decodedKey, "HmacSHA256");
    }
     @Bean
    public JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {

        return new NimbusJwtEncoder(
                new ImmutableSecret<>(jwtSecretKey)
        );
    }

    @Bean
    public JwtDecoder jwtDecoder(SecretKey jwtSecretKey) {

        return NimbusJwtDecoder
                .withSecretKey(jwtSecretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
    }
}