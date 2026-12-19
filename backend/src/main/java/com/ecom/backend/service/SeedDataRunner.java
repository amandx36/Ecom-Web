package com.ecom.backend.service;

import com.ecom.backend.repository.MongoDocumentRepository;
import org.bson.Document;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;

@Component
public class SeedDataRunner implements CommandLineRunner {
    private final MongoDocumentRepository documents;
    private final Environment environment;

    public SeedDataRunner(MongoDocumentRepository documents, Environment environment) {
        this.documents = documents;
        this.environment = environment;
    }

    @Override
    public void run(String... args) {
        if (!"seed".equals(environment.getProperty("APP_MODE"))) {
            return;
        }

        List<Document> products = List.of(
                product("Wireless Headphones", "Premium wireless headphones with deep bass.", 1999,
                        "Electronics", "https://images.unsplash.com/photo-1505740420928-5e560c06d30e?w=600", 20),
                product("Smart Watch", "Modern smartwatch with fitness tracking.", 2499,
                        "Electronics", "https://images.unsplash.com/photo-1523275335684-37898b6baf30?w=600", 15),
                product("Running Shoes", "Comfortable everyday running shoes.", 1799,
                        "Fashion", "https://images.unsplash.com/photo-1542291026-7eec264c27ff?w=600", 30),
                product("Backpack", "Minimal everyday backpack.", 1299,
                        "Accessories", "https://images.unsplash.com/photo-1553062407-98eeb64c6a62?w=600", 12),
                product("Camera", "Compact camera for photography lovers.", 8999,
                        "Electronics", "https://images.unsplash.com/photo-1516035069371-29a1b244cc32?w=600", 8),
                product("Sunglasses", "Classic sunglasses with a modern design.", 999,
                        "Fashion", "https://images.unsplash.com/photo-1511499767150-a48a237f0083?w=600", 25));

        documents.dropCollection("products");
        documents.insertAll(products, "products");
        System.out.println("Products inserted successfully");
    }

    private static Document product(String name, String description, double price, String category,
                                    String image, int stock) {
        Date now = new Date();
        return new Document("name", name)
                .append("description", description)
                .append("price", price)
                .append("category", category)
                .append("image", image)
                .append("stock", stock)
                .append("isActive", true)
                .append("createdAt", now)
                .append("updatedAt", now);
    }
}
