"""
Microsoft Fabric Lakehouse Loader for SUDIP Enterprise Star Schema.
Run inside a Microsoft Fabric PySpark Notebook attached to your Lakehouse.
"""

from pyspark.sql import SparkSession

spark = SparkSession.builder.getOrCreate()

TABLES = [
    "fact_gl_entries",
    "dim_accounts",
    "dim_sectors",
    "dim_calendar_bs_ad",
]

for table in TABLES:
    src = f"Files/sudip/{table}.ndjson"
    df = spark.read.json(src)
    df.write.format("delta").mode("overwrite").saveAsTable(table)
    print(f"Loaded {table}: {df.count()} rows")
