-- WHY: DATABASE PER SERVICE. Each service owns its own database; no service reads another's tables (see D2).
-- Runs once, on first start of an empty data volume (docker-entrypoint-initdb.d).
-- LOCAL ONLY credentials. Real environments use a secrets manager (AWS Secrets Manager / K8s secrets).
CREATE DATABASE catalog;
CREATE DATABASE booking;
CREATE DATABASE payment;
