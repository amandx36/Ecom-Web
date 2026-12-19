package com.ecom.backend.controller;

import com.ecom.backend.service.ProductCatalogService;
import com.ecom.backend.service.UseCaseResult;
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
        return toHttpResponse(products.getProducts());
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getProductById(@PathVariable String id) {
        return toHttpResponse(products.getProductById(id));
    }

    private static ResponseEntity<?> toHttpResponse(UseCaseResult result) {
        return ResponseEntity.status(result.status()).body(result.body());
    }
}
