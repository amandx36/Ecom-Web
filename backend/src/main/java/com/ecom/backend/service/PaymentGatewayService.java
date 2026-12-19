package com.ecom.backend.service;

import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class PaymentGatewayService {
    private final String keyId;
    private final String keySecret;

    public PaymentGatewayService(@Value("${app.razorpay-key-id}") String keyId,
                                 @Value("${app.razorpay-key-secret}") String keySecret) {
        this.keyId = keyId;
        this.keySecret = keySecret;
    }

    public JSONObject createOrder(int amount, String currency, String receipt, String email)
            throws RazorpayException {
        JSONObject options = new JSONObject()
                .put("amount", amount)
                .put("currency", currency)
                .put("receipt", receipt)
                .put("notes", new JSONObject().put("customerEmail", email));
        return client().orders.create(options).toJson();
    }

    public JSONObject fetchPayment(String paymentId) throws RazorpayException {
        return client().payments.fetch(paymentId).toJson();
    }

    private RazorpayClient client() throws RazorpayException {
        return new RazorpayClient(keyId, keySecret);
    }
}
