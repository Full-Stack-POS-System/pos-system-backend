INSERT INTO employees (id, full_name, email, password_hash, role, active)
VALUES
    (1, 'Staff 1', 'staff1@pos.local', '$2a$10$placeholderhashnotusedforlogin1234567890123456789012', 'ADMIN', TRUE),
    (2, 'Staff 2', 'staff2@pos.local', '$2a$10$placeholderhashnotusedforlogin1234567890123456789012', 'CASHIER', TRUE)
ON CONFLICT (id) DO NOTHING;

SELECT setval(pg_get_serial_sequence('employees', 'id'), COALESCE((SELECT MAX(id) FROM employees), 1));
