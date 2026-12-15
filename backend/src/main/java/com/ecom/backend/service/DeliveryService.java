package com.ecom.backend.service;

import com.ecom.backend.util.JsonValues;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Value;
import com.ecom.backend.repository.MongoDocumentRepository;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import java.util.*;

@Service
public class DeliveryService {
    private final MongoDocumentRepository documents; private final RestClient http;
    public DeliveryService(MongoDocumentRepository documents,@Value("${app.delivery-api-url}") String baseUrl){this.documents=documents;this.http=RestClient.builder().baseUrl(baseUrl).build();}
    public Document createShipmentForOrder(Document order) {
        Object id=order.get("_id");
        for(int attempt=1;attempt<=2;attempt++) try {
            System.out.printf("[DELIVERY] Attempt %d: Calling Mockoon for Order %s...%n",attempt,id);
            Map<String,Object> payload=Map.of("orderId",JsonValues.json(id),"customer",JsonValues.json(order.get("customer")),"items",JsonValues.json(order.get("items")));
            Map<?,?> body=http.post().uri("/api/shipments").contentType(MediaType.APPLICATION_JSON).body(payload).retrieve().body(Map.class);
            if(body!=null&&Boolean.TRUE.equals(body.get("success"))){Object status=body.containsKey("status")?body.get("status"):"PICKUP_SCHEDULED";Update u=new Update().set("shipmentCreated",true).set("updatedAt",new Date()).set("delivery.awbCode",body.get("awb_code")).set("delivery.courierName",body.get("courier_name")).set("delivery.status",status).set("delivery.estimatedDelivery",date(body.get("estimated_delivery")));
                Document updated=documents.findAndModify(Query.query(Criteria.where("_id").is(id)),u,org.springframework.data.mongodb.core.FindAndModifyOptions.options().returnNew(true),Document.class,"orders");System.out.println("[DELIVERY] Assigned! AWB: "+body.get("awb_code"));return updated;}
        }catch(Exception e){System.err.printf("[DELIVERY] Attempt %d failed for Order %s: %s%n",attempt,id,e.getMessage());if(attempt<2)try{Thread.sleep(500L*attempt);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}}
        System.err.printf("[DELIVERY] All retries failed for Order %s. Flagging for recovery.%n",id);
        return documents.findAndModify(Query.query(Criteria.where("_id").is(id)),new Update().set("shipmentCreated",false).set("updatedAt",new Date()).set("delivery.status","FAILED"),org.springframework.data.mongodb.core.FindAndModifyOptions.options().returnNew(true),Document.class,"orders");
    }
    public void retryFailedShipments(){for(Document order:documents.find(Query.query(Criteria.where("status").is("PAID").and("shipmentCreated").is(false)).limit(10),Document.class,"orders")){
        Document locked=documents.findAndModify(Query.query(Criteria.where("_id").is(order.get("_id")).and("shipmentCreated").is(false)),new Update().set("shipmentCreated",true).set("updatedAt",new Date()),org.springframework.data.mongodb.core.FindAndModifyOptions.options().returnNew(true),Document.class,"orders");if(locked!=null)createShipmentForOrder(locked);
    }}
    public Object syncShipmentStatus(String id){ObjectId oid=JsonValues.objectId(id);Document order=oid==null?null:documents.findById(oid,Document.class,"orders");if(order==null)return null;Map<String,Object> delivery=JsonValues.map(order.get("delivery"));Object awb=delivery.get("awbCode");if(awb==null)return null;
        Map<?,?> body=http.get().uri("/api/shipments/{awb}",awb).retrieve().body(Map.class);Update u=new Update().set("delivery.status",body.get("current_status")).set("delivery.lastLocation",body.get("location")).set("updatedAt",new Date());Document updated=documents.findAndModify(Query.query(Criteria.where("_id").is(oid)),u,org.springframework.data.mongodb.core.FindAndModifyOptions.options().returnNew(true),Document.class,"orders");return updated==null?null:JsonValues.map(updated.get("delivery"));
    }
    private Date date(Object value){if(value==null)return null;if(value instanceof Date d)return d;return Date.from(java.time.Instant.parse(value.toString()));}
}
