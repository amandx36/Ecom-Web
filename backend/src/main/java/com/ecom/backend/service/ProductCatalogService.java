package com.ecom.backend.service;

import com.ecom.backend.repository.MongoDocumentRepository;
import com.ecom.backend.util.JsonValues;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/** Contains catalog query rules and response shaping for products. */
@Service
public class ProductCatalogService {
    private final MongoDocumentRepository documents;

    public ProductCatalogService(MongoDocumentRepository documents) {
        this.documents = documents;
    }

    public ResponseEntity<?> getProducts() {
        List<Object> products = documents.find(Query.query(Criteria.where("isActive").is(true)), Document.class, "products")
                .stream().map(JsonValues::json).toList();
        return ResponseEntity.ok(Map.of("success", true, "count", products.size(), "products", products));
    }

    public ResponseEntity<?> getProductById(String id) {
        ObjectId objectId = JsonValues.objectId(id);
        if (objectId == null) {
            return ResponseEntity.status(500).body(Map.of("success", false,
                    "message", "Cast to ObjectId failed for value \"" + id + "\" at path \"_id\""));
        }

        Document product = documents.findOne(Query.query(Criteria.where("_id").is(objectId).and("isActive").is(true)),
                Document.class, "products");
        if (product == null) return ResponseEntity.status(404).body(Map.of("success", false, "message", "Product not found"));
        return ResponseEntity.ok(Map.of("success", true, "product", JsonValues.json(product)));
    }
}
