package com.wholesale.oms.service;

import com.wholesale.oms.model.Product;
import com.wholesale.oms.model.SupplierQuote;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.Objects;

/**
 * Simulates concurrent supplier API calls with realistic network delay.
 */
public class SimulatedSupplierQuoteClient implements SupplierQuoteClient {

    private final Clock clock;
    private final long simulatedLatencyMillis;

    public SimulatedSupplierQuoteClient(Clock clock, long simulatedLatencyMillis) {
        this.clock = clock;
        this.simulatedLatencyMillis = Math.max(0L, simulatedLatencyMillis);
    }

    @Override
    public SupplierQuote fetchQuote(String supplierName, Product product) {
        if (simulatedLatencyMillis > 0) {
            try {
                Thread.sleep(simulatedLatencyMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while fetching supplier quote", e);
            }
        }

        // Deterministic hash-based multiplier between 0.80 and 1.18 so realistic >10% discrepancies appear.
        int hash = Math.abs(Objects.hash(supplierName, product.sku()));
        double factor = 0.80 + (hash % 39) / 100.0;
        BigDecimal quoted = product.price()
                .multiply(BigDecimal.valueOf(factor))
                .setScale(2, RoundingMode.HALF_UP);
        if (quoted.compareTo(BigDecimal.ZERO) <= 0) {
            quoted = BigDecimal.ONE.setScale(2, RoundingMode.UNNECESSARY);
        }
        return new SupplierQuote(supplierName, product.sku(), quoted, clock.instant());
    }
}
