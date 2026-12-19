package com.ecom.backend.service;

import com.ecom.backend.repository.MongoDocumentRepository;
import com.ecom.backend.util.JsonValues;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.Date;
import java.util.Map;

@Service
public class DeliveryService {
    private static final int SHIPMENT_ATTEMPTS = 2;

    private final MongoDocumentRepository documents;
    private final RestClient http;

    public DeliveryService(MongoDocumentRepository documents, @Value("${app.delivery-api-url}") String baseUrl) {
        this.documents = documents;
        this.http = RestClient.builder().baseUrl(baseUrl).build();
    }

    public Document createShipmentForOrder(Document order) {
        Object orderId = order.get("_id");
        for (int attempt = 1; attempt <= SHIPMENT_ATTEMPTS; attempt++) {
            try {
                Map<?, ?> response = requestShipment(order, attempt);
                if (isSuccessful(response)) {
                    return saveShipment(orderId, response);
                }
            } catch (Exception error) {
                logShipmentFailure(attempt, orderId, error);
                if (attempt < SHIPMENT_ATTEMPTS) {
                    pauseBeforeRetry(attempt);
                }
            }
        }
        return markShipmentFailed(orderId);
    }

    public void retryFailedShipments() {
        Query pendingOrders = Query.query(Criteria.where("status").is("PAID")
                .and("shipmentCreated").is(false)).limit(10);
        for (Document order : documents.find(pendingOrders, Document.class, "orders")) {
            Document claimed = claimShipment(order.get("_id"));
            if (claimed != null) {
                createShipmentForOrder(claimed);
            }
        }
    }

    public Object syncShipmentStatus(String id) {
        ObjectId orderId = JsonValues.objectId(id);
        Document order = orderId == null ? null : documents.findById(orderId, Document.class, "orders");
        if (order == null) {
            return null;
        }

        Map<String, Object> delivery = JsonValues.map(order.get("delivery"));
        Object awbCode = delivery.get("awbCode");
        if (awbCode == null) {
            return null;
        }

        Map<?, ?> response = http.get().uri("/api/shipments/{awb}", awbCode)
                .retrieve().body(Map.class);
        Update update = new Update()
                .set("delivery.status", response.get("current_status"))
                .set("delivery.lastLocation", response.get("location"))
                .set("updatedAt", new Date());
        Document updated = documents.findAndModify(Query.query(Criteria.where("_id").is(orderId)), update,
                FindAndModifyOptions.options().returnNew(true), Document.class, "orders");
        return updated == null ? null : JsonValues.map(updated.get("delivery"));
    }

    private Map<?, ?> requestShipment(Document order, int attempt) {
        System.out.printf("[DELIVERY] Attempt %d: Calling Mockoon for Order %s...%n", attempt, order.get("_id"));
        Map<String, Object> payload = Map.of(
                "orderId", JsonValues.json(order.get("_id")),
                "customer", JsonValues.json(order.get("customer")),
                "items", JsonValues.json(order.get("items")));
        return http.post().uri("/api/shipments")
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(Map.class);
    }

    private static boolean isSuccessful(Map<?, ?> response) {
        return response != null && Boolean.TRUE.equals(response.get("success"));
    }

    private Document saveShipment(Object orderId, Map<?, ?> response) {
        Object status = response.containsKey("status") ? response.get("status") : "PICKUP_SCHEDULED";
        Update update = new Update()
                .set("shipmentCreated", true)
                .set("updatedAt", new Date())
                .set("delivery.awbCode", response.get("awb_code"))
                .set("delivery.courierName", response.get("courier_name"))
                .set("delivery.status", status)
                .set("delivery.estimatedDelivery", date(response.get("estimated_delivery")));
        Document updated = documents.findAndModify(Query.query(Criteria.where("_id").is(orderId)), update,
                FindAndModifyOptions.options().returnNew(true), Document.class, "orders");
        System.out.println("[DELIVERY] Assigned! AWB: " + response.get("awb_code"));
        return updated;
    }

    private Document markShipmentFailed(Object orderId) {
        System.err.printf("[DELIVERY] All retries failed for Order %s. Flagging for recovery.%n", orderId);
        Update update = new Update()
                .set("shipmentCreated", false)
                .set("updatedAt", new Date())
                .set("delivery.status", "FAILED");
        return documents.findAndModify(Query.query(Criteria.where("_id").is(orderId)), update,
                FindAndModifyOptions.options().returnNew(true), Document.class, "orders");
    }

    private Document claimShipment(Object orderId) {
        Query query = Query.query(Criteria.where("_id").is(orderId)
                .and("status").is("PAID")
                .and("shipmentCreated").is(false));
        Update update = new Update().set("shipmentCreated", true).set("updatedAt", new Date());
        return documents.findAndModify(query, update, FindAndModifyOptions.options().returnNew(true),
                Document.class, "orders");
    }

    private static Date date(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Date date) {
            return date;
        }
        return Date.from(Instant.parse(value.toString()));
    }

    private static void logShipmentFailure(int attempt, Object orderId, Exception error) {
        System.err.printf("[DELIVERY] Attempt %d failed for Order %s: %s%n", attempt, orderId, error.getMessage());
    }

    private static void pauseBeforeRetry(int attempt) {
        try {
            Thread.sleep(500L * attempt);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
