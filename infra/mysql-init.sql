-- One database per service: each service owns its data and never reads another service's tables.
CREATE DATABASE IF NOT EXISTS merchant_db;
CREATE DATABASE IF NOT EXISTS payment_db;
CREATE DATABASE IF NOT EXISTS ledger_db;
CREATE DATABASE IF NOT EXISTS webhook_db;
