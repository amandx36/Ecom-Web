package com.ecom.backend.controller;

import com.ecom.backend.repository.MongoDocumentRepository;
import com.ecom.backend.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PaymentControllerTest {
    private static final String KEY_SECRET = "test-key-secret";
    private static final String WEBHOOK_SECRET = "test-webhook-secret";
    private MongoDocumentRepository documents;
    private PaymentGatewayService gateway;
    private FulfillmentService fulfillment;
    private DeliveryService delivery;
    private MockMvc mvc;
    private ObjectMapper mapper;

    @BeforeEach void setUp() {
        documents = mock(MongoDocumentRepository.class); gateway = mock(PaymentGatewayService.class);
        fulfillment = mock(FulfillmentService.class); delivery = mock(DeliveryService.class); mapper = new ObjectMapper();
        PaymentCheckoutService checkout = new PaymentCheckoutService(documents, gateway);
        PaymentVerificationService verification = new PaymentVerificationService(documents, gateway, fulfillment, mapper, KEY_SECRET, WEBHOOK_SECRET);
        OrderLookupService orders = new OrderLookupService(documents);
        ShipmentManagementService shipments = new ShipmentManagementService(documents, delivery);
        mvc = MockMvcBuilders.standaloneSetup(new PaymentController(checkout, verification, orders, shipments)).build();
    }

    @Test void shouldRejectMissingPaymentVerificationFields() throws Exception {
        mvc.perform(post("/api/payments/verify").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Missing payment verification fields"));
    }

    @Test void shouldRejectInvalidCheckoutSignatureAndFailPendingOrder() throws Exception {
        mvc.perform(post("/api/payments/verify").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(Map.of("razorpay_order_id", "order_1", "razorpay_payment_id", "pay_1", "razorpay_signature", "0".repeat(64)))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Invalid payment signature"));
        verify(documents).updateFirst(any(Query.class), any(), eq("orders"));
        verifyNoInteractions(gateway, fulfillment);
    }

    @Test void shouldNotAcceptValidFormatButIncorrectCheckoutSignature() throws Exception {
        String body = mapper.writeValueAsString(Map.of("razorpay_order_id", "order_1", "razorpay_payment_id", "pay_1", "razorpay_signature", "a".repeat(64)));
        mvc.perform(post("/api/payments/verify").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @Test void shouldRejectInvalidWebhookSignature() throws Exception {
        mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON).header("x-razorpay-signature", "f".repeat(64)).content("{}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Invalid webhook signature"));
        verifyNoInteractions(fulfillment);
    }

    @Test void shouldRejectMissingWebhookSignature() throws Exception {
        mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test void shouldAcceptSignedUnknownWebhookEventWithoutMutatingOrders() throws Exception {
        byte[] payload = "{\"event\":\"payment.authorized\",\"payload\":{}}".getBytes(StandardCharsets.UTF_8);
        mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON).header("x-razorpay-signature", hmac(WEBHOOK_SECRET, payload)).content(payload))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ok"));
        verifyNoInteractions(documents, fulfillment);
    }

    @Test void shouldMarkPendingOrderFailedForSignedPaymentFailedWebhook() throws Exception {
        byte[] payload = "{\"event\":\"payment.failed\",\"payload\":{\"payment\":{\"entity\":{\"order_id\":\"order_1\",\"error_description\":\"declined\"}}}}".getBytes(StandardCharsets.UTF_8);
        mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON).header("x-razorpay-signature", hmac(WEBHOOK_SECRET, payload)).content(payload))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ok"));
        verify(documents).updateFirst(any(Query.class), any(), eq("orders"));
    }

    @Test void shouldRejectEmptyCartBeforeCallingGateway() throws Exception {
        mvc.perform(post("/api/payments/create-order").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Cart is empty"));
        verifyNoInteractions(gateway);
    }

    @Test void shouldRejectMissingCustomerFieldsBeforeCallingGateway() throws Exception {
        String body = "{\"items\":[{\"productId\":\"507f1f77bcf86cd799439011\",\"quantity\":1}]}";
        mvc.perform(post("/api/payments/create-order").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Complete customer details are required"));
        verifyNoInteractions(gateway);
    }

    @Test void shouldCreateOrderUsingDatabasePriceInsteadOfClientPrice() throws Exception {
        ObjectId productId = new ObjectId("507f1f77bcf86cd799439011");
        when(documents.find(any(Query.class), eq(Document.class), eq("products"))).thenReturn(java.util.List.of(
                new Document("_id", productId).append("name", "Camera").append("price", 250.0).append("stock", 5)));
        when(gateway.createOrder(eq(50000), eq("INR"), anyString(), eq("buyer@example.com")))
                .thenReturn(new JSONObject().put("id", "rzp_order").put("amount", 50000).put("currency", "INR"));
        when(documents.insert(any(Document.class), eq("orders"))).thenAnswer(invocation -> {
            Document order = invocation.getArgument(0); order.put("_id", new ObjectId()); return order;
        });
        String body = "{\"items\":[{\"productId\":\"507f1f77bcf86cd799439011\",\"quantity\":2,\"price\":0.01}],"
                + "\"customer\":{\"name\":\"Buyer\",\"email\":\"BUYER@example.com\",\"phone\":\"123\",\"address\":\"Street\"}}";
        mvc.perform(post("/api/payments/create-order").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.amount").value(50000)).andExpect(jsonPath("$.currency").value("INR"));
        verify(gateway).createOrder(eq(50000), eq("INR"), anyString(), eq("buyer@example.com"));
    }

    @Test void shouldRejectCapturedPaymentWhenGatewayAmountDoesNotMatchOrder() throws Exception {
        when(documents.findOne(any(Query.class), eq(Document.class), eq("orders"))).thenReturn(new Document("totalAmount", 12.50).append("currency", "INR"));
        when(gateway.fetchPayment("pay_1")).thenReturn(new JSONObject().put("order_id", "order_1").put("amount", 1).put("currency", "INR").put("status", "captured"));
        String signature = hmac(KEY_SECRET, "order_1|pay_1".getBytes(StandardCharsets.UTF_8));
        String body = mapper.writeValueAsString(Map.of("razorpay_order_id", "order_1", "razorpay_payment_id", "pay_1", "razorpay_signature", signature));
        mvc.perform(post("/api/payments/verify").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Payment is not captured or amount/currency mismatch"));
        verifyNoInteractions(fulfillment);
    }

    @Test void shouldRejectValidlySignedPaymentForUnknownOrder() throws Exception {
        when(documents.findOne(any(Query.class), eq(Document.class), eq("orders"))).thenReturn(null);
        String signature = hmac(KEY_SECRET, "order_unknown|pay_1".getBytes(StandardCharsets.UTF_8));
        String body = mapper.writeValueAsString(Map.of("razorpay_order_id", "order_unknown", "razorpay_payment_id", "pay_1", "razorpay_signature", signature));
        mvc.perform(post("/api/payments/verify").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Order not found"));
        verifyNoInteractions(fulfillment);
    }

    @Test void shouldRejectMalformedOrderIdOnLookup() throws Exception {
        mvc.perform(get("/api/payments/orders/invalid"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Invalid order ID"));
    }

    @Test void shouldReturnNotFoundWhenShipmentIsNotAssigned() throws Exception {
        when(delivery.syncShipmentStatus("507f1f77bcf86cd799439011")).thenReturn(null);
        mvc.perform(get("/api/payments/orders/507f1f77bcf86cd799439011/track"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Shipment not assigned yet"));
    }

    private static String hmac(String secret, byte[] payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(payload));
    }
}
