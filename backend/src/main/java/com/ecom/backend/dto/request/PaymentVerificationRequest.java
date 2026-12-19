package com.ecom.backend.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;

public record PaymentVerificationRequest(
        @JsonProperty("razorpay_order_id") String orderId,
        @JsonProperty("razorpay_payment_id") String paymentId,
        @JsonProperty("razorpay_signature") String signature) { }
