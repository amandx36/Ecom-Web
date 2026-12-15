package com.ecom.backend.repository;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;
import java.util.List;

/**
 * Collection-oriented persistence boundary. Raw BSON Documents intentionally
 * retain Mongoose fields not owned by this service (for example __v).
 */
@Repository
public class MongoDocumentRepository {
    private final MongoTemplate mongo;
    public MongoDocumentRepository(MongoTemplate mongo) { this.mongo=mongo; }
    public <T> List<T> find(Query query,Class<T> type,String collection) { return mongo.find(query,type,collection); }
    public <T> T findOne(Query query,Class<T> type,String collection) { return mongo.findOne(query,type,collection); }
    public <T> T findById(Object id,Class<T> type,String collection) { return mongo.findById(id,type,collection); }
    public <T> T findAndModify(Query query,Update update,FindAndModifyOptions options,Class<T> type,String collection) { return mongo.findAndModify(query,update,options,type,collection); }
    public <T> T insert(T document,String collection) { return mongo.insert(document,collection); }
    public void insertAll(List<?> documents,String collection) { mongo.insert(documents,collection); }
    public void updateFirst(Query query,Update update,String collection) { mongo.updateFirst(query,update,collection); }
    public void dropCollection(String collection) { mongo.dropCollection(collection); }
}
