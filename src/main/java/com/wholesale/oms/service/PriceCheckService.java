package com.wholesale.oms.service;

import com.wholesale.oms.dao.ProductDao;
import com.wholesale.oms.exception.OmsException;
import com.wholesale.oms.model.PriceCheckDiscrepancy;
import com.wholesale.oms.model.Product;
import com.wholesale.oms.model.SupplierQuote;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

/**
 * Concurrently fetches supplier quotes using Java 21 virtual threads and identifies products
 * whose catalog price differs from the best quote by more than 10%.
 */
public class PriceCheckService {

    public static final List<String> DEFAULT_SUPPLIERS = List.of(
            "Apex Global Supply",
            "Metro Bulk Distributors",
            "PrimeSource Trading"
    );

    private static final BigDecimal THRESHOLD_PERCENT = new BigDecimal("10.00");

    private final ProductDao productDao;
    private final SupplierQuoteClient quoteClient;
    private final List<String> suppliers;

    public PriceCheckService(ProductDao productDao, SupplierQuoteClient quoteClient, List<String> suppliers) {
        this.productDao = productDao;
        this.quoteClient = quoteClient;
        this.suppliers = suppliers == null || suppliers.isEmpty() ? DEFAULT_SUPPLIERS : List.copyOf(suppliers);
    }

    public List<PriceCheckDiscrepancy> checkPriceDiscrepancies() {
        List<Product> products = productDao.findAll();
        if (products.isEmpty()) {
            return List.of();
        }

        List<Future<SupplierQuote>> futures = new ArrayList<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (Product product : products) {
                for (String supplier : suppliers) {
                    futures.add(executor.submit(() -> quoteClient.fetchQuote(supplier, product)));
                }
            }

            List<SupplierQuote> allQuotes = new ArrayList<>(futures.size());
            for (Future<SupplierQuote> future : futures) {
                try {
                    allQuotes.add(future.get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new OmsException("Price check interrupted while waiting for supplier quotes", e);
                } catch (ExecutionException e) {
                    throw new OmsException("Failed to fetch supplier quote", e.getCause());
                }
            }

            Map<String, List<SupplierQuote>> quotesBySku = allQuotes.stream()
                    .collect(Collectors.groupingBy(SupplierQuote::sku));

            List<PriceCheckDiscrepancy> discrepancies = new ArrayList<>();
            for (Product product : products) {
                List<SupplierQuote> productQuotes = quotesBySku.getOrDefault(product.sku(), List.of());
                SupplierQuote best = productQuotes.stream()
                        .min(Comparator.comparing(SupplierQuote::quotedPrice))
                        .orElse(null);
                if (best == null || best.quotedPrice().compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }

                BigDecimal diff = product.price().subtract(best.quotedPrice());
                BigDecimal pctDiff = diff.multiply(BigDecimal.valueOf(100))
                        .divide(best.quotedPrice(), 2, RoundingMode.HALF_UP);

                if (pctDiff.abs().compareTo(THRESHOLD_PERCENT) > 0) {
                    discrepancies.add(new PriceCheckDiscrepancy(
                            product,
                            best.quotedPrice(),
                            best.supplierName(),
                            pctDiff,
                            productQuotes
                    ));
                }
            }

            discrepancies.sort(Comparator.comparing((PriceCheckDiscrepancy d) -> d.percentDiff().abs()).reversed());
            return discrepancies;
        }
    }
}
