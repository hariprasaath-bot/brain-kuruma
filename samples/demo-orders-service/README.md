# demo-orders-service

Sample Spring Boot 3 service for the AIDLC software factory demo.

- `GET /api/orders` – list orders
- `GET /api/orders/{id}` – one order
- `POST /api/orders` – create an order (`{"customer":"Ana","items":[{"sku":"BOOK-1","quantity":2,"unitPrice":12.5}]}`)
- `GET /actuator/health`

Build and test with coverage: `mvn verify` (report in `target/site/jacoco`).

A good demo story: *"As a customer I want to cancel an order that has not shipped yet."*
