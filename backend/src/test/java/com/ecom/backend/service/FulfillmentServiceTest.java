package com.ecom.backend.service;

import com.ecom.backend.repository.MongoDocumentRepository;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FulfillmentServiceTest {
    private MongoDocumentRepository documents;
    private TransactionTemplate transactions;
    private DeliveryService delivery;
    private FulfillmentService service;

    @BeforeEach void setUp() {
        documents = mock(MongoDocumentRepository.class); transactions = mock(TransactionTemplate.class); delivery = mock(DeliveryService.class);
        service = new FulfillmentService(documents, transactions, delivery);
        when(transactions.execute(any(TransactionCallback.class))).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
    }

    @Test void shouldAtomicallyClaimOrderDeductStockAndCreateShipment() {
        ObjectId orderId = new ObjectId("507f1f77bcf86cd799439011");
        ObjectId productId = new ObjectId("507f1f77bcf86cd799439012");
        Document order = new Document("_id", orderId).append("razorpayOrderId", "order_1").append("status", "PAID")
                .append("items", List.of(new Document("product", productId).append("name", "Shoes").append("quantity", 2)));
        when(documents.findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Document.class), eq("orders"))).thenReturn(order);
        when(documents.findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Document.class), eq("products")))
                .thenReturn(new Document("_id", productId).append("stock", 3));
        when(delivery.createShipmentForOrder(order)).thenReturn(order);

        Document result = service.fulfill("order_1", "pay_1", "signature");

        assertThat(result).isSameAs(order);
        verify(documents).findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Document.class), eq("products"));
        verify(delivery).createShipmentForOrder(order);
    }

    @Test void shouldReturnExistingOrderWithoutDeductingStockWhenAlreadyFulfilled() {
        Document existing = new Document("_id", new ObjectId()).append("status", "PAID");
        when(documents.findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Document.class), eq("orders"))).thenReturn(null);
        when(documents.findOne(any(Query.class), eq(Document.class), eq("orders"))).thenReturn(existing);

        assertThat(service.fulfill("order_done", "pay_1", null)).isSameAs(existing);
        verify(documents, never()).findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Document.class), eq("products"));
        verifyNoInteractions(delivery);
    }

    @Test void shouldMarkOrderNeedsRefundWhenStockIsLostAfterPayment() {
        ObjectId productId = new ObjectId();
        Document order = new Document("_id", new ObjectId()).append("items", List.of(new Document("product", productId).append("name", "Shoes").append("quantity", 2)));
        Document needsRefund = new Document("status", "NEEDS_REFUND");
        when(documents.findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Document.class), eq("orders")))
                .thenReturn(order, needsRefund);
        when(documents.findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Document.class), eq("products"))).thenReturn(null);

        assertThat(service.fulfill("order_1", "pay_1", null)).isSameAs(needsRefund);
        verify(delivery, never()).createShipmentForOrder(any());
        verify(documents, times(2)).findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Document.class), eq("orders"));
    }
}
