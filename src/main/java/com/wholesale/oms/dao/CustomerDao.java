package com.wholesale.oms.dao;

import com.wholesale.oms.model.Customer;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CustomerDao {

    Customer insert(String name, String email, String phone, Instant now);

    Customer update(long id, String name, String email, String phone, Instant now);

    Customer deactivate(long id, Instant now);

    Optional<Customer> findById(long id);

    Optional<Customer> findByEmail(String email);

    List<Customer> search(String query);

    List<Customer> findAll();
}
