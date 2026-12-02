package com.wholesale.oms.service;

import com.wholesale.oms.fakes.InMemoryTestStore;
import com.wholesale.oms.model.PriceCheckDiscrepancy;
import com.wholesale.oms.model.Product;
import com.wholesale.oms.model.SupplierQuote;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

class PriceCheckServiceTest {

    @Test
    void checkPriceDiscrepancies_usesVirtualThreadsAndFlagsDifferencesOver10Percent() {
        InMemoryTestStore store = new InMemoryTestStore();
        Instant now = Instant.parse("2026-11-01T10:00:00Z");
        Product overPriced = store.productDao.insert("SKU-HIGH", "Coffee", "Beverages",
                new BigDecimal("100.00"), 10, 2, now);
        Product withinRange = store.productDao.insert("SKU-OK", "Tea", "Beverages",
                new BigDecimal("100.00"), 10, 2, now);

        Set<Boolean> virtualFlags = ConcurrentHashMap.newKeySet();
        SupplierQuoteClient stubClient = (supplier, product) -> {
            virtualFlags.add(Thread.currentThread().isVirtual());
            if (product.sku().equals(overPriced.sku())) {
                BigDecimal q = supplier.equals("SupA") ? new BigDecimal("80.00") : new BigDecimal("95.00");
                return new SupplierQuote(supplier, product.sku(), q, now);
            }
            return new SupplierQuote(supplier, product.sku(), new BigDecimal("95.00"), now);
        };

        PriceCheckService service = new PriceCheckService(store.productDao, stubClient, List.of("SupA", "SupB"));
        List<PriceCheckDiscrepancy> result = service.checkPriceDiscrepancies();

        assertThat(virtualFlags).containsExactly(true);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).product().sku()).isEqualTo(overPriced.sku());
        assertThat(result.get(0).bestSupplier()).isEqualTo("SupA");
        assertThat(result.get(0).bestQuote()).isEqualByComparingTo("80.00");
        assertThat(result.get(0).percentDiff()).isEqualByComparingTo("25.00");
        assertThat(withinRange.sku()).isNotEqualTo(result.get(0).product().sku());
    }
}
