package com.ecom.backend.controller;

import com.ecom.backend.service.OrderLookupService;
import com.ecom.backend.service.PaymentCheckoutService;
import com.ecom.backend.service.PaymentVerificationService;
import com.ecom.backend.service.ShipmentManagementService;
import com.ecom.backend.dto.request.CheckoutRequest;
import com.ecom.backend.dto.request.PaymentVerificationRequest;
import com.ecom.backend.service.UseCaseResult;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** HTTP adapter for checkout, payment callbacks, order reads and shipment actions. */
@RestController
@RequestMapping("/api/payments")
public class PaymentController {
    private final PaymentCheckoutService checkout;
    private final PaymentVerificationService verification;
    private final OrderLookupService orders;
    private final ShipmentManagementService shipments;

    public PaymentController(PaymentCheckoutService checkout, PaymentVerificationService verification,
                             OrderLookupService orders, ShipmentManagementService shipments) {
        this.checkout = checkout;
        this.verification = verification;
        this.orders = orders;
        this.shipments = shipments;
    }

    @PostMapping("/create-order")
    public ResponseEntity<?> createOrder(@RequestBody(required = false) CheckoutRequest body) {
        return toHttpResponse(checkout.createOrder(body));
    }

    @PostMapping("/verify")
    public ResponseEntity<?> verifyPayment(@RequestBody(required = false) PaymentVerificationRequest body) {
        return toHttpResponse(verification.verifyPayment(body));
    }

    @PostMapping(value = "/webhook", consumes = "application/json")
    public ResponseEntity<?> webhook(@RequestBody byte[] raw,
                                     @RequestHeader(value = "x-razorpay-signature", required = false) String signature) {
        return toHttpResponse(verification.processWebhook(raw, signature));
    }

    @GetMapping("/orders/{id}")
    public ResponseEntity<?> getOrder(@PathVariable String id) {
        return toHttpResponse(orders.getOrder(id));
    }

    @GetMapping("/orders/{id}/track")
    public ResponseEntity<?> track(@PathVariable String id) {
        return toHttpResponse(shipments.track(id));
    }

    @PostMapping("/orders/{id}/retry-shipment")
    public ResponseEntity<?> retryShipment(@PathVariable String id) {
        return toHttpResponse(shipments.retry(id));
    }

    private static ResponseEntity<?> toHttpResponse(UseCaseResult result) {
        return ResponseEntity.status(result.status()).body(result.body());
    }
}
