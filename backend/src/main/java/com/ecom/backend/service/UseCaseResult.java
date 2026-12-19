package com.ecom.backend.service;

/** Application result translated into an HTTP response by the controller layer. */
public record UseCaseResult(int status, Object body) {
    public static UseCaseResult of(int status, Object body) {
        return new UseCaseResult(status, body);
    }
}
