package com.ecom.backend.service;

import com.ecom.backend.repository.MongoDocumentRepository;
import com.ecom.backend.util.JsonValues;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.json.JSONObject;
import org.springframework.http.ResponseEntity;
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

    public ResponseEntity<?> createOrder(Map<String, Object> request) {
        try {
            Map<String, Object> body = request == null ? Map.of() : request;
            Object rawItems = body.get("items");
            Map<String, Object> customer = JsonValues.map(body.get("customer"));
            if (!(rawItems instanceof List<?> items) || items.isEmpty()) {
                return message(400, "Cart is empty");
            }
            if (!hasCustomerDetails(customer)) {
                return message(400, "Complete customer details are required");
            }

            List<String> productIds = items.stream()
                    .map(JsonValues::map)
                    .map(item -> item.get("productId"))
                    .filter(Objects::nonNull)
                    .map(Object::toString)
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

            String email = customer.get("email").toString().trim().toLowerCase(Locale.ROOT);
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

            return ResponseEntity.status(201).body(Map.of(
                    "orderId", order.getObjectId("_id").toHexString(),
                    "razorpayOrderId", gatewayOrder.getString("id"),
                    "amount", gatewayOrder.getInt("amount"),
                    "currency", gatewayOrder.getString("currency")));
        } catch (Exception error) {
            System.err.println("[CREATE-ORDER] Error: " + error);
            return message(500, "Failed to initiate payment order");
        }
    }

    private Cart validateCart(List<?> items, Map<String, Document> products) {
        double total = 0;
        List<Document> verifiedItems = new ArrayList<>();
        for (Object raw : items) {
            Map<String, Object> item = JsonValues.map(raw);
            String productId = String.valueOf(item.get("productId"));
            Document product = products.get(productId);
            if (product == null) return Cart.invalid(message(404, "Product not found: " + productId));

            int quantity;
            try {
                double parsed = item.get("quantity") == null ? 0 : Double.parseDouble(item.get("quantity").toString());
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

    private static boolean hasCustomerDetails(Map<String, Object> customer) {
        return truthy(customer.get("name")) && truthy(customer.get("email"))
                && truthy(customer.get("phone")) && truthy(customer.get("address"));
    }

    private static Map<String, Object> normalizedCustomer(Map<String, Object> customer, String email) {
        Map<String, Object> normalized = new LinkedHashMap<>();
        normalized.put("name", customer.get("name").toString().trim());
        normalized.put("email", email);
        normalized.put("phone", customer.get("phone").toString().trim());
        normalized.put("address", customer.get("address").toString().trim());
        return normalized;
    }

    private static boolean truthy(Object value) {
        return value != null && !value.toString().isEmpty() && !Boolean.FALSE.equals(value);
    }

    private static ResponseEntity<Map<String, String>> message(int status, String message) {
        return ResponseEntity.status(status).body(Map.of("message", message));
    }

    private record Cart(double total, int amountInPaise, List<Document> items, ResponseEntity<?> error) {
        private static Cart invalid(ResponseEntity<?> error) { return new Cart(0, 0, List.of(), error); }
    }
}
