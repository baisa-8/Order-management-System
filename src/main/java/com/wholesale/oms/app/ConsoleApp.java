package com.wholesale.oms.app;

import com.wholesale.oms.exception.OmsException;
import com.wholesale.oms.io.ReportCsvExporter;
import com.wholesale.oms.model.AuditLogEntry;
import com.wholesale.oms.model.CardPayment;
import com.wholesale.oms.model.CashPayment;
import com.wholesale.oms.model.Customer;
import com.wholesale.oms.model.Order;
import com.wholesale.oms.model.OrderLine;
import com.wholesale.oms.model.OrderLineRequest;
import com.wholesale.oms.model.Payment;
import com.wholesale.oms.model.PaymentMethod;
import com.wholesale.oms.model.PriceCheckDiscrepancy;
import com.wholesale.oms.model.Product;
import com.wholesale.oms.model.StockImportRejection;
import com.wholesale.oms.model.StockImportReport;
import com.wholesale.oms.model.StockReceipt;
import com.wholesale.oms.model.UpiPayment;
import com.wholesale.oms.report.ReportService;
import com.wholesale.oms.report.ReportService.CategorySalesShare;
import com.wholesale.oms.report.ReportService.CustomerSpend;
import com.wholesale.oms.report.ReportService.InventoryValuationReport;
import com.wholesale.oms.report.ReportService.InventoryValuationRow;
import com.wholesale.oms.report.ReportService.MonthlyRevenue;
import com.wholesale.oms.service.AuditService;
import com.wholesale.oms.service.CustomerService;
import com.wholesale.oms.service.OrderService;
import com.wholesale.oms.service.PaymentService;
import com.wholesale.oms.service.PriceCheckService;
import com.wholesale.oms.service.ProductService;
import com.wholesale.oms.service.StockReceiptService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Menu-driven console interface for the Wholesale Order Management System.
 */
public class ConsoleApp {

    private static final Logger log = LoggerFactory.getLogger(ConsoleApp.class);

    private final CustomerService customerService;
    private final ProductService productService;
    private final OrderService orderService;
    private final PaymentService paymentService;
    private final StockReceiptService stockReceiptService;
    private final ReportService reportService;
    private final PriceCheckService priceCheckService;
    private final AuditService auditService;
    private final ReportCsvExporter csvExporter;
    private final InputReader reader;
    private final PrintWriter out;

    private String currentActor;

    public ConsoleApp(
            CustomerService customerService,
            ProductService productService,
            OrderService orderService,
            PaymentService paymentService,
            StockReceiptService stockReceiptService,
            ReportService reportService,
            PriceCheckService priceCheckService,
            AuditService auditService,
            ReportCsvExporter csvExporter,
            BufferedReader in,
            PrintWriter out,
            String initialActor
    ) {
        this.customerService = customerService;
        this.productService = productService;
        this.orderService = orderService;
        this.paymentService = paymentService;
        this.stockReceiptService = stockReceiptService;
        this.reportService = reportService;
        this.priceCheckService = priceCheckService;
        this.auditService = auditService;
        this.csvExporter = csvExporter;
        this.out = out;
        this.reader = new InputReader(in, out);
        this.currentActor = initialActor;
    }

    public void run() {
        printBanner();
        boolean running = true;
        while (running) {
            printMainMenu();
            Optional<Integer> choice = reader.readInt("Select option [0-9]: ", 0, 9);
            if (choice.isEmpty()) {
                out.println("\nInput stream closed. Exiting Wholesale OMS.");
                break;
            }
            try {
                switch (choice.get()) {
                    case 1 -> handleCustomersMenu();
                    case 2 -> handleProductsMenu();
                    case 3 -> handleOrdersMenu();
                    case 4 -> handlePaymentsMenu();
                    case 5 -> handleStockMenu();
                    case 6 -> handleReportsMenu();
                    case 7 -> handleBulkPriceCheck();
                    case 8 -> handleAuditLogs();
                    case 9 -> handleSwitchActor();
                    case 0 -> running = false;
                    default -> out.println("Unknown option.");
                }
            } catch (OmsException ex) {
                out.println("[!] " + ex.getMessage());
                log.warn("Business rule error handled cleanly: {}", ex.getMessage());
            } catch (Exception ex) {
                out.println("[!] An unexpected error occurred. Details have been recorded in the application log.");
                log.error("Unhandled error in console menu", ex);
            }
        }
        out.println("Goodbye!");
        out.flush();
    }

    private void printBanner() {
        out.println("============================================================");
        out.println("        WHOLESALE ORDER MANAGEMENT SYSTEM (OMS v1.0)        ");
        out.println("============================================================");
    }

    private void printMainMenu() {
        out.println();
        out.println("--- Main Menu (Operator: " + currentActor + ") ---");
        out.println("  1. Customers (create / update / deactivate / search / list)");
        out.println("  2. Products & Inventory (create / adjust price / low stock)");
        out.println("  3. Orders (place / view / list / cancel / ship)");
        out.println("  4. Payments (record Cash, Card, UPI / view order payments)");
        out.println("  5. Stock Receipts (import CSV / recent receipts)");
        out.println("  6. Reports & CSV Export");
        out.println("  7. Bulk Supplier Price Check (virtual threads)");
        out.println("  8. Audit Log");
        out.println("  9. Switch Operator Name");
        out.println("  0. Exit");
    }

    private void handleCustomersMenu() {
        out.println("\n--- Customer Management ---");
        out.println("  1. Create Customer");
        out.println("  2. Update Customer");
        out.println("  3. Deactivate Customer");
        out.println("  4. Search Customers (name/email)");
        out.println("  5. List All Customers");
        out.println("  0. Back");
        Optional<Integer> opt = reader.readInt("Choose [0-5]: ", 0, 5);
        if (opt.isEmpty() || opt.get() == 0) {
            return;
        }
        switch (opt.get()) {
            case 1 -> {
                Optional<String> name = reader.readRequiredString("Name: ");
                Optional<String> email = reader.readRequiredString("Email: ");
                Optional<String> phone = reader.readOptionalString("Phone (optional): ");
                if (name.isEmpty() || email.isEmpty() || phone.isEmpty()) return;
                Customer created = customerService.createCustomer(name.get(), email.get(), phone.get(), currentActor);
                out.println("Created customer #" + created.id() + ": " + created.name() + " <" + created.email() + ">");
            }
            case 2 -> {
                Optional<Long> id = reader.readLong("Customer ID to update: ", 1);
                if (id.isEmpty()) return;
                Customer existing = customerService.getCustomer(id.get());
                out.println("Current: " + existing.name() + " | " + existing.email() + " | "
                        + (existing.phone() == null ? "-" : existing.phone()));
                Optional<String> name = reader.readRequiredString("New Name: ");
                Optional<String> email = reader.readRequiredString("New Email: ");
                Optional<String> phone = reader.readOptionalString("New Phone (optional): ");
                if (name.isEmpty() || email.isEmpty() || phone.isEmpty()) return;
                Customer updated = customerService.updateCustomer(id.get(), name.get(), email.get(), phone.get(), currentActor);
                out.println("Updated customer #" + updated.id() + ": " + updated.name());
            }
            case 3 -> {
                Optional<Long> id = reader.readLong("Customer ID to deactivate: ", 1);
                if (id.isEmpty()) return;
                Customer deactivated = customerService.deactivateCustomer(id.get(), currentActor);
                out.println("Deactivated customer #" + deactivated.id() + " (" + deactivated.name() + ").");
            }
            case 4 -> {
                Optional<String> q = reader.readRequiredString("Search name or email: ");
                if (q.isEmpty()) return;
                printCustomers(customerService.searchCustomers(q.get()));
            }
            case 5 -> printCustomers(customerService.listCustomers());
        }
    }

    private void handleProductsMenu() {
        out.println("\n--- Product & Inventory Management ---");
        out.println("  1. Create Product");
        out.println("  2. Adjust Product Price (optimistic locking)");
        out.println("  3. List All Products");
        out.println("  4. List Low-Stock Products");
        out.println("  0. Back");
        Optional<Integer> opt = reader.readInt("Choose [0-4]: ", 0, 4);
        if (opt.isEmpty() || opt.get() == 0) {
            return;
        }
        switch (opt.get()) {
            case 1 -> {
                Optional<String> sku = reader.readRequiredString("SKU (e.g. SKU-BEV-010): ");
                Optional<String> name = reader.readRequiredString("Name: ");
                Optional<String> category = reader.readRequiredString("Category: ");
                Optional<BigDecimal> price = reader.readMoney("Unit Price: ", true);
                Optional<Integer> stock = reader.readInt("Initial Stock Quantity: ", 0, 1_000_000);
                Optional<Integer> reorder = reader.readInt("Reorder Level: ", 0, 1_000_000);
                if (sku.isEmpty() || name.isEmpty() || category.isEmpty()
                        || price.isEmpty() || stock.isEmpty() || reorder.isEmpty()) return;
                Product p = productService.createProduct(
                        sku.get(), name.get(), category.get(), price.get(), stock.get(), reorder.get(), currentActor);
                out.println("Created product #" + p.id() + " [" + p.sku() + "] " + p.name() + " @ " + p.price());
            }
            case 2 -> {
                Optional<Long> id = reader.readLong("Product ID: ", 1);
                if (id.isEmpty()) return;
                Product current = productService.getById(id.get());
                out.println("Current: [" + current.sku() + "] " + current.name()
                        + " | Price=" + current.price() + " | Version=" + current.version());
                Optional<BigDecimal> newPrice = reader.readMoney("New Price: ", true);
                if (newPrice.isEmpty()) return;
                Product updated = productService.adjustPrice(current.id(), newPrice.get(), current.version(), currentActor);
                out.println("Updated price to " + updated.price() + " (new version=" + updated.version() + ").");
            }
            case 3 -> printProducts(productService.listAll());
            case 4 -> printProducts(productService.listLowStock());
        }
    }

    private void handleOrdersMenu() {
        out.println("\n--- Order Management ---");
        out.println("  1. Place New Order");
        out.println("  2. View Order Details");
        out.println("  3. List All Orders");
        out.println("  4. Cancel NEW Order");
        out.println("  5. Ship PAID Order");
        out.println("  0. Back");
        Optional<Integer> opt = reader.readInt("Choose [0-5]: ", 0, 5);
        if (opt.isEmpty() || opt.get() == 0) {
            return;
        }
        switch (opt.get()) {
            case 1 -> placeOrderInteractive();
            case 2 -> {
                Optional<Long> id = reader.readLong("Order ID: ", 1);
                if (id.isEmpty()) return;
                printOrderDetails(orderService.getOrder(id.get()));
            }
            case 3 -> printOrders(orderService.listOrders());
            case 4 -> {
                Optional<Long> id = reader.readLong("Order ID to cancel: ", 1);
                if (id.isEmpty()) return;
                Order cancelled = orderService.cancelOrder(id.get(), currentActor);
                out.println("Order #" + cancelled.id() + " cancelled and stock restored.");
            }
            case 5 -> {
                Optional<Long> id = reader.readLong("Order ID to ship: ", 1);
                if (id.isEmpty()) return;
                Order shipped = orderService.shipOrder(id.get(), currentActor);
                out.println("Order #" + shipped.id() + " marked as SHIPPED.");
            }
        }
    }

    private void placeOrderInteractive() {
        Optional<Long> customerId = reader.readLong("Customer ID: ", 1);
        if (customerId.isEmpty()) return;

        List<OrderLineRequest> lines = new ArrayList<>();
        boolean adding = true;
        while (adding) {
            Optional<Long> productId = reader.readLong("Product ID: ", 1);
            Optional<Integer> qty = reader.readInt("Quantity: ", 1, 100_000);
            if (productId.isEmpty() || qty.isEmpty()) return;
            lines.add(new OrderLineRequest(productId.get(), qty.get()));
            adding = reader.readYesNo("Add another product line?");
        }
        Order order = orderService.placeOrder(customerId.get(), lines, currentActor);
        out.println("Order #" + order.id() + " placed successfully!");
        printOrderDetails(order);
    }

    private void handlePaymentsMenu() {
        out.println("\n--- Payment Management ---");
        out.println("  1. Record Payment (Cash / Card / UPI)");
        out.println("  2. View Payments for Order");
        out.println("  0. Back");
        Optional<Integer> opt = reader.readInt("Choose [0-2]: ", 0, 2);
        if (opt.isEmpty() || opt.get() == 0) {
            return;
        }
        switch (opt.get()) {
            case 1 -> {
                Optional<Long> orderId = reader.readLong("Order ID: ", 1);
                if (orderId.isEmpty()) return;
                Order order = orderService.getOrder(orderId.get());
                BigDecimal remaining = paymentService.getRemainingBalance(order.id());
                out.println("Order #" + order.id() + " | Status=" + order.status()
                        + " | Total=" + order.totalAmount() + " | Remaining=" + remaining);

                out.println("  Method: 1=CASH, 2=CARD, 3=UPI");
                Optional<Integer> typeOpt = reader.readInt("Payment Method [1-3]: ", 1, 3);
                Optional<BigDecimal> amount = reader.readMoney("Payment Amount: ", false);
                if (typeOpt.isEmpty() || amount.isEmpty()) return;

                PaymentMethod method = switch (typeOpt.get()) {
                    case 1 -> {
                        Optional<String> rcpt = reader.readRequiredString("Cash Receipt Number: ");
                        Optional<BigDecimal> tendered = reader.readMoney("Cash Tendered Amount: ", false);
                        if (rcpt.isEmpty() || tendered.isEmpty()) yield null;
                        yield new CashPayment(rcpt.get(), tendered.get());
                    }
                    case 2 -> {
                        Optional<String> brand = reader.readRequiredString("Card Brand (e.g. VISA, MASTERCARD): ");
                        Optional<String> last4 = reader.readRequiredString("Last 4 Digits: ");
                        Optional<String> auth = reader.readRequiredString("Authorization Code: ");
                        if (brand.isEmpty() || last4.isEmpty() || auth.isEmpty()) yield null;
                        yield new CardPayment(brand.get(), last4.get(), auth.get());
                    }
                    case 3 -> {
                        Optional<String> upiId = reader.readRequiredString("UPI ID (e.g. buyer@okaxis): ");
                        Optional<String> txRef = reader.readRequiredString("UPI Transaction Ref: ");
                        if (upiId.isEmpty() || txRef.isEmpty()) yield null;
                        yield new UpiPayment(upiId.get(), txRef.get());
                    }
                    default -> null;
                };
                if (method == null) return;

                Payment saved = paymentService.recordPayment(order.id(), method, amount.get(), currentActor);
                Order updated = orderService.getOrder(order.id());
                out.println("Recorded payment #" + saved.id() + " (" + saved.method().type() + ": "
                        + saved.amount() + "). Order status is now " + updated.status() + ".");
            }
            case 2 -> {
                Optional<Long> orderId = reader.readLong("Order ID: ", 1);
                if (orderId.isEmpty()) return;
                List<Payment> payments = paymentService.listPaymentsForOrder(orderId.get());
                if (payments.isEmpty()) {
                    out.println("No payments recorded for order #" + orderId.get() + ".");
                } else {
                    out.printf("%-6s %-8s %-12s %-28s %-28s%n", "ID", "TYPE", "AMOUNT", "SUMMARY", "PAID AT");
                    for (Payment p : payments) {
                        out.printf("%-6d %-8s %-12s %-28s %-28s%n",
                                p.id(), p.method().type(), p.amount(), p.method().summary(), p.paidAt());
                    }
                }
            }
        }
    }

    private void handleStockMenu() throws IOException {
        out.println("\n--- Stock Receipts ---");
        out.println("  1. Import Stock CSV");
        out.println("  2. View Recent Stock Receipts");
        out.println("  0. Back");
        Optional<Integer> opt = reader.readInt("Choose [0-2]: ", 0, 2);
        if (opt.isEmpty() || opt.get() == 0) {
            return;
        }
        switch (opt.get()) {
            case 1 -> {
                Optional<String> pathStr = reader.readRequiredString("Path to stock CSV (e.g. data/sample-stock-receipt.csv): ");
                if (pathStr.isEmpty()) return;
                StockImportReport report = stockReceiptService.importFromCsv(Path.of(pathStr.get()), currentActor);
                out.println("Stock import #" + report.receiptId() + " complete:");
                out.println("  Total data lines : " + report.totalDataLines());
                out.println("  Applied lines    : " + report.appliedCount() + " (+" + report.totalUnitsAdded() + " units)");
                out.println("  Rejected lines   : " + report.rejections().size());
                if (!report.rejections().isEmpty()) {
                    out.println("  Rejections:");
                    for (StockImportRejection rej : report.rejections()) {
                        out.println("    Line " + rej.lineNumber() + " [" + rej.rawLine() + "] -> " + rej.reason());
                    }
                    if (reader.readYesNo("Export rejection report to CSV?")) {
                        Optional<String> outPath = reader.readRequiredString("Export path (e.g. exports/rejections.csv): ");
                        if (outPath.isPresent()) {
                            Path written = csvExporter.exportStockRejections(Path.of(outPath.get()), report.rejections());
                            out.println("Rejection report exported atomically to " + written);
                        }
                    }
                }
            }
            case 2 -> {
                List<StockReceipt> receipts = stockReceiptService.listRecentReceipts(10);
                if (receipts.isEmpty()) {
                    out.println("No stock receipts recorded yet.");
                } else {
                    out.printf("%-6s %-26s %-8s %-9s %-18s %-28s%n",
                            "ID", "FILE", "APPLIED", "REJECTED", "RECEIVED BY", "RECEIVED AT");
                    for (StockReceipt r : receipts) {
                        out.printf("%-6d %-26s %-8d %-9d %-18s %-28s%n",
                                r.id(), truncate(r.sourceFile(), 25), r.appliedLines(), r.rejectedLines(),
                                truncate(r.receivedBy(), 17), r.receivedAt());
                    }
                }
            }
        }
    }

    private void handleReportsMenu() throws IOException {
        out.println("\n--- Reports & CSV Export ---");
        out.println("  1. Revenue by Month");
        out.println("  2. Top 10 Customers");
        out.println("  3. Category Sales Share");
        out.println("  4. Inventory Valuation");
        out.println("  0. Back");
        Optional<Integer> opt = reader.readInt("Choose [0-4]: ", 0, 4);
        if (opt.isEmpty() || opt.get() == 0) {
            return;
        }
        switch (opt.get()) {
            case 1 -> {
                List<MonthlyRevenue> rows = reportService.revenueByMonth();
                out.println("\n[Revenue by Month (PAID & SHIPPED orders)]");
                out.printf("%-12s %-12s %-14s%n", "MONTH", "ORDERS", "REVENUE");
                for (MonthlyRevenue r : rows) {
                    out.printf("%-12s %-12d %-14s%n", r.month(), r.orderCount(), r.totalRevenue());
                }
                if (reader.readYesNo("Export to CSV?")) {
                    Optional<String> path = reader.readRequiredString("CSV output path (e.g. exports/revenue-by-month.csv): ");
                    if (path.isPresent()) {
                        out.println("Exported to " + csvExporter.exportMonthlyRevenue(Path.of(path.get()), rows));
                    }
                }
            }
            case 2 -> {
                List<CustomerSpend> rows = reportService.topCustomers(10);
                out.println("\n[Top 10 Customers]");
                out.printf("%-6s %-28s %-10s %-14s%n", "ID", "CUSTOMER", "ORDERS", "TOTAL SPEND");
                for (CustomerSpend c : rows) {
                    out.printf("%-6d %-28s %-10d %-14s%n",
                            c.customerId(), truncate(c.customerName(), 27), c.orderCount(), c.totalSpend());
                }
                if (reader.readYesNo("Export to CSV?")) {
                    Optional<String> path = reader.readRequiredString("CSV output path (e.g. exports/top-customers.csv): ");
                    if (path.isPresent()) {
                        out.println("Exported to " + csvExporter.exportTopCustomers(Path.of(path.get()), rows));
                    }
                }
            }
            case 3 -> {
                List<CategorySalesShare> rows = reportService.categorySalesShare();
                out.println("\n[Category Sales Share]");
                out.printf("%-20s %-12s %-14s %-10s%n", "CATEGORY", "UNITS SOLD", "REVENUE", "SHARE %");
                for (CategorySalesShare c : rows) {
                    out.printf("%-20s %-12d %-14s %-10s%n",
                            truncate(c.category(), 19), c.unitsSold(), c.revenue(), c.sharePercent() + "%");
                }
                if (reader.readYesNo("Export to CSV?")) {
                    Optional<String> path = reader.readRequiredString("CSV output path (e.g. exports/category-share.csv): ");
                    if (path.isPresent()) {
                        out.println("Exported to " + csvExporter.exportCategoryShare(Path.of(path.get()), rows));
                    }
                }
            }
            case 4 -> {
                InventoryValuationReport report = reportService.inventoryValuation();
                out.println("\n[Inventory Valuation]");
                out.printf("%-14s %-30s %-14s %-8s %-10s %-12s %-8s%n",
                        "SKU", "NAME", "CATEGORY", "STOCK", "PRICE", "VALUE", "LOW?");
                for (InventoryValuationRow r : report.rows()) {
                    out.printf("%-14s %-30s %-14s %-8d %-10s %-12s %-8s%n",
                            r.sku(), truncate(r.name(), 29), truncate(r.category(), 13),
                            r.stockQty(), r.unitPrice(), r.totalValue(), r.lowStock() ? "YES" : "no");
                }
                out.println("Total Units: " + report.totalUnits()
                        + " | Total Valuation: " + report.totalValuation()
                        + " | Low-Stock SKUs: " + report.lowStockCount());
                if (reader.readYesNo("Export to CSV?")) {
                    Optional<String> path = reader.readRequiredString("CSV output path (e.g. exports/inventory-valuation.csv): ");
                    if (path.isPresent()) {
                        out.println("Exported to " + csvExporter.exportInventoryValuation(Path.of(path.get()), report));
                    }
                }
            }
        }
    }

    private void handleBulkPriceCheck() {
        out.println("\nFetching concurrent supplier quotes via virtual threads...");
        long startNanos = System.nanoTime();
        List<PriceCheckDiscrepancy> discrepancies = priceCheckService.checkPriceDiscrepancies();
        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;

        out.println("Completed in " + elapsedMs + " ms. Products differing > 10% from best quote:");
        if (discrepancies.isEmpty()) {
            out.println("  All catalog prices are within 10% of the best supplier quotes.");
            return;
        }
        out.printf("%-14s %-28s %-10s %-12s %-10s %-24s%n",
                "SKU", "PRODUCT", "OUR PRICE", "BEST QUOTE", "DIFF %", "BEST SUPPLIER");
        for (PriceCheckDiscrepancy d : discrepancies) {
            out.printf("%-14s %-28s %-10s %-12s %-10s %-24s%n",
                    d.product().sku(),
                    truncate(d.product().name(), 27),
                    d.product().price(),
                    d.bestQuote(),
                    d.percentDiff() + "%",
                    truncate(d.bestSupplier(), 23));
        }
    }

    private void handleAuditLogs() {
        List<AuditLogEntry> entries = auditService.listRecent(25);
        out.println("\n[Recent Audit Logs]");
        if (entries.isEmpty()) {
            out.println("  No audit entries found.");
            return;
        }
        out.printf("%-6s %-18s %-24s %-15s %-8s %-36s %-26s%n",
                "ID", "ACTOR", "ACTION", "ENTITY", "ENT_ID", "DETAILS", "OCCURRED AT");
        for (AuditLogEntry e : entries) {
            out.printf("%-6d %-18s %-24s %-15s %-8s %-36s %-26s%n",
                    e.id(), truncate(e.actor(), 17), truncate(e.action(), 23),
                    e.entityType(), e.entityId(), truncate(e.details(), 35), e.occurredAt());
        }
    }

    private void handleSwitchActor() {
        Optional<String> next = reader.readRequiredString("Enter operator name: ");
        if (next.isPresent()) {
            currentActor = next.get().length() > 80 ? next.get().substring(0, 80) : next.get();
            out.println("Active operator set to: " + currentActor);
        }
    }

    private void printCustomers(List<Customer> customers) {
        if (customers.isEmpty()) {
            out.println("No customers found.");
            return;
        }
        out.printf("%-5s %-24s %-28s %-16s %-8s%n", "ID", "NAME", "EMAIL", "PHONE", "ACTIVE");
        for (Customer c : customers) {
            out.printf("%-5d %-24s %-28s %-16s %-8s%n",
                    c.id(), truncate(c.name(), 23), truncate(c.email(), 27),
                    c.phone() == null ? "-" : truncate(c.phone(), 15), c.active() ? "YES" : "NO");
        }
    }

    private void printProducts(List<Product> products) {
        if (products.isEmpty()) {
            out.println("No products found.");
            return;
        }
        out.printf("%-5s %-13s %-28s %-13s %-9s %-7s %-8s %-5s%n",
                "ID", "SKU", "NAME", "CATEGORY", "PRICE", "STOCK", "REORDER", "VER");
        for (Product p : products) {
            out.printf("%-5d %-13s %-28s %-13s %-9s %-7d %-8d %-5d%n",
                    p.id(), p.sku(), truncate(p.name(), 27), truncate(p.category(), 12),
                    p.price(), p.stockQty(), p.reorderLevel(), p.version());
        }
    }

    private void printOrders(List<Order> orders) {
        if (orders.isEmpty()) {
            out.println("No orders found.");
            return;
        }
        out.printf("%-6s %-24s %-11s %-12s %-7s %-26s%n",
                "ID", "CUSTOMER", "STATUS", "TOTAL", "LINES", "CREATED AT");
        for (Order o : orders) {
            out.printf("%-6d %-24s %-11s %-12s %-7d %-26s%n",
                    o.id(), truncate(o.customerName(), 23), o.status(), o.totalAmount(),
                    o.lines().size(), o.createdAt());
        }
    }

    private void printOrderDetails(Order order) {
        out.println("Order #" + order.id() + " | Customer: " + order.customerName()
                + " (#" + order.customerId() + ") | Status: " + order.status()
                + " | Total: " + order.totalAmount() + " | Created: " + order.createdAt());
        out.printf("  %-13s %-28s %-8s %-10s %-12s%n", "SKU", "PRODUCT", "QTY", "UNIT", "LINE TOTAL");
        for (OrderLine line : order.lines()) {
            out.printf("  %-13s %-28s %-8d %-10s %-12s%n",
                    line.sku(), truncate(line.productName(), 27),
                    line.quantity(), line.unitPrice(), line.lineTotal());
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }
}
