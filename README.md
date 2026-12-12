# Modern POS Backend (Spring Boot + PostgreSQL + Bakong KHQR)

## Quick Start

1. Create PostgreSQL database:
   ```sql
   CREATE DATABASE pos_db;
   ```
2. Copy `.env.example` to `.env` (or export environment variables) and set `BAKONG_API_TOKEN` and `BAKONG_ACCOUNT_ID`.
3. Run the application:
   ```bash
   ./mvnw spring-boot:run
   ```
4. API Base URL for Next.js frontend (`NEXT_PUBLIC_API_URL`):
   `http://localhost:8080/api`

## Core Endpoints
- `GET /api/dashboard/summary`
- `GET /api/categories`, `POST /api/categories`
- `GET /api/products`, `POST /api/products`, `PUT /api/products/{id}`, `DELETE /api/products/{id}`
- `GET /api/inventory/movements`, `POST /api/inventory/adjust`
- `GET /api/customers`, `POST /api/customers`
- `GET /api/orders`, `GET /api/orders/{id}`, `POST /api/orders`, `POST /api/orders/{id}/cancel`, `POST /api/orders/{id}/refund`
- `POST /api/payments/bakong/status`
