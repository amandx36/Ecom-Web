package com.ecom.backend.service;

import com.ecom.backend.repository.MongoDocumentRepository;
import com.ecom.backend.util.JsonValues;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.*;

/** Loads and shapes the public order response. */
@Service
public class OrderLookupService {
    private final MongoDocumentRepository documents;

    public OrderLookupService(MongoDocumentRepository documents) {
        this.documents = documents;
    }

    public ResponseEntity<?> getOrder(String id) {
        try {
            ObjectId objectId = JsonValues.objectId(id);
            if (objectId == null) return message(400, "Invalid order ID");
            Document order = documents.findById(objectId, Document.class, "orders");
            if (order == null) return message(404, "Order not found");

            List<Map<String, Object>> items = new ArrayList<>();
            for (Object rawItem : order.getList("items", Object.class)) {
                Map<String, Object> item = JsonValues.map(rawItem);
                items.add(Map.of("name", item.get("name"), "quantity", item.get("quantity"), "price", item.get("price")));
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("_id", objectId.toHexString());
            result.put("status", order.get("status"));
            result.put("razorpayPaymentId", order.get("razorpayPaymentId"));
            result.put("items", items);
            result.put("totalAmount", order.get("totalAmount"));
            result.put("currency", order.get("currency"));
            result.put("createdAt", order.get("createdAt"));
            result.put("delivery", JsonValues.json(order.get("delivery")));
            return ResponseEntity.ok(result);
        } catch (Exception error) {
            System.err.println("[GET-ORDER] Error: " + error);
            return message(500, "Failed to fetch order");
        }
    }

    private static ResponseEntity<Map<String, String>> message(int status, String message) {
        return ResponseEntity.status(status).body(Map.of("message", message));
    }
}
