require("dotenv").config();

const mongoose = require("mongoose");
const Product = require("./models/Product");

const products = [
    {
        name: "Wireless Headphones",
        description: "Premium wireless headphones with deep bass.",
        price: 1999,
        category: "Electronics",
        image: "https://images.unsplash.com/photo-1505740420928-5e560c06d30e?w=600",
        stock: 20
    },
    {
        name: "Smart Watch",
        description: "Modern smartwatch with fitness tracking.",
        price: 2499,
        category: "Electronics",
        image: "https://images.unsplash.com/photo-1523275335684-37898b6baf30?w=600",
        stock: 15
    },
    {
        name: "Running Shoes",
        description: "Comfortable everyday running shoes.",
        price: 1799,
        category: "Fashion",
        image: "https://images.unsplash.com/photo-1542291026-7eec264c27ff?w=600",
        stock: 30
    },
    {
        name: "Backpack",
        description: "Minimal everyday backpack.",
        price: 1299,
        category: "Accessories",
        image: "https://images.unsplash.com/photo-1553062407-98eeb64c6a62?w=600",
        stock: 12
    },
    {
        name: "Camera",
        description: "Compact camera for photography lovers.",
        price: 8999,
        category: "Electronics",
        image: "https://images.unsplash.com/photo-1516035069371-29a1b244cc32?w=600",
        stock: 8
    },
    {
        name: "Sunglasses",
        description: "Classic sunglasses with a modern design.",
        price: 999,
        category: "Fashion",
        image: "https://images.unsplash.com/photo-1511499767150-a48a237f0083?w=600",
        stock: 25
    }
];

async function seedDatabase() {
    try {
        await mongoose.connect(process.env.MONGO_URI);

        await Product.deleteMany({});

        await Product.insertMany(products);

        console.log("Products inserted successfully");

    } catch (error) {
        console.error(error);

    } finally {
        await mongoose.disconnect();
    }
}

seedDatabase();