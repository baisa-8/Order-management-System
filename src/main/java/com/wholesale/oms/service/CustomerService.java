package com.wholesale.oms.service;

import com.wholesale.oms.dao.CustomerDao;
import com.wholesale.oms.dao.TransactionManager;
import com.wholesale.oms.exception.NotFoundException;
import com.wholesale.oms.exception.ValidationException;
import com.wholesale.oms.model.Customer;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Customer management service with input normalization, uniqueness enforcement, and audit logging.
 */
public class CustomerService {

    private final CustomerDao customerDao;
    private final AuditService auditService;
    private final TransactionManager txManager;
    private final Clock clock;

    public CustomerService(
            CustomerDao customerDao,
            AuditService auditService,
            TransactionManager txManager,
            Clock clock
    ) {
        this.customerDao = customerDao;
        this.auditService = auditService;
        this.txManager = txManager;
        this.clock = clock;
    }

    public Customer createCustomer(String name, String email, String phone, String actor) {
        String cleanName = InputValidator.normalizeName(name, "Customer name", 120);
        String cleanEmail = InputValidator.normalizeEmail(email);
        String cleanPhone = InputValidator.normalizePhone(phone);

        return txManager.inTransaction(() -> {
            Instant now = clock.instant();
            Customer created = customerDao.insert(cleanName, cleanEmail, cleanPhone, now);
            auditService.record(actor, "CUSTOMER_CREATED", "CUSTOMER", String.valueOf(created.id()),
                    "Created customer " + created.name() + " (" + created.email() + ")");
            return created;
        });
    }

    public Customer updateCustomer(long id, String name, String email, String phone, String actor) {
        String cleanName = InputValidator.normalizeName(name, "Customer name", 120);
        String cleanEmail = InputValidator.normalizeEmail(email);
        String cleanPhone = InputValidator.normalizePhone(phone);

        return txManager.inTransaction(() -> {
            Instant now = clock.instant();
            Customer updated = customerDao.update(id, cleanName, cleanEmail, cleanPhone, now);
            auditService.record(actor, "CUSTOMER_UPDATED", "CUSTOMER", String.valueOf(id),
                    "Updated customer to " + updated.name() + " (" + updated.email() + ")");
            return updated;
        });
    }

    public Customer deactivateCustomer(long id, String actor) {
        return txManager.inTransaction(() -> {
            Customer existing = customerDao.findById(id)
                    .orElseThrow(() -> new NotFoundException("Customer not found: id=" + id));
            if (!existing.active()) {
                throw new ValidationException("Customer id=" + id + " is already inactive");
            }
            Customer deactivated = customerDao.deactivate(id, clock.instant());
            auditService.record(actor, "CUSTOMER_DEACTIVATED", "CUSTOMER", String.valueOf(id),
                    "Deactivated customer " + deactivated.name());
            return deactivated;
        });
    }

    public List<Customer> searchCustomers(String query) {
        if (query == null || query.isBlank()) {
            throw new ValidationException("Search query must not be blank");
        }
        return customerDao.search(query.trim());
    }

    public Customer getCustomer(long id) {
        return customerDao.findById(id)
                .orElseThrow(() -> new NotFoundException("Customer not found: id=" + id));
    }

    public List<Customer> listCustomers() {
        return customerDao.findAll();
    }
}
