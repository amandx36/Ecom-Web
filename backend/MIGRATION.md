# Java backend migration inventory

The original backend contains 11 JavaScript source files with backend logic. The inventory below maps each source/configuration input to its Java equivalent.

The Java implementation runs alongside the original Node backend. It uses Java 21, Spring Boot 3.5, Maven, Spring Web, Security (all existing routes remain public), Bean Validation dependency, Spring Data MongoDB, and the Razorpay Java SDK. MongoDB/Mongoose was the existing database; no relational schema conversion is performed. Controllers and services use the MongoDocumentRepository persistence boundary. Documents remain raw BSON so existing Mongoose __v and additional stored fields are preserved without lossy remapping.

| Existing JavaScript file | Java equivalent | Coverage |
| --- | --- | --- |
| `package.json` | `pom.xml` | Maven dependencies and Spring Boot runtime |
| `.env` | `application.properties` | Preserves existing environment variable names without copying secret values |
| `Flow.md` | `MIGRATION.md` | Documents the existing fulfillment flow and Java coverage |
| `src/server.js` | `EcomBackendApplication`, `SecurityConfig`, `RequestLoggingFilter` | Startup, port, CORS, request logging and route mounting |
| `src/config/db.js` | `application.properties`, Spring Data MongoDB auto configuration | Uses `MONGO_URI`, existing Mongo database |
| `src/routes/productRoutes.js` | `controller/ProductController.java` | Existing GET collection and GET by id routes |
| `src/controller/ProductController.js` | `controller/ProductController.java` | Active product queries and response shapes |
| `src/routes/paymentRoutes.js` | `controller/PaymentController.java`, `PaymentRateLimitFilter.java` | All payment routes, raw-body webhook path, 30 request/15 minute limiter |
| `src/controller/PaymentController.js` | `controller/PaymentController.java` | Order creation, verification, webhook, order fetch, tracking and retry |
| `src/models/Product.js` | MongoDB `products` documents accessed through `MongoDocumentRepository` | Existing fields and timestamps retained |
| `src/models/Order.js` | MongoDB `orders` documents accessed through `MongoDocumentRepository` | Existing nested customer/items/delivery fields and state retained |
| `src/services/fulfillmentService.js` | `service/FulfillmentService.java` | Transaction, stock deduction, idempotence and refund state |
| `src/services/deliveryService.js` | `service/DeliveryService.java` | Mockoon shipment call, retries, recovery operation and tracking sync |
| `src/seed.js` | `service/SeedDataRunner.java` | Same seed data; only runs when `APP_MODE=seed` |

## Configuration

Set the same values as the original service: `MONGO_URI`, `PORT`, `FRONTEND_URL`, `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`, and optional `DELIVERY_API_URL`. Start with `mvn spring-boot:run` from `backend/`. The default port remains 5000. When the URI has no database path, Spring uses MongoDB's default database name `test`; `MONGO_DATABASE` can explicitly select the database. To perform the original destructive seed operation, set `APP_MODE=seed` when starting the app.

MongoDB transactions require a replica set or sharded cluster, matching the existing `startSession()/startTransaction()` requirement.

## Verification status

The Maven package builds successfully. Live read-only checks passed for product list/detail and the invalid order ID response. Payment validation returned the expected 400 responses, and a correctly signed no-op webhook returned 200; no payment/order was created. Tracking was tested for an existing paid order, but the configured delivery provider at localhost:3001 did not respond, so the Java route returned 500. Payment creation/capture, shipment creation, and end-to-end checkout remain unverified because they would create external payment or shipping activity.
