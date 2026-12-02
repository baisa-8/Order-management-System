package com.wholesale.oms.service;

import com.wholesale.oms.model.Product;
import com.wholesale.oms.model.SupplierQuote;

/**
 * Abstraction for fetching supplier price quotes for a wholesale product.
 */
@FunctionalInterface
public interface SupplierQuoteClient {
    SupplierQuote fetchQuote(String supplierName, Product product);
}
