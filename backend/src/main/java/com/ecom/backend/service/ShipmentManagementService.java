package com.ecom.backend.service;

import com.ecom.backend.repository.MongoDocumentRepository;
import com.ecom.backend.util.JsonValues;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.Map;

/** Coordinates shipment tracking and explicit retry claims for paid orders. */
@Service
public class ShipmentManagementService {
    private final MongoDocumentRepository documents;
    private final DeliveryService delivery;

    public ShipmentManagementService(MongoDocumentRepository documents, DeliveryService delivery) {
        this.documents = documents;
        this.delivery = delivery;
    }

    public ResponseEntity<?> track(String id) {
        if (JsonValues.objectId(id) == null) return message(400, "Invalid order ID");
        try {
            Object result = delivery.syncShipmentStatus(id);
            if (result == null) return message(404, "Shipment not assigned yet");
            return ResponseEntity.ok(Map.of("delivery", JsonValues.json(result)));
        } catch (Exception error) {
            System.err.println("[TRACK-ORDER] Error: " + error.getMessage());
            return message(500, "Failed to sync delivery status");
        }
    }

    public ResponseEntity<?> retry(String id) {
        try {
            ObjectId objectId = JsonValues.objectId(id);
            Document claimed = objectId == null ? null : documents.findAndModify(
                    Query.query(Criteria.where("_id").is(objectId).and("status").is("PAID").and("shipmentCreated").is(false)),
                    new Update().set("shipmentCreated", true).set("updatedAt", new Date()),
                    FindAndModifyOptions.options().returnNew(true), Document.class, "orders");
            if (claimed == null) return message(400, "Order is either not PAID or shipment is already assigned");
            Document updated = delivery.createShipmentForOrder(claimed);
            return ResponseEntity.ok(Map.of("delivery", JsonValues.json(updated.get("delivery"))));
        } catch (Exception error) {
            return message(500, "Shipment retry failed");
        }
    }

    private static ResponseEntity<Map<String, String>> message(int status, String message) {
        return ResponseEntity.status(status).body(Map.of("message", message));
    }
}
