-- Google BigQuery DDL for SUDIP Enterprise Star Schema (Looker / Looker Studio)
CREATE SCHEMA IF NOT EXISTS sudip_erp;

CREATE TABLE IF NOT EXISTS sudip_erp.fact_gl_entries (
  entry_id STRING NOT NULL,
  voucher_number STRING NOT NULL,
  voucher_type STRING NOT NULL,
  sector_id STRING NOT NULL,
  bs_date STRING NOT NULL,
  ad_date DATE NOT NULL,
  account_id STRING NOT NULL,
  debit_paisa INT64 NOT NULL,
  credit_paisa INT64 NOT NULL,
  net_paisa INT64 NOT NULL,
  currency STRING NOT NULL
)
PARTITION BY ad_date
CLUSTER BY sector_id, account_id;

CREATE TABLE IF NOT EXISTS sudip_erp.dim_accounts (
  account_id STRING NOT NULL,
  code STRING NOT NULL,
  name_en STRING NOT NULL,
  name_ne STRING NOT NULL,
  type STRING NOT NULL
);

CREATE TABLE IF NOT EXISTS sudip_erp.dim_sectors (
  sector_id STRING NOT NULL,
  name_en STRING NOT NULL,
  name_ne STRING NOT NULL
);

CREATE TABLE IF NOT EXISTS sudip_erp.dim_calendar_bs_ad (
  bs_date STRING NOT NULL,
  ad_date DATE NOT NULL,
  fiscal_year STRING NOT NULL
);
