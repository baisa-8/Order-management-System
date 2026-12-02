package com.wholesale.oms.service;

import com.wholesale.oms.exception.DuplicateEntityException;
import com.wholesale.oms.exception.NotFoundException;
import com.wholesale.oms.exception.ValidationException;
import com.wholesale.oms.fakes.InMemoryTestStore;
import com.wholesale.oms.model.Customer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CustomerServiceTest {

    private InMemoryTestStore store;
    private CustomerService service;

    @BeforeEach
    void setUp() {
        store = new InMemoryTestStore();
        Clock clock = Clock.fixed(Instant.parse("2026-11-01T10:00:00Z"), ZoneOffset.UTC);
        AuditService auditService = new AuditService(store.auditLogDao, clock);
        service = new CustomerService(store.customerDao, auditService, store, clock);
    }

    @Test
    void createCustomer_normalizesInputAndWritesAuditLog() {
        Customer created = service.createCustomer("  Acme   Retail ", "  ORDERS@ACME.COM ", " +1-555-0100 ", "alice");

        assertThat(created.id()).isEqualTo(1L);
        assertThat(created.name()).isEqualTo("Acme Retail");
        assertThat(created.email()).isEqualTo("orders@acme.com");
        assertThat(created.phone()).isEqualTo("+1-555-0100");
        assertThat(created.active()).isTrue();
        assertThat(store.allAuditLogs()).hasSize(1);
        assertThat(store.allAuditLogs().get(0).action()).isEqualTo("CUSTOMER_CREATED");
    }

    @Test
    void createCustomer_rejectsDuplicateEmailAndInvalidInputs() {
        service.createCustomer("Acme Retail", "orders@acme.com", null, "alice");

        assertThatThrownBy(() -> service.createCustomer("Other Co", "ORDERS@acme.com", null, "alice"))
                .isInstanceOf(DuplicateEntityException.class);
        assertThatThrownBy(() -> service.createCustomer("   ", "valid@acme.com", null, "alice"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.createCustomer("Name", "not-an-email", null, "alice"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.createCustomer("Name", "ok@acme.com", "bad-phone!!", "alice"))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void updateAndDeactivateCustomer_enforcesRulesAndLogsAudit() {
        Customer c = service.createCustomer("BrightMart", "buy@bright.com", "+1-555-1111", "alice");
        Customer updated = service.updateCustomer(c.id(), "BrightMart Wholesale", "desk@bright.com", "", "bob");

        assertThat(updated.name()).isEqualTo("BrightMart Wholesale");
        assertThat(updated.email()).isEqualTo("desk@bright.com");
        assertThat(updated.phone()).isNull();

        Customer deactivated = service.deactivateCustomer(c.id(), "bob");
        assertThat(deactivated.active()).isFalse();

        assertThatThrownBy(() -> service.deactivateCustomer(c.id(), "bob"))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("already inactive");
        assertThatThrownBy(() -> service.getCustomer(999L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void searchCustomers_matchesByNameOrEmail() {
        service.createCustomer("Acme Retail", "orders@acme.com", null, "alice");
        service.createCustomer("BrightMart", "buying@bright.com", null, "alice");

        assertThat(service.searchCustomers("acme")).hasSize(1);
        assertThat(service.searchCustomers("BRIGHT.COM")).hasSize(1);
        assertThat(service.listCustomers()).hasSize(2);
        assertThatThrownBy(() -> service.searchCustomers("  "))
                .isInstanceOf(ValidationException.class);
    }
}
