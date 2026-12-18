# Tutorial 07: Microsoft Fabric & Google Looker / Looker Studio Analytics

`ExportAndBiEngine.buildStarSchema(ledger)` emits a reconciled Enterprise Star Schema:
- `fact_gl_entries`
- `dim_accounts`
- `dim_sectors`
- `dim_calendar_bs_ad`

## Microsoft Fabric
Use `ExportAndBiEngine.buildMicrosoftFabricOneLakeUpload(...)` to push NDJSON to OneLake (`onelake.dfs.fabric.microsoft.com/<workspace>/<lakehouse>.Lakehouse/Files/sudip/`) and run `docs/bi/microsoft-fabric/setup_lakehouse.py` in a Fabric PySpark notebook to materialize Delta tables.

## Google Looker / BigQuery
Run `docs/bi/looker/bigquery_ddl.sql` to create partitioned/clustered BigQuery tables, load `exportBigQueryNdjson(bundle)`, and connect Looker using `docs/bi/looker/sudip_erp.model.lkml`.
