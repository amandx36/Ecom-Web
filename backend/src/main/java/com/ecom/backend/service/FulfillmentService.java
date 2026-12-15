package com.ecom.backend.service;

import com.ecom.backend.util.JsonValues;
import org.bson.Document;
import org.bson.types.ObjectId;
import com.ecom.backend.repository.MongoDocumentRepository;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class FulfillmentService {
    private final MongoDocumentRepository documents; private final TransactionTemplate transactions; private final DeliveryService delivery;
    public FulfillmentService(MongoDocumentRepository documents,TransactionTemplate transactions,DeliveryService delivery){this.documents=documents;this.transactions=transactions;this.delivery=delivery;}
    public Document fulfill(String razorpayOrderId,String paymentId,String signature) {
        System.out.printf("[FULFILL] Starting atomic fulfillment -> Order: %s | Payment: %s%n",razorpayOrderId,paymentId);
        for(int attempt=1;attempt<=3;attempt++) try {
            Document claimed=transactions.execute(status->{
                Query orderQuery=Query.query(Criteria.where("razorpayOrderId").is(razorpayOrderId).and("stockDeducted").is(false).and("status").is("PENDING"));
                Update orderUpdate=new Update().set("status","PAID").set("razorpayPaymentId",paymentId).set("stockDeducted",true).set("shipmentCreated",true).set("paidAt",new java.util.Date()).set("updatedAt",new java.util.Date());
                if(signature!=null&&!signature.isBlank())orderUpdate.set("razorpaySignature",signature);
                Document order=documents.findAndModify(orderQuery,orderUpdate,FindAndModifyOptions.options().returnNew(true),Document.class,"orders");
                if(order==null)return null;
                System.out.printf("[FULFILL] Order %s claimed and marked PAID. Deducting stock...%n",order.get("_id"));
                for(Object value:order.getList("items",Object.class)){
                    Document item=value instanceof Document d?d:new Document((java.util.Map<String,Object>)value);
                    Object prodId=item.get("product"); int quantity=((Number)item.get("quantity")).intValue();
                    Document product=documents.findAndModify(Query.query(Criteria.where("_id").is(prodId).and("stock").gte(quantity)),new Update().inc("stock",-quantity).set("updatedAt",new java.util.Date()),FindAndModifyOptions.options().returnNew(true),Document.class,"products");
                    if(product==null)throw new OutOfStock("Insufficient stock for product: "+item.getString("name"));
                    System.out.printf("[FULFILL] Stock deducted for \"%s\" (-%d) -> Remaining: %s%n",item.getString("name"),quantity,product.get("stock"));
                }
                return order;
            });
            if(claimed==null){System.out.printf("[FULFILL] Order %s already processed or not PENDING (idempotent skip).%n",razorpayOrderId);return documents.findOne(Query.query(Criteria.where("razorpayOrderId").is(razorpayOrderId)),Document.class,"orders");}
            System.out.printf("[FULFILL] Transaction committed successfully for Order %s%n",claimed.get("_id"));
            return delivery.createShipmentForOrder(claimed);
        } catch(OutOfStock e){
            System.err.printf("[FULFILL] OUT OF STOCK AFTER PAYMENT -> Flagging Order %s as NEEDS_REFUND%n",razorpayOrderId);
            Update u=new Update().set("status","NEEDS_REFUND").set("razorpayPaymentId",paymentId).set("failureReason",e.getMessage()).set("updatedAt",new java.util.Date());if(signature!=null&&!signature.isBlank())u.set("razorpaySignature",signature);
            return documents.findAndModify(Query.query(Criteria.where("razorpayOrderId").is(razorpayOrderId)),u,FindAndModifyOptions.options().returnNew(true),Document.class,"orders");
        } catch(Exception e){
            if(attempt<3&&(e.getMessage()!=null&&(e.getMessage().contains("TransientTransactionError")||e.getMessage().contains("WriteConflict")||e.getMessage().contains("112")))){try{Thread.sleep(50L*attempt);}catch(InterruptedException x){Thread.currentThread().interrupt();}continue;}
            System.err.println("[FULFILL] Transaction failed permanently: "+e.getMessage());throw e;
        }
        throw new IllegalStateException("Fulfillment retries exhausted");
    }
    private static final class OutOfStock extends RuntimeException { private OutOfStock(String message){super(message);} }
}
