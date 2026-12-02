package com.wholesale.oms.report;

import com.wholesale.oms.dao.OrderDao;
import com.wholesale.oms.dao.ProductDao;
import com.wholesale.oms.model.Order;
import com.wholesale.oms.model.OrderLine;
import com.wholesale.oms.model.OrderStatus;
import com.wholesale.oms.model.Product;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Stream-based analytical reporting over wholesale orders and inventory.
 * Revenue, customer spend, and category share aggregate settled orders (PAID and SHIPPED).
 */
public class ReportService {

    public record MonthlyRevenue(YearMonth month, long orderCount, BigDecimal totalRevenue) {
    }

    public record CustomerSpend(long customerId, String customerName, long orderCount, BigDecimal totalSpend) {
    }

    public record CategorySalesShare(String category, int unitsSold, BigDecimal revenue, BigDecimal sharePercent) {
    }

    public record InventoryValuationRow(
            String sku,
            String name,
            String category,
            int stockQty,
            int reorderLevel,
            BigDecimal unitPrice,
            BigDecimal totalValue,
            boolean lowStock
    ) {
    }

    public record InventoryValuationReport(
            List<InventoryValuationRow> rows,
            int totalUnits,
            BigDecimal totalValuation,
            long lowStockCount
    ) {
        public InventoryValuationReport {
            rows = List.copyOf(rows);
        }
    }

    private final OrderDao orderDao;
    private final ProductDao productDao;

    public ReportService(OrderDao orderDao, ProductDao productDao) {
        this.orderDao = orderDao;
        this.productDao = productDao;
    }

    public List<MonthlyRevenue> revenueByMonth() {
        List<Order> settled = settledOrders();
        Map<YearMonth, List<Order>> grouped = settled.stream()
                .collect(Collectors.groupingBy(o -> YearMonth.from(o.createdAt().atZone(ZoneOffset.UTC))));

        return grouped.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> new MonthlyRevenue(
                        entry.getKey(),
                        entry.getValue().size(),
                        entry.getValue().stream()
                                .map(Order::totalAmount)
                                .reduce(BigDecimal.ZERO, BigDecimal::add)
                                .setScale(2, RoundingMode.HALF_UP)
                ))
                .toList();
    }

    public List<CustomerSpend> topCustomers(int limit) {
        int safeLimit = Math.max(1, limit);
        Map<Long, List<Order>> byCustomer = settledOrders().stream()
                .collect(Collectors.groupingBy(Order::customerId));

        return byCustomer.entrySet().stream()
                .map(entry -> {
                    List<Order> customerOrders = entry.getValue();
                    String customerName = customerOrders.get(0).customerName();
                    BigDecimal total = customerOrders.stream()
                            .map(Order::totalAmount)
                            .reduce(BigDecimal.ZERO, BigDecimal::add)
                            .setScale(2, RoundingMode.HALF_UP);
                    return new CustomerSpend(entry.getKey(), customerName, customerOrders.size(), total);
                })
                .sorted(Comparator.comparing(CustomerSpend::totalSpend).reversed()
                        .thenComparing(CustomerSpend::customerName))
                .limit(safeLimit)
                .toList();
    }

    public List<CategorySalesShare> categorySalesShare() {
        List<OrderLine> settledLines = settledOrders().stream()
                .flatMap(order -> order.lines().stream())
                .toList();

        BigDecimal grandTotal = settledLines.stream()
                .map(OrderLine::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, List<OrderLine>> byCategory = settledLines.stream()
                .collect(Collectors.groupingBy(OrderLine::category));

        return byCategory.entrySet().stream()
                .map(entry -> {
                    int units = entry.getValue().stream().mapToInt(OrderLine::quantity).sum();
                    BigDecimal catRevenue = entry.getValue().stream()
                            .map(OrderLine::lineTotal)
                            .reduce(BigDecimal.ZERO, BigDecimal::add)
                            .setScale(2, RoundingMode.HALF_UP);
                    BigDecimal share = grandTotal.compareTo(BigDecimal.ZERO) == 0
                            ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                            : catRevenue.multiply(BigDecimal.valueOf(100))
                                    .divide(grandTotal, 2, RoundingMode.HALF_UP);
                    return new CategorySalesShare(entry.getKey(), units, catRevenue, share);
                })
                .sorted(Comparator.comparing(CategorySalesShare::revenue).reversed()
                        .thenComparing(CategorySalesShare::category))
                .toList();
    }

    public InventoryValuationReport inventoryValuation() {
        List<Product> products = productDao.findAll();
        List<InventoryValuationRow> rows = products.stream()
                .sorted(Comparator.comparing(Product::sku))
                .map(p -> new InventoryValuationRow(
                        p.sku(),
                        p.name(),
                        p.category(),
                        p.stockQty(),
                        p.reorderLevel(),
                        p.price().setScale(2, RoundingMode.HALF_UP),
                        p.price().multiply(BigDecimal.valueOf(p.stockQty())).setScale(2, RoundingMode.HALF_UP),
                        p.isLowStock()
                ))
                .toList();

        int totalUnits = rows.stream().mapToInt(InventoryValuationRow::stockQty).sum();
        BigDecimal totalValue = rows.stream()
                .map(InventoryValuationRow::totalValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        long lowStockCount = rows.stream().filter(InventoryValuationRow::lowStock).count();

        return new InventoryValuationReport(rows, totalUnits, totalValue, lowStockCount);
    }

    private List<Order> settledOrders() {
        return orderDao.findAll().stream()
                .filter(o -> o.status() == OrderStatus.PAID || o.status() == OrderStatus.SHIPPED)
                .toList();
    }
}
