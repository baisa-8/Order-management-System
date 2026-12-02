# Wholesale Order Management System (OMS)

A production-quality, menu-driven CLI order management system for a small wholesale business, built in **Java 21** without application frameworks, packaged as an executable fat JAR with Maven, and backed by **MySQL 8.4+** via **JDBC** and **HikariCP**.

---

## Features

- **Customer Management**: Create, update, deactivate, list, and search customers by name or email, with database-enforced unique email constraints and input normalization.
- **Product Catalog & Optimistic Locking**: Create products with unique SKUs, track stock quantities and reorder levels, list low-stock items, and adjust prices safely with `version`-checked optimistic locking (`ConcurrentUpdateException`).
- **Transactional Order Lifecycle**: Place multi-line orders in a single ACID transaction with atomic stock decrements (`WHERE stock_qty >= ?`), deadlock-safe product ID ordering, `OrderStatus` state machine (`NEW`, `PAID`, `SHIPPED`, `CANCELLED`), and stock-restoring cancellation of `NEW` orders.
- **Sealed Payment Hierarchy**: Record `CASH`, `CARD`, or `UPI` payments modeled via a Java 21 `sealed interface PaymentMethod` (`CashPayment`, `CardPayment`, `UpiPayment`), automatically transitioning an order to `PAID` once fully settled.
- **CSV Stock Receipts**: Import incoming inventory CSVs, isolate malformed or unknown-SKU rows into a structured rejection report (exportable to CSV), and apply all valid stock additions in a single transaction.
- **Stream-Based Reports & Atomic CSV Exports**: Console and CSV-exportable reports (written atomically via temp file + `ATOMIC_MOVE`):
  - Revenue by Month
  - Top 10 Customers
  - Category Sales Share
  - Inventory Valuation
- **Concurrent Bulk Price Check (Virtual Threads)**: Queries simulated wholesale suppliers concurrently using `Executors.newVirtualThreadPerTaskExecutor()` and flags products whose price differs by more than 10% from the best quote.
- **Immutable Audit Trail**: Every state change writes an `audit_logs` record (`actor`, `action`, `entity_type`, `entity_id`, `details`, `occurred_at` UTC `Instant`) inside the same transaction.

---

## Architecture Diagram

```mermaid
flowchart TB
    User["Staff Operator (Console STDIN/STDOUT)"] --> App["app layer (Main, ConsoleApp, InputReader)"]
    App --> Service["service layer (Customer, Product, Order, Payment, StockReceipt, PriceCheck, Audit)"]
    App --> Report["report layer (ReportService - Java Streams)"]
    App --> IO["io layer (StockCsvParser, ReportCsvExporter)"]

    Service --> TxMgr["dao.TransactionManager (JdbcTransactionManager)"]
    Service --> DAO["dao interfaces (CustomerDao, ProductDao, OrderDao, PaymentDao, StockReceiptDao, AuditLogDao)"]
    Report --> DAO
    IO --> Model["model layer (records, OrderStatus enum, sealed PaymentMethod)"]
    Service --> Model
    Service --> Ex["exception layer (NotFound, OutOfStock, InvalidStatusTransition, ConcurrentUpdate, DuplicateEntity, Validation)"]
    DAO --> JDBC["dao.jdbc (PreparedStatement DAOs + SqlExceptionTranslator)"]
    TxMgr --> JDBC
    Config["config layer (AppConfig, DataSourceFactory)"] --> Pool["Single HikariCP DataSource"]
    JDBC --> Pool
    Pool --> MySQL[("MySQL 8.4+ (least-privilege role: oms_app)")]
```

---

## Database Schema Diagram

```mermaid
erDiagram
    customers ||--o{ orders : places
    orders ||--|{ order_lines : contains
    products ||--o{ order_lines : referenced_by
    orders ||--o{ payments : settled_by
    stock_receipts ||--|{ stock_receipt_lines : contains
    products ||--o{ stock_receipt_lines : restocked_by

    customers {
        BIGINT id PK
        VARCHAR name
        VARCHAR email UK
        VARCHAR phone
        BOOLEAN active
        DATETIME6 created_at
        DATETIME6 updated_at
    }
    products {
        BIGINT id PK
        VARCHAR sku UK
        VARCHAR name
        VARCHAR category
        DECIMAL price
        INT stock_qty
        INT reorder_level
        BIGINT version
        DATETIME6 created_at
        DATETIME6 updated_at
    }
    orders {
        BIGINT id PK
        BIGINT customer_id FK
        VARCHAR status
        DECIMAL total_amount
        DATETIME6 created_at
        DATETIME6 updated_at
    }
    order_lines {
        BIGINT id PK
        BIGINT order_id FK
        BIGINT product_id FK
        INT quantity
        DECIMAL unit_price
        DECIMAL line_total
    }
    payments {
        BIGINT id PK
        BIGINT order_id FK
        VARCHAR payment_type
        DECIMAL amount
        VARCHAR reference_code
        VARCHAR details
        DATETIME6 paid_at
    }
    stock_receipts {
        BIGINT id PK
        VARCHAR source_file
        INT applied_lines
        INT rejected_lines
        VARCHAR received_by
        DATETIME6 received_at
    }
    stock_receipt_lines {
        BIGINT id PK
        BIGINT receipt_id FK
        BIGINT product_id FK
        INT quantity
        VARCHAR reference
    }
    audit_logs {
        BIGINT id PK
        VARCHAR actor
        VARCHAR action
        VARCHAR entity_type
        VARCHAR entity_id
        VARCHAR details
        DATETIME6 occurred_at
    }
```

---

## Prerequisites

- **Java 21+** (`JAVA_HOME` pointing to JDK 21)
- **Docker** (for `docker-compose.yml` local MySQL and Testcontainers integration tests)
- **Maven Wrapper** (`./mvnw` / `.\mvnw.cmd` included — no global Maven install required)

---

## Quick Start

### 1. Start MySQL with Docker Compose

Docker Compose initializes the database schema ([`db/schema.sql`](db/schema.sql)), creates the least-privilege `oms_app` role ([`db/privileges.sql`](db/privileges.sql)), and loads the seed dataset ([`db/seed.sql`](db/seed.sql)):

```bash
docker compose up -d
```

### 2. Configure Environment Variables

Copy `.env.example` to `.env` (already excluded from Git via `.gitignore`) or export variables in your shell:

```bash
cp .env.example .env
```

| Variable | Description | Default / Example |
|---|---|---|
| `OMS_DB_URL` | JDBC connection string | `jdbc:mysql://localhost:3306/wholesale_oms?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC` |
| `OMS_DB_USER` | Least-privilege application DB user (required) | `oms_app` |
| `OMS_DB_PASSWORD` | Application DB password | `oms_app_secret` |
| `OMS_DB_POOL_SIZE` | HikariCP max pool size (`1..100`) | `10` |
| `OMS_ACTOR` | Staff operator name recorded in `audit_logs` | `staff-operator` |
| `OMS_TEST_DB_URL` | Optional external test DB JDBC URL (skips Testcontainers) | *(unset -> uses Testcontainers)* |
| `OMS_TEST_DB_USER` | Optional test DB user | *(unset)* |
| `OMS_TEST_DB_PASSWORD` | Optional test DB password | *(unset)* |

### 3. Build, Test, and Package

Run the full lifecycle (unit tests, integration & concurrency tests, JaCoCo coverage check >= 70% on `com.wholesale.oms.service`, and shaded executable JAR):

```bash
# Linux / macOS
./mvnw clean verify

# Windows PowerShell
.\mvnw.cmd clean verify
```

### 4. Run the Executable JAR

```bash
java -jar target/wholesale-oms-1.0.0.jar
```

Application logs (including full stack traces and SQL diagnostics) are written to `logs/wholesale-oms.log`; console output displays only friendly messages.

---

## Example Sessions

### Inventory Valuation, Virtual-Thread Price Check & CSV Stock Import

```text
============================================================
        WHOLESALE ORDER MANAGEMENT SYSTEM (OMS v1.0)        
============================================================

--- Main Menu (Operator: demo-manager) ---
  1. Customers (create / update / deactivate / search / list)
  2. Products & Inventory (create / adjust price / low stock)
  3. Orders (place / view / list / cancel / ship)
  4. Payments (record Cash, Card, UPI / view order payments)
  5. Stock Receipts (import CSV / recent receipts)
  6. Reports & CSV Export
  7. Bulk Supplier Price Check (virtual threads)
  8. Audit Log
  9. Switch Operator Name
  0. Exit
Select option [0-9]: 2

--- Product & Inventory Management ---
  1. Create Product
  2. Adjust Product Price (optimistic locking)
  3. List All Products
  4. List Low-Stock Products
  0. Back
Choose [0-4]: 4
ID    SKU           NAME                         CATEGORY      PRICE     STOCK   REORDER  VER
7     SKU-PKG-002   Kraft Paper Tape Roll 24...  Packaging     18.00     5       10       0
4     SKU-PAN-002   Basmati Rice 10kg            Pantry        20.00     8       10       0
2     SKU-BEV-002   Organic Green Tea 500g       Beverages     16.00     12      20       0

Select option [0-9]: 7
Fetching concurrent supplier quotes via virtual threads...
Completed in 69 ms. Products differing > 10% from best quote:
SKU            PRODUCT                      OUR PRICE  BEST QUOTE   DIFF %     BEST SUPPLIER
SKU-PAN-001    Extra Virgin Olive Oil 5L    45.00      36.00        25.00%     PrimeSource Trading
SKU-BEV-003    Sparkling Mineral Water ...  14.00      11.20        25.00%     Apex Global Supply
...

Select option [0-9]: 5
Choose [0-2]: 1
Path to stock CSV (e.g. data/sample-stock-receipt.csv): data/sample-stock-receipt.csv
Stock import #1 complete:
  Total data lines : 5
  Applied lines    : 3 (+75 units)
  Rejected lines   : 2
  Rejections:
    Line 6 [SKU-BEV-001,-5,PO-2026-105] -> Quantity must be positive
    Line 5 [SKU-INVALID-999,10,PO-2026-104] -> Unknown product SKU: SKU-INVALID-999
```

---

## Security Practices

- **Parameterized SQL**: Every query and mutation uses `PreparedStatement` with bound `?` parameters — zero string-concatenated SQL.
- **Least-Privilege Database Role**: [`db/privileges.sql`](db/privileges.sql) grants `oms_app` only `SELECT, INSERT, UPDATE, DELETE` on operational tables and `SELECT, INSERT` on `audit_logs` (no `DROP`, `CREATE`, `ALTER`, or `SUPER`).
- **Secret Hygiene**: Credentials are supplied via environment variables (`OMS_DB_*`), redacted in `AppConfig.toString()`, never logged, and `.env` is excluded in [`.gitignore`](.gitignore).
- **Safe User Errors**: Domain exceptions display concise, non-technical messages at the console while full diagnostic details go to `logs/wholesale-oms.log`.

---

## Testing & Coverage

See [docs/test-coverage-report.md](docs/test-coverage-report.md) for full unit, integration, concurrency, and JaCoCo coverage results.
