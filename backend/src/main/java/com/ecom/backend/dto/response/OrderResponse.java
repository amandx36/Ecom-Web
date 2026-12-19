package com.ecom.backend.dto.response;

import java.util.List;

public record OrderResponse(String _id, String status, String razorpayPaymentId,
                            List<Item> items, Object totalAmount, Object currency,
                            Object createdAt, Object delivery) {
    public record Item(Object name, Object quantity, Object price) { }
}
