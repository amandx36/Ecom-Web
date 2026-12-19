package com.ecom.backend.dto.request;

import java.util.List;

/** Client supplied checkout data; prices are always loaded from the catalog. */
public record CheckoutRequest(List<CartItem> items, Customer customer) {
    public record CartItem(String productId, Object quantity) { }

    public record Customer(String name, String email, String phone, String address) { }
}
