-- Least-privilege database role setup for Wholesale OMS
-- Ensures the application role cannot execute DDL (DROP/ALTER/CREATE) or admin commands.

CREATE USER IF NOT EXISTS 'oms_app'@'%' IDENTIFIED BY 'oms_app_secret';
REVOKE ALL PRIVILEGES, GRANT OPTION FROM 'oms_app'@'%';

GRANT SELECT, INSERT, UPDATE, DELETE ON wholesale_oms.customers TO 'oms_app'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON wholesale_oms.products TO 'oms_app'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON wholesale_oms.orders TO 'oms_app'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON wholesale_oms.order_lines TO 'oms_app'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON wholesale_oms.payments TO 'oms_app'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON wholesale_oms.stock_receipts TO 'oms_app'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE ON wholesale_oms.stock_receipt_lines TO 'oms_app'@'%';
GRANT SELECT, INSERT ON wholesale_oms.audit_logs TO 'oms_app'@'%';

FLUSH PRIVILEGES;
