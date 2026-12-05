const express = require("express");
const cores = require("cors");

require("dotenv").config();

// initilze the application 
const app = express();
app.use(cores());
app.use(express.json()); // for parsing application/json

// routes 
app.get("/", (req, res) => {
    res.send("Hello World");
});

// start the server
const PORT = process.env.PORT || 5000;
app.listen(PORT, () => {
    console.log(`Server is running on port ${PORT}`);
});
