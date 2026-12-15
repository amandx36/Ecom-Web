package com.ecom.backend.util;

import org.bson.Document;
import org.bson.types.ObjectId;
import java.util.*;

public final class JsonValues {
    private JsonValues() {}
    public static Object json(Object value) {
        if(value instanceof ObjectId id) return id.toHexString();
        if(value instanceof Date d) return d.toInstant().toString();
        if(value instanceof Document doc){Map<String,Object> out=new LinkedHashMap<>();doc.forEach((k,v)->out.put(k,json(v)));return out;}
        if(value instanceof Map<?,?> map){Map<String,Object> out=new LinkedHashMap<>();map.forEach((k,v)->out.put(String.valueOf(k),json(v)));return out;}
        if(value instanceof Collection<?> c)return c.stream().map(JsonValues::json).toList();
        return value;
    }
    public static ObjectId objectId(String value) { return ObjectId.isValid(value) ? new ObjectId(value) : null; }
    @SuppressWarnings("unchecked")
    public static Map<String,Object> map(Object value) { return value instanceof Map<?,?> m ? (Map<String,Object>)m : Map.of(); }
}
