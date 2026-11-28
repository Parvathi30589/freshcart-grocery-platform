-- Creates the four database-per-service schemas for FreshCart.
-- PostgreSQL has no "CREATE DATABASE IF NOT EXISTS", so run each statement once
-- (an "already exists" error on re-run is harmless):
--   psql -U postgres -f scripts/init-db.sql
CREATE DATABASE freshcart_user;
CREATE DATABASE freshcart_product;
CREATE DATABASE freshcart_inventory;
CREATE DATABASE freshcart_order;
