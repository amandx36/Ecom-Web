const express = require("express");
const router = express.Router();
const {
    getProducts,
    getProductById
} = require("../controller/ProductController");

//get all product 
router.get("/", getProducts);

//single product 
router.get("/:id", getProductById);

module.exports = router;