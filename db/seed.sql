-- Seed data for Wholesale Order Management System
-- Hand-calculated report expectations:
--   Revenue by Month (PAID + SHIPPED): 2026-09 = 980.00 (2), 2026-10 = 790.00 (2), 2026-11 = 260.00 (1); Total = 2030.00
--   Top Customers: BrightMart Wholesale = 820.00, Acme Retail Ltd = 760.00, Crestwood Grocers = 450.00
--   Category Sales Share: Beverages = 730.00 (35.96%), Pantry = 720.00 (35.47%), Packaging = 580.00 (28.57%)
--   Inventory Valuation: 5982.00 across 8 products (230 units), 3 low-stock items (SKU-BEV-002, SKU-PAN-002, SKU-PKG-002)

INSERT INTO customers (id, name, email, phone, active, created_at, updated_at) VALUES
(1, 'Acme Retail Ltd', 'orders@acmeretail.example', '+1-555-0101', TRUE, '2026-08-01 09:00:00.000000', '2026-08-01 09:00:00.000000'),
(2, 'BrightMart Wholesale', 'buying@brightmart.example', '+1-555-0102', TRUE, '2026-08-02 10:00:00.000000', '2026-08-02 10:00:00.000000'),
(3, 'Crestwood Grocers', 'procurement@crestwood.example', '+1-555-0103', TRUE, '2026-08-03 11:00:00.000000', '2026-08-03 11:00:00.000000'),
(4, 'Delta Supply Co', 'supply@deltasupply.example', '+1-555-0104', TRUE, '2026-08-04 12:00:00.000000', '2026-08-04 12:00:00.000000'),
(5, 'Evergreen Traders', 'desk@evergreentraders.example', '+1-555-0105', TRUE, '2026-08-05 13:00:00.000000', '2026-08-05 13:00:00.000000'),
(6, 'Frostline Imports', 'old@frostline.example', '+1-555-0106', FALSE, '2026-08-06 14:00:00.000000', '2026-08-15 16:00:00.000000');

INSERT INTO products (id, sku, name, category, price, stock_qty, reorder_level, version, created_at, updated_at) VALUES
(1, 'SKU-BEV-001', 'Arabica Coffee Beans 1kg', 'Beverages', 24.00, 50, 15, 0, '2026-08-01 08:00:00.000000', '2026-08-01 08:00:00.000000'),
(2, 'SKU-BEV-002', 'Organic Green Tea 500g', 'Beverages', 16.00, 12, 20, 0, '2026-08-01 08:00:00.000000', '2026-08-01 08:00:00.000000'),
(3, 'SKU-PAN-001', 'Extra Virgin Olive Oil 5L', 'Pantry', 45.00, 30, 10, 0, '2026-08-01 08:00:00.000000', '2026-08-01 08:00:00.000000'),
(4, 'SKU-PAN-002', 'Basmati Rice 10kg', 'Pantry', 20.00, 8, 10, 0, '2026-08-01 08:00:00.000000', '2026-08-01 08:00:00.000000'),
(5, 'SKU-PAN-003', 'Raw Wildflower Honey 2kg', 'Pantry', 30.00, 25, 8, 0, '2026-08-01 08:00:00.000000', '2026-08-01 08:00:00.000000'),
(6, 'SKU-PKG-001', 'Corrugated Shipping Box 50-Pack', 'Packaging', 35.00, 40, 12, 0, '2026-08-01 08:00:00.000000', '2026-08-01 08:00:00.000000'),
(7, 'SKU-PKG-002', 'Kraft Paper Tape Roll 24-Pack', 'Packaging', 18.00, 5, 10, 0, '2026-08-01 08:00:00.000000', '2026-08-01 08:00:00.000000'),
(8, 'SKU-BEV-003', 'Sparkling Mineral Water 24-Case', 'Beverages', 14.00, 60, 15, 0, '2026-08-01 08:00:00.000000', '2026-08-01 08:00:00.000000');

INSERT INTO orders (id, customer_id, status, total_amount, created_at, updated_at) VALUES
(1, 1, 'SHIPPED', 420.00, '2026-09-10 10:15:00.000000', '2026-09-11 09:00:00.000000'),
(2, 2, 'SHIPPED', 560.00, '2026-09-22 14:30:00.000000', '2026-09-23 11:00:00.000000'),
(3, 1, 'PAID', 340.00, '2026-10-05 09:45:00.000000', '2026-10-05 10:00:00.000000'),
(4, 3, 'SHIPPED', 450.00, '2026-10-18 16:20:00.000000', '2026-10-19 08:30:00.000000'),
(5, 4, 'NEW', 100.00, '2026-11-02 11:10:00.000000', '2026-11-02 11:10:00.000000'),
(6, 5, 'CANCELLED', 120.00, '2026-11-05 13:00:00.000000', '2026-11-05 13:30:00.000000'),
(7, 2, 'PAID', 260.00, '2026-11-12 15:00:00.000000', '2026-11-12 15:15:00.000000');

INSERT INTO order_lines (id, order_id, product_id, quantity, unit_price, line_total) VALUES
(1, 1, 1, 10, 24.00, 240.00),
(2, 1, 3, 4, 45.00, 180.00),
(3, 2, 6, 10, 35.00, 350.00),
(4, 2, 8, 15, 14.00, 210.00),
(5, 3, 5, 6, 30.00, 180.00),
(6, 3, 2, 10, 16.00, 160.00),
(7, 4, 3, 8, 45.00, 360.00),
(8, 4, 7, 5, 18.00, 90.00),
(9, 5, 4, 5, 20.00, 100.00),
(10, 6, 1, 5, 24.00, 120.00),
(11, 7, 1, 5, 24.00, 120.00),
(12, 7, 6, 4, 35.00, 140.00);

INSERT INTO payments (id, order_id, payment_type, amount, reference_code, details, paid_at) VALUES
(1, 1, 'CARD', 420.00, 'AUTH-9011', 'VISA ****4242', '2026-09-10 10:20:00.000000'),
(2, 2, 'UPI', 560.00, 'UPI-774410', 'brightmart@okaxis', '2026-09-22 14:35:00.000000'),
(3, 3, 'CASH', 340.00, 'RCPT-1003', 'Cash counter #1', '2026-10-05 10:00:00.000000'),
(4, 4, 'CARD', 450.00, 'AUTH-9045', 'MASTERCARD ****8819', '2026-10-18 16:25:00.000000'),
(5, 7, 'UPI', 260.00, 'UPI-889921', 'brightmart@okaxis', '2026-11-12 15:15:00.000000');

INSERT INTO audit_logs (actor, action, entity_type, entity_id, details, occurred_at) VALUES
('seed-loader', 'SEED_INITIALIZED', 'SYSTEM', '1', 'Initial catalog, customers, orders, and payments loaded', '2026-11-12 15:15:00.000000');
