package com.ecom.backend.service;

import com.ecom.backend.repository.MongoDocumentRepository;
import com.ecom.backend.util.JsonValues;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bson.Document;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;

/** Verifies signed payment callbacks and applies the corresponding order state changes. */
@Service
public class PaymentVerificationService {
    private static final Pattern SHA256_HEX = Pattern.compile("(?i)[a-f0-9]{64}");
    private final MongoDocumentRepository documents;
    private final PaymentGatewayService gateway;
    private final FulfillmentService fulfillment;
    private final ObjectMapper mapper;
    private final String keySecret;
    private final String webhookSecret;

    public PaymentVerificationService(MongoDocumentRepository documents, PaymentGatewayService gateway,
                                     FulfillmentService fulfillment, ObjectMapper mapper,
                                     @Value("${app.razorpay-key-secret}") String keySecret,
                                     @Value("${app.razorpay-webhook-secret}") String webhookSecret) {
        this.documents = documents;
        this.gateway = gateway;
        this.fulfillment = fulfillment;
        this.mapper = mapper;
        this.keySecret = keySecret;
        this.webhookSecret = webhookSecret;
    }

    public ResponseEntity<?> verifyPayment(Map<String, Object> request) {
        try {
            Map<String, Object> body = request == null ? Map.of() : request;
            String orderId = string(body.get("razorpay_order_id"));
            String paymentId = string(body.get("razorpay_payment_id"));
            String signature = string(body.get("razorpay_signature"));
            if (blank(orderId) || blank(paymentId) || blank(signature)) {
                return message(400, "Missing payment verification fields");
            }

            String expectedSignature = hmac(keySecret, (orderId + "|" + paymentId).getBytes(StandardCharsets.UTF_8));
            if (!validSignature(signature) || !constantTimeEquals(expectedSignature, signature)) {
                failPendingOrder(orderId, "Invalid checkout signature");
                return message(400, "Invalid payment signature");
            }

            Document order = documents.findOne(Query.query(Criteria.where("razorpayOrderId").is(orderId)), Document.class, "orders");
            if (order == null) return message(404, "Order not found");

            JSONObject payment = gateway.fetchPayment(paymentId);
            int expectedAmount = (int) Math.round(((Number) order.get("totalAmount")).doubleValue() * 100);
            if (!orderId.equals(payment.optString("order_id")) || payment.optInt("amount") != expectedAmount
                    || !Objects.equals(payment.optString("currency"), order.getString("currency"))
                    || !"captured".equals(payment.optString("status"))) {
                return message(409, "Payment is not captured or amount/currency mismatch");
            }

            Document fulfilled = fulfillment.fulfill(orderId, paymentId, signature);
            if (fulfilled == null) return message(500, "Payment verification failed");
            String status = fulfilled.getString("status");
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("message", "NEEDS_REFUND".equals(status)
                    ? "Item went out of stock during payment; refund queued" : "Payment verified successfully");
            response.put("orderId", fulfilled.getObjectId("_id").toHexString());
            response.put("status", status);
            response.put("delivery", JsonValues.json(fulfilled.get("delivery")));
            return ResponseEntity.ok(response);
        } catch (Exception error) {
            System.err.println("[VERIFY] Error: " + error);
            return message(500, "Payment verification failed");
        }
    }

    public ResponseEntity<?> processWebhook(byte[] rawBody, String signature) {
        try {
            if (blank(signature) || blank(webhookSecret) || rawBody == null) {
                return message(400, "Invalid webhook request");
            }
            if (!validSignature(signature)
                    || !constantTimeEquals(hmac(webhookSecret, rawBody), signature)) {
                return message(401, "Invalid webhook signature");
            }

            Map<String, Object> event = mapper.readValue(rawBody, new TypeReference<>() { });
            String eventType = string(event.get("event"));
            Map<String, Object> payload = JsonValues.map(event.get("payload"));
            Map<String, Object> paymentContainer = JsonValues.map(payload.get("payment"));
            Map<String, Object> payment = JsonValues.map(paymentContainer.get("entity"));

            if ("payment.captured".equals(eventType)) {
                processCapturedPayment(payment);
            } else if ("payment.failed".equals(eventType)) {
                processFailedPayment(payment);
            }
            return ResponseEntity.ok(Map.of("status", "ok"));
        } catch (Exception error) {
            System.err.println("[WEBHOOK] ERROR: " + error);
            return message(500, "Webhook processing error");
        }
    }

    private void processCapturedPayment(Map<String, Object> payment) {
        String orderId = string(payment.get("order_id"));
        Document order = documents.findOne(Query.query(Criteria.where("razorpayOrderId").is(orderId)), Document.class, "orders");
        if (order == null) return;

        int expectedAmount = (int) Math.round(((Number) order.get("totalAmount")).doubleValue() * 100);
        if (money(payment.get("amount")) == expectedAmount
                && Objects.equals(payment.get("currency"), order.get("currency"))
                && "captured".equals(payment.get("status"))) {
            fulfillment.fulfill(orderId, string(payment.get("id")), null);
        }
    }

    private void processFailedPayment(Map<String, Object> payment) {
        Object orderId = payment.get("order_id");
        Object reason = payment.getOrDefault("error_description", "Payment failed");
        documents.updateFirst(Query.query(Criteria.where("razorpayOrderId").is(orderId).and("status").is("PENDING")),
                new Update().set("status", "FAILED").set("failureReason", reason).set("updatedAt", new Date()), "orders");
    }

    private void failPendingOrder(String orderId, String reason) {
        documents.updateFirst(Query.query(Criteria.where("razorpayOrderId").is(orderId).and("status").is("PENDING")),
                new Update().set("status", "FAILED").set("failureReason", reason).set("updatedAt", new Date()), "orders");
    }

    private static boolean validSignature(String signature) {
        return signature != null && SHA256_HEX.matcher(signature).matches();
    }

    private static boolean constantTimeEquals(String expected, String supplied) {
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                supplied.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
    }

    private static String hmac(String secret, byte[] body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(body));
    }

    private static ResponseEntity<Map<String, String>> message(int status, String text) {
        return ResponseEntity.status(status).body(Map.of("message", text));
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static String string(Object value) { return value == null ? null : value.toString(); }
    private static int money(Object value) { return value instanceof Number number ? number.intValue() : Integer.MIN_VALUE; }
}
