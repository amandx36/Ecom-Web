package com.ecom.backend.service;

import com.ecom.backend.repository.MongoDocumentRepository;
import com.ecom.backend.dto.response.OrderResponse;
import com.ecom.backend.util.JsonValues;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.*;

/** Loads and shapes the public order response. */
@Service
public class OrderLookupService {
    private final MongoDocumentRepository documents;

    public OrderLookupService(MongoDocumentRepository documents) {
        this.documents = documents;
    }

    public UseCaseResult getOrder(String id) {
        try {
            ObjectId objectId = JsonValues.objectId(id);
            if (objectId == null) return message(400, "Invalid order ID");
            Document order = documents.findById(objectId, Document.class, "orders");
            if (order == null) return message(404, "Order not found");

            List<OrderResponse.Item> items = new ArrayList<>();
            for (Object rawItem : order.getList("items", Object.class)) {
                Map<String, Object> item = JsonValues.map(rawItem);
                items.add(new OrderResponse.Item(item.get("name"), item.get("quantity"), item.get("price")));
            }
            return UseCaseResult.of(200, new OrderResponse(objectId.toHexString(), order.getString("status"),
                    order.getString("razorpayPaymentId"), items, order.get("totalAmount"), order.get("currency"),
                    order.get("createdAt"), JsonValues.json(order.get("delivery"))));
        } catch (Exception error) {
            System.err.println("[GET-ORDER] Error: " + error);
            return message(500, "Failed to fetch order");
        }
    }

    private static UseCaseResult message(int status, String message) {
        return UseCaseResult.of(status, Map.of("message", message));
    }
}
