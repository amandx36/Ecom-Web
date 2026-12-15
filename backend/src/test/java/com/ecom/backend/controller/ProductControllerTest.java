package com.ecom.backend.controller;

import com.ecom.backend.repository.MongoDocumentRepository;
import com.ecom.backend.service.ProductCatalogService;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ProductControllerTest {
    private MongoDocumentRepository documents;
    private MockMvc mvc;

    @BeforeEach void setUp() {
        documents = mock(MongoDocumentRepository.class);
        mvc = MockMvcBuilders.standaloneSetup(new ProductController(new ProductCatalogService(documents))).build();
    }

    @Test void shouldReturnActiveProductsAndCount() throws Exception {
        when(documents.find(any(Query.class), eq(Document.class), eq("products")))
                .thenReturn(List.of(new Document("_id", new ObjectId("507f1f77bcf86cd799439011")).append("name", "Headphones").append("isActive", true)));
        mvc.perform(get("/api/products"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.count").value(1)).andExpect(jsonPath("$.products[0].name").value("Headphones"))
                .andExpect(jsonPath("$.products[0]._id").value("507f1f77bcf86cd799439011"));
    }

    @Test void shouldReturnEmptyProductCollection() throws Exception {
        when(documents.find(any(Query.class), eq(Document.class), eq("products"))).thenReturn(List.of());
        mvc.perform(get("/api/products/"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.count").value(0)).andExpect(jsonPath("$.products").isEmpty());
    }

    @Test void shouldFetchActiveProductById() throws Exception {
        when(documents.findOne(any(Query.class), eq(Document.class), eq("products")))
                .thenReturn(new Document("_id", new ObjectId("507f1f77bcf86cd799439011")).append("name", "Camera").append("isActive", true));
        mvc.perform(get("/api/products/507f1f77bcf86cd799439011"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.product.name").value("Camera"));
    }

    @Test void shouldReturnNotFoundForMissingOrInactiveProduct() throws Exception {
        when(documents.findOne(any(Query.class), eq(Document.class), eq("products"))).thenReturn(null);
        mvc.perform(get("/api/products/507f1f77bcf86cd799439011"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Product not found"));
    }

    @Test void shouldPreserveCurrentInvalidObjectIdResponse() throws Exception {
        mvc.perform(get("/api/products/not-an-object-id"))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.success").value(false));
        verifyNoInteractions(documents);
    }
}
