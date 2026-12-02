package com.wholesale.oms.io;

import com.wholesale.oms.exception.ValidationException;
import com.wholesale.oms.model.StockCsvRow;
import com.wholesale.oms.model.StockImportRejection;
import com.wholesale.oms.service.InputValidator;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parses and validates incoming stock receipt CSV files, collecting malformed lines into a rejection list.
 */
public class StockCsvParser {

    public record ParsedStockCsv(
            List<StockCsvRow> validRows,
            List<StockImportRejection> rejections,
            int totalDataLines
    ) {
        public ParsedStockCsv {
            validRows = List.copyOf(validRows);
            rejections = List.copyOf(rejections);
        }
    }

    public ParsedStockCsv parse(Path path) {
        if (path == null) {
            throw new ValidationException("CSV file path is required");
        }
        if (!Files.isRegularFile(path)) {
            throw new ValidationException("CSV file not found: " + path);
        }
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return parse(reader);
        } catch (IOException e) {
            throw new ValidationException("Unable to read CSV file: " + path.getFileName());
        }
    }

    public ParsedStockCsv parse(BufferedReader reader) throws IOException {
        List<StockCsvRow> validRows = new ArrayList<>();
        List<StockImportRejection> rejections = new ArrayList<>();
        int lineNumber = 0;
        int totalDataLines = 0;
        boolean checkedHeader = false;

        String rawLine;
        while ((rawLine = reader.readLine()) != null) {
            lineNumber++;
            if (rawLine.isBlank()) {
                continue;
            }
            List<String> columns = splitCsvLine(rawLine);
            if (!checkedHeader) {
                checkedHeader = true;
                if (isHeader(columns)) {
                    continue;
                }
            }

            totalDataLines++;
            if (columns == null) {
                rejections.add(new StockImportRejection(lineNumber, rawLine, "Malformed CSV quoting"));
                continue;
            }
            if (columns.size() != 3) {
                rejections.add(new StockImportRejection(
                        lineNumber, rawLine, "Expected 3 columns (sku,quantity,reference), found " + columns.size()));
                continue;
            }

            try {
                String sku = InputValidator.normalizeSku(columns.get(0));
                int quantity = parsePositiveQuantity(columns.get(1));
                String reference = InputValidator.normalizeOptionalText(columns.get(2), 120);
                validRows.add(new StockCsvRow(lineNumber, sku, quantity, reference));
            } catch (ValidationException ex) {
                rejections.add(new StockImportRejection(lineNumber, rawLine, ex.getMessage()));
            }
        }

        return new ParsedStockCsv(validRows, rejections, totalDataLines);
    }

    private static boolean isHeader(List<String> columns) {
        if (columns == null || columns.size() < 2) {
            return false;
        }
        return "sku".equalsIgnoreCase(columns.get(0).trim())
                && columns.get(1).trim().toLowerCase(Locale.ROOT).startsWith("qty")
                || ("sku".equalsIgnoreCase(columns.get(0).trim())
                && "quantity".equalsIgnoreCase(columns.get(1).trim()));
    }

    private static int parsePositiveQuantity(String rawQty) {
        String trimmed = rawQty == null ? "" : rawQty.trim();
        if (trimmed.isEmpty()) {
            throw new ValidationException("Quantity is required");
        }
        int qty;
        try {
            qty = Integer.parseInt(trimmed);
        } catch (NumberFormatException e) {
            throw new ValidationException("Quantity must be a valid integer");
        }
        if (qty <= 0) {
            throw new ValidationException("Quantity must be positive");
        }
        return qty;
    }

    static List<String> splitCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        boolean closedQuote = false;

        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                        closedQuote = true;
                    }
                } else {
                    current.append(ch);
                }
            } else {
                if (ch == '"') {
                    if (closedQuote || !current.toString().isBlank()) {
                        return null;
                    }
                    current.setLength(0);
                    inQuotes = true;
                } else if (ch == ',') {
                    fields.add(current.toString());
                    current.setLength(0);
                    closedQuote = false;
                } else if (closedQuote) {
                    if (!Character.isWhitespace(ch)) {
                        return null;
                    }
                } else {
                    current.append(ch);
                }
            }
        }
        if (inQuotes) {
            return null;
        }
        fields.add(current.toString());
        return fields;
    }
}
