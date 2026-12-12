-- Multi-tenant Shop isolation: each registered Meakea Client owns an isolated Shop
CREATE TABLE IF NOT EXISTS shops (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    owner_meakea_user_id VARCHAR(128) UNIQUE,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

INSERT INTO shops (id, name)
VALUES (1, 'Default POS Shop')
ON CONFLICT (id) DO NOTHING;

SELECT setval(pg_get_serial_sequence('shops', 'id'), COALESCE((SELECT MAX(id) FROM shops), 1));

-- Add shop_id to tenant-owned tables
ALTER TABLE employees
    ADD COLUMN IF NOT EXISTS shop_id BIGINT NOT NULL DEFAULT 1 REFERENCES shops(id) ON DELETE CASCADE;

ALTER TABLE categories
    ADD COLUMN IF NOT EXISTS shop_id BIGINT NOT NULL DEFAULT 1 REFERENCES shops(id) ON DELETE CASCADE;

ALTER TABLE products
    ADD COLUMN IF NOT EXISTS shop_id BIGINT NOT NULL DEFAULT 1 REFERENCES shops(id) ON DELETE CASCADE;

ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS shop_id BIGINT NOT NULL DEFAULT 1 REFERENCES shops(id) ON DELETE CASCADE;

ALTER TABLE inventory_movements
    ADD COLUMN IF NOT EXISTS shop_id BIGINT NOT NULL DEFAULT 1 REFERENCES shops(id) ON DELETE CASCADE;

-- Replace global unique constraints with per-shop unique constraints
ALTER TABLE categories DROP CONSTRAINT IF EXISTS categories_name_key;
ALTER TABLE categories ADD CONSTRAINT uq_categories_shop_name UNIQUE (shop_id, name);

ALTER TABLE products DROP CONSTRAINT IF EXISTS products_sku_key;
ALTER TABLE products ADD CONSTRAINT uq_products_shop_sku UNIQUE (shop_id, sku);

ALTER TABLE products DROP CONSTRAINT IF EXISTS products_barcode_key;
ALTER TABLE products ADD CONSTRAINT uq_products_shop_barcode UNIQUE (shop_id, barcode);

ALTER TABLE orders DROP CONSTRAINT IF EXISTS orders_order_number_key;
ALTER TABLE orders ADD CONSTRAINT uq_orders_shop_order_number UNIQUE (shop_id, order_number);

-- Indexes for fast shop-scoped queries
CREATE INDEX IF NOT EXISTS idx_employees_shop ON employees(shop_id);
CREATE INDEX IF NOT EXISTS idx_categories_shop ON categories(shop_id);
CREATE INDEX IF NOT EXISTS idx_products_shop ON products(shop_id);
CREATE INDEX IF NOT EXISTS idx_orders_shop ON orders(shop_id);
CREATE INDEX IF NOT EXISTS idx_inventory_movements_shop ON inventory_movements(shop_id);
