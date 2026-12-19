package com.ecom.backend.dto.response;

public record CheckoutResponse(String orderId, String razorpayOrderId, int amount, String currency) { }
