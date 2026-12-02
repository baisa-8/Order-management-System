# Test & Coverage Report

## Summary

- **Build command**: `.\mvnw.cmd clean verify`
- **Unit Tests (Surefire)**: **35 passed, 0 failed, 0 skipped**
- **Integration & Concurrency Tests (Failsafe against MySQL 9.7.2)**: **6 passed, 0 failed, 0 skipped**
- **JaCoCo Quality Gate (`com.wholesale.oms.service` line coverage >= 70%)**: **PASSED (93.2% covered: 341 / 366 lines)**

---

## Unit Test Suites (`mvn test`)

| Test Class | Tests | Focus |
|---|---:|---|
| `AppConfigAndConsoleTest` | 2 | Env loading, password redaction, malformed console input resilience |
| `StockCsvParserTest` | 14 | `@ParameterizedTest` valid/quoted/malformed/overflow CSV rows |
| `ReportServiceAndExporterTest` | 1 | Stream-based report math + atomic CSV exports |
| `CustomerServiceTest` | 4 | Normalization, unique email check, update, deactivate, search, audit |
| `ProductServiceTest` | 4 | SKU normalization, optimistic locking (`version`), low-stock, validations |
| `OrderServiceTest` | 5 | Multi-line orders, rollback on stock shortage, `NEW` cancel restore, state machine |
| `PaymentServiceTest` | 3 | Sealed `CashPayment`/`CardPayment`/`UpiPayment`, partial & full settlement |
| `PriceCheckServiceTest` | 1 | Virtual-thread execution (`Thread.isVirtual()`), >10% threshold filter |
| `StockReceiptServiceTest` | 1 | Atomic CSV receipt application + rejection reporting |

---

## Integration & Concurrency Suites (`mvn verify`)

| Test Class | Tests | Focus |
|---|---:|---|
| `ConcurrencyIT` | 2 | 16 concurrent threads racing for last 5 units (stock ends at 0, never negative); 10 concurrent price edits with same version (1 wins, 9 throw `ConcurrentUpdateException`) |
| `JdbcDaoIntegrationIT` | 3 | All 6 JDBC DAOs, unique email/SKU constraint translation, multi-line rollback leaving 0 orphaned rows, sealed payment round-trip, atomic stock import |
| `SeedDataReportIT` | 1 | Verifies all 4 stream reports and low-stock query against [`db/seed.sql`](../db/seed.sql) match hand-calculated totals (`980.00` / `790.00` / `260.00`, total `2030.00`; inventory `5982.00`) |

---

## JaCoCo Line Coverage by Package (Unit Suite)

Measured from `target/site/jacoco/jacoco.csv`:

| Package | Lines Covered | Total Lines | Line Coverage |
|---|---:|---:|---:|
| `com.wholesale.oms.service` | 341 | 366 | **93.2%** |
| `com.wholesale.oms.report` | 85 | 86 | **98.8%** |
| `com.wholesale.oms.io` | 145 | 157 | **92.4%** |
| `com.wholesale.oms.model` | 49 | 56 | **87.5%** |

HTML report generated at `target/site/jacoco/index.html` during `clean verify`.
