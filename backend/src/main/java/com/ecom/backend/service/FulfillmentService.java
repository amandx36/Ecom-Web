package com.ecom.backend.service;

import com.ecom.backend.repository.MongoDocumentRepository;
import org.bson.Document;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Date;
import java.util.Map;

@Service
public class FulfillmentService {
    private static final int MAX_ATTEMPTS = 3;

    private final MongoDocumentRepository documents;
    private final TransactionTemplate transactions;
    private final DeliveryService delivery;

    public FulfillmentService(MongoDocumentRepository documents, TransactionTemplate transactions,
                              DeliveryService delivery) {
        this.documents = documents;
        this.transactions = transactions;
        this.delivery = delivery;
    }

    public Document fulfill(String razorpayOrderId, String paymentId, String signature) {
        System.out.printf("[FULFILL] Starting atomic fulfillment -> Order: %s | Payment: %s%n",
                razorpayOrderId, paymentId);

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                Document claimedOrder = claimAndDeductStock(razorpayOrderId, paymentId, signature);
                if (claimedOrder == null) {
                    return findOrder(razorpayOrderId);
                }
                return delivery.createShipmentForOrder(claimedOrder);
            } catch (OutOfStock error) {
                return flagForRefund(razorpayOrderId, paymentId, signature, error);
            } catch (Exception error) {
                if (attempt == MAX_ATTEMPTS || !isTransient(error)) {
                    System.err.println("[FULFILL] Transaction failed permanently: " + error.getMessage());
                    throw error;
                }
                pauseBeforeRetry(attempt);
            }
        }
        throw new IllegalStateException("Fulfillment retries exhausted");
    }

    private Document claimAndDeductStock(String orderId, String paymentId, String signature) {
        Document order = transactions.execute(status -> {
            Document claimedOrder = claimOrder(orderId, paymentId, signature);
            if (claimedOrder == null) {
                System.out.printf("[FULFILL] Order %s already processed or not PENDING (idempotent skip).%n", orderId);
                return null;
            }

            System.out.printf("[FULFILL] Order %s claimed and marked PAID. Deducting stock...%n", claimedOrder.get("_id"));
            for (Object value : claimedOrder.getList("items", Object.class)) {
                deductStock(asDocument(value));
            }
            return claimedOrder;
        });
        if (order != null) {
            System.out.printf("[FULFILL] Transaction committed successfully for Order %s%n", order.get("_id"));
        }
        return order;
    }

    private Document claimOrder(String orderId, String paymentId, String signature) {
        Date now = new Date();
        Update update = new Update()
                .set("status", "PAID")
                .set("razorpayPaymentId", paymentId)
                .set("stockDeducted", true)
                .set("shipmentCreated", true)
                .set("paidAt", now)
                .set("updatedAt", now);
        if (signature != null && !signature.isBlank()) {
            update.set("razorpaySignature", signature);
        }

        Query query = Query.query(Criteria.where("razorpayOrderId").is(orderId)
                .and("stockDeducted").is(false)
                .and("status").is("PENDING"));
        return documents.findAndModify(query, update, FindAndModifyOptions.options().returnNew(true),
                Document.class, "orders");
    }

    private void deductStock(Document item) {
        int quantity = ((Number) item.get("quantity")).intValue();
        Query query = Query.query(Criteria.where("_id").is(item.get("product")).and("stock").gte(quantity));
        Update update = new Update().inc("stock", -quantity).set("updatedAt", new Date());
        Document product = documents.findAndModify(query, update, FindAndModifyOptions.options().returnNew(true),
                Document.class, "products");
        if (product == null) {
            throw new OutOfStock("Insufficient stock for product: " + item.getString("name"));
        }
        System.out.printf("[FULFILL] Stock deducted for \"%s\" (-%d) -> Remaining: %s%n",
                item.getString("name"), quantity, product.get("stock"));
    }

    private Document flagForRefund(String orderId, String paymentId, String signature, OutOfStock error) {
        System.err.printf("[FULFILL] OUT OF STOCK AFTER PAYMENT -> Flagging Order %s as NEEDS_REFUND%n", orderId);
        Update update = new Update()
                .set("status", "NEEDS_REFUND")
                .set("razorpayPaymentId", paymentId)
                .set("failureReason", error.getMessage())
                .set("updatedAt", new Date());
        if (signature != null && !signature.isBlank()) {
            update.set("razorpaySignature", signature);
        }
        Query query = Query.query(Criteria.where("razorpayOrderId").is(orderId));
        return documents.findAndModify(query, update, FindAndModifyOptions.options().returnNew(true),
                Document.class, "orders");
    }

    private Document findOrder(String orderId) {
        return documents.findOne(Query.query(Criteria.where("razorpayOrderId").is(orderId)),
                Document.class, "orders");
    }

    private static Document asDocument(Object value) {
        if (value instanceof Document document) {
            return document;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) value;
        return new Document(fields);
    }

    private static boolean isTransient(Exception error) {
        String message = error.getMessage();
        return message != null && (message.contains("TransientTransactionError")
                || message.contains("WriteConflict") || message.contains("112"));
    }

    private static void pauseBeforeRetry(int attempt) {
        try {
            Thread.sleep(50L * attempt);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class OutOfStock extends RuntimeException {
        private OutOfStock(String message) {
            super(message);
        }
    }
}
