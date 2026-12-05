const Product = require("../models/Product");

// GET ALL PRODUCTS
exports.getProducts = async (request, response) => {
    try {
        const products = await Product.find({
            isActive: true
        });

        response.status(200).json({
            success: true,
            count: products.length,
            products
        });

    } catch (error) {
        response.status(500).json({
            success: false,
            message: error.message
        });
    }
};

// GET SINGLE PRODUCT
exports.getProductById = async (request, response) => {
    try {
        const product = await Product.findOne({
            _id: request.params.id,
            isActive: true
        });

        if (!product) {
            return response.status(404).json({
                success: false,
                message: "Product not found"
            });
        }

        response.json({
            success: true,
            product
        });

    } catch (error) {
        response.status(500).json({
            success: false,
            message: error.message
        });
    }
};