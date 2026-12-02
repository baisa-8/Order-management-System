package com.wholesale.oms.service;

import com.wholesale.oms.exception.ConcurrentUpdateException;
import com.wholesale.oms.exception.DuplicateEntityException;
import com.wholesale.oms.exception.NotFoundException;
import com.wholesale.oms.exception.ValidationException;
import com.wholesale.oms.fakes.InMemoryTestStore;
import com.wholesale.oms.model.Product;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductServiceTest {

    private InMemoryTestStore store;
    private ProductService service;

    @BeforeEach
    void setUp() {
        store = new InMemoryTestStore();
        Clock clock = Clock.fixed(Instant.parse("2026-11-01T10:00:00Z"), ZoneOffset.UTC);
        AuditService auditService = new AuditService(store.auditLogDao, clock);
        service = new ProductService(store.productDao, auditService, store, clock);
    }

    @Test
    void createProduct_normalizesSkuAndChecksDuplicates() {
        Product p = service.createProduct(" sku-bev-01 ", "Coffee Beans", "Beverages",
                new BigDecimal("24.5"), 40, 10, "alice");

        assertThat(p.sku()).isEqualTo("SKU-BEV-01");
        assertThat(p.price()).isEqualByComparingTo("24.50");
        assertThat(p.version()).isZero();
        assertThat(service.getBySku("sku-bev-01")).isEqualTo(p);

        assertThatThrownBy(() -> service.createProduct("SKU-BEV-01", "Dup", "Beverages",
                new BigDecimal("10.00"), 5, 1, "alice"))
                .isInstanceOf(DuplicateEntityException.class);
    }

    @Test
    void adjustPrice_incrementsVersionAndDetectsStaleOptimisticLock() {
        Product p = service.createProduct("SKU-100", "Olive Oil", "Pantry",
                new BigDecimal("40.00"), 20, 5, "alice");

        Product updated = service.adjustPrice(p.id(), new BigDecimal("42.50"), 0L, "alice");
        assertThat(updated.price()).isEqualByComparingTo("42.50");
        assertThat(updated.version()).isEqualTo(1L);

        assertThatThrownBy(() -> service.adjustPrice(p.id(), new BigDecimal("44.00"), 0L, "bob"))
                .isInstanceOf(ConcurrentUpdateException.class);
    }

    @Test
    void listLowStock_returnsProductsAtOrBelowReorderLevel() {
        service.createProduct("SKU-OK", "Water", "Beverages", new BigDecimal("10.00"), 30, 10, "alice");
        service.createProduct("SKU-LOW-1", "Tea", "Beverages", new BigDecimal("15.00"), 10, 10, "alice");
        service.createProduct("SKU-LOW-2", "Rice", "Pantry", new BigDecimal("20.00"), 4, 12, "alice");

        assertThat(service.listLowStock())
                .extracting(Product::sku)
                .containsExactly("SKU-LOW-2", "SKU-LOW-1");
        assertThat(service.listAll()).hasSize(3);
    }

    @Test
    void validations_rejectInvalidPricesQuantitiesAndMissingIds() {
        assertThatThrownBy(() -> service.createProduct("bad sku!", "Item", "Cat",
                new BigDecimal("10.00"), 5, 1, "alice"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.createProduct("SKU-A1", "Item", "Cat",
                new BigDecimal("-1.00"), 5, 1, "alice"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.createProduct("SKU-A2", "Item", "Cat",
                new BigDecimal("10.123"), 5, 1, "alice"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.createProduct("SKU-A3", "Item", "Cat",
                new BigDecimal("10.00"), -1, 1, "alice"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.getById(404L))
                .isInstanceOf(NotFoundException.class);
    }
}
