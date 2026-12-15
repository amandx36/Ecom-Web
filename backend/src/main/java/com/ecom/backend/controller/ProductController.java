package com.ecom.backend.controller;

import com.ecom.backend.service.ProductCatalogService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** HTTP adapter for product catalog reads. */
@RestController
@RequestMapping("/api/products")
public class ProductController {
    private final ProductCatalogService products;

    public ProductController(ProductCatalogService products) {
        this.products = products;
    }

    @GetMapping({"", "/"})
    public ResponseEntity<?> getProducts() {
        return products.getProducts();
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getProductById(@PathVariable String id) {
        return products.getProductById(id);
    }
}
