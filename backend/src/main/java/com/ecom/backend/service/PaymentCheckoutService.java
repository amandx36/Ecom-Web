package com.ecom.backend.service;

import com.ecom.backend.repository.MongoDocumentRepository;
import com.ecom.backend.dto.request.CheckoutRequest;
import com.ecom.backend.dto.response.CheckoutResponse;
import com.ecom.backend.util.JsonValues;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.json.JSONObject;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.*;

/** Validates a cart against stored product data and persists a pending payment order. */
@Service
public class PaymentCheckoutService {
    private static final String CURRENCY = "INR";
    private final MongoDocumentRepository documents;
    private final PaymentGatewayService gateway;

    public PaymentCheckoutService(MongoDocumentRepository documents, PaymentGatewayService gateway) {
        this.documents = documents;
        this.gateway = gateway;
    }

    public UseCaseResult createOrder(CheckoutRequest request) {
        try {
            List<CheckoutRequest.CartItem> items = request == null ? null : request.items();
            CheckoutRequest.Customer customer = request == null ? null : request.customer();
            if (items == null || items.isEmpty()) {
                return message(400, "Cart is empty");
            }
            if (!hasCustomerDetails(customer)) {
                return message(400, "Complete customer details are required");
            }

            List<String> productIds = items.stream()
                    .map(CheckoutRequest.CartItem::productId)
                    .filter(Objects::nonNull)
                    .toList();
            if (productIds.stream().anyMatch(id -> JsonValues.objectId(id) == null)) {
                return message(500, "Failed to initiate payment order");
            }

            List<ObjectId> objectIds = productIds.stream().map(JsonValues::objectId).toList();
            Map<String, Document> products = new HashMap<>();
            if (!objectIds.isEmpty()) {
                documents.find(Query.query(Criteria.where("_id").in(objectIds)), Document.class, "products")
                        .forEach(product -> products.put(product.getObjectId("_id").toHexString(), product));
            }

            Cart cart = validateCart(items, products);
            if (cart.error() != null) return cart.error();

            String email = customer.email().trim().toLowerCase(Locale.ROOT);
            JSONObject gatewayOrder = gateway.createOrder(cart.amountInPaise(), CURRENCY,
                    "rcpt_" + System.currentTimeMillis(), email);
            Date now = new Date();
            Document order = new Document("customer", normalizedCustomer(customer, email))
                    .append("items", cart.items())
                    .append("totalAmount", cart.total())
                    .append("currency", CURRENCY)
                    .append("status", "PENDING")
                    .append("razorpayOrderId", gatewayOrder.getString("id"))
                    .append("shipmentCreated", false)
                    .append("stockDeducted", false)
                    .append("delivery", new Document("status", "PENDING"))
                    .append("createdAt", now)
                    .append("updatedAt", now);
            order = documents.insert(order, "orders");

            return UseCaseResult.of(201, new CheckoutResponse(
                    order.getObjectId("_id").toHexString(), gatewayOrder.getString("id"),
                    gatewayOrder.getInt("amount"), gatewayOrder.getString("currency")));
        } catch (Exception error) {
            System.err.println("[CREATE-ORDER] Error: " + error);
            return message(500, "Failed to initiate payment order");
        }
    }

    private Cart validateCart(List<CheckoutRequest.CartItem> items, Map<String, Document> products) {
        double total = 0;
        List<Document> verifiedItems = new ArrayList<>();
        for (CheckoutRequest.CartItem item : items) {
            String productId = String.valueOf(item.productId());
            Document product = products.get(productId);
            if (product == null) return Cart.invalid(message(404, "Product not found: " + productId));

            int quantity;
            try {
                double parsed = item.quantity() == null ? 0 : Double.parseDouble(item.quantity().toString());
                if (!Double.isFinite(parsed) || parsed != Math.rint(parsed) || parsed < 1 || parsed > Integer.MAX_VALUE) {
                    return Cart.invalid(message(400, "Invalid quantity for " + product.getString("name")));
                }
                quantity = (int) parsed;
            } catch (RuntimeException invalidQuantity) {
                return Cart.invalid(message(400, "Invalid quantity for " + product.getString("name")));
            }

            int stock = ((Number) product.getOrDefault("stock", 0)).intValue();
            if (stock < quantity) return Cart.invalid(message(400, "Only " + stock + " left in stock for " + product.getString("name")));
            double price = ((Number) product.get("price")).doubleValue();
            total += price * quantity;
            verifiedItems.add(new Document("product", product.getObjectId("_id"))
                    .append("name", product.getString("name")).append("price", price).append("quantity", quantity));
        }
        return new Cart(total, (int) Math.round(total * 100), verifiedItems, null);
    }

    private static boolean hasCustomerDetails(CheckoutRequest.Customer customer) {
        return customer != null && truthy(customer.name()) && truthy(customer.email())
                && truthy(customer.phone()) && truthy(customer.address());
    }

    private static Map<String, Object> normalizedCustomer(CheckoutRequest.Customer customer, String email) {
        Map<String, Object> normalized = new LinkedHashMap<>();
        normalized.put("name", customer.name().trim());
        normalized.put("email", email);
        normalized.put("phone", customer.phone().trim());
        normalized.put("address", customer.address().trim());
        return normalized;
    }

    private static boolean truthy(Object value) {
        return value != null && !value.toString().isEmpty() && !Boolean.FALSE.equals(value);
    }

    private static UseCaseResult message(int status, String message) {
        return UseCaseResult.of(status, Map.of("message", message));
    }

    private record Cart(double total, int amountInPaise, List<Document> items, UseCaseResult error) {
        private static Cart invalid(UseCaseResult error) { return new Cart(0, 0, List.of(), error); }
    }
}
