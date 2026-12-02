package com.wholesale.oms.io;

import com.wholesale.oms.exception.ValidationException;
import com.wholesale.oms.model.StockImportRejection;
import com.wholesale.oms.report.ReportService.CategorySalesShare;
import com.wholesale.oms.report.ReportService.CustomerSpend;
import com.wholesale.oms.report.ReportService.InventoryValuationReport;
import com.wholesale.oms.report.ReportService.InventoryValuationRow;
import com.wholesale.oms.report.ReportService.MonthlyRevenue;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * Exports report datasets and stock rejection logs to CSV files using atomic file replacement.
 */
public class ReportCsvExporter {

    public Path exportMonthlyRevenue(Path target, List<MonthlyRevenue> rows) throws IOException {
        return writeAtomically(target, writer -> {
            writer.write("month,order_count,total_revenue");
            writer.newLine();
            for (MonthlyRevenue r : rows) {
                writer.write(csv(r.month().toString()) + "," + r.orderCount() + "," + r.totalRevenue().toPlainString());
                writer.newLine();
            }
        });
    }

    public Path exportTopCustomers(Path target, List<CustomerSpend> rows) throws IOException {
        return writeAtomically(target, writer -> {
            writer.write("customer_id,customer_name,order_count,total_spend");
            writer.newLine();
            for (CustomerSpend c : rows) {
                writer.write(c.customerId() + "," + csv(c.customerName()) + "," + c.orderCount() + ","
                        + c.totalSpend().toPlainString());
                writer.newLine();
            }
        });
    }

    public Path exportCategoryShare(Path target, List<CategorySalesShare> rows) throws IOException {
        return writeAtomically(target, writer -> {
            writer.write("category,units_sold,revenue,share_percent");
            writer.newLine();
            for (CategorySalesShare row : rows) {
                writer.write(csv(row.category()) + "," + row.unitsSold() + ","
                        + row.revenue().toPlainString() + "," + row.sharePercent().toPlainString());
                writer.newLine();
            }
        });
    }

    public Path exportInventoryValuation(Path target, InventoryValuationReport report) throws IOException {
        return writeAtomically(target, writer -> {
            writer.write("sku,name,category,stock_qty,reorder_level,unit_price,total_value,low_stock");
            writer.newLine();
            for (InventoryValuationRow r : report.rows()) {
                writer.write(csv(r.sku()) + "," + csv(r.name()) + "," + csv(r.category()) + ","
                        + r.stockQty() + "," + r.reorderLevel() + "," + r.unitPrice().toPlainString() + ","
                        + r.totalValue().toPlainString() + "," + r.lowStock());
                writer.newLine();
            }
        });
    }

    public Path exportStockRejections(Path target, List<StockImportRejection> rejections) throws IOException {
        return writeAtomically(target, writer -> {
            writer.write("line_number,raw_line,reason");
            writer.newLine();
            for (StockImportRejection r : rejections) {
                writer.write(r.lineNumber() + "," + csv(r.rawLine()) + "," + csv(r.reason()));
                writer.newLine();
            }
        });
    }

    @FunctionalInterface
    private interface CsvWriterBody {
        void write(BufferedWriter writer) throws IOException;
    }

    private Path writeAtomically(Path target, CsvWriterBody body) throws IOException {
        if (target == null) {
            throw new ValidationException("Target export path is required");
        }
        Path absolute = target.toAbsolutePath().normalize();
        Path parent = absolute.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tempFile = Files.createTempFile(parent != null ? parent : Path.of("."), ".oms-export-", ".tmp");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(tempFile, StandardCharsets.UTF_8)) {
                body.write(writer);
            }
            try {
                Files.move(tempFile, absolute, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tempFile, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
            return absolute;
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }

    static String csv(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuotes = value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r");
        if (!needsQuotes) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
