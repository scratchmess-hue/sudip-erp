connection: "sudip_bigquery"

explore: fact_gl_entries {
  label: "SUDIP Unified 9-Sector General Ledger"
  join: dim_accounts {
    type: left_outer
    sql_on: ${fact_gl_entries.account_id} = ${dim_accounts.account_id} ;;
    relationship: many_to_one
  }
  join: dim_sectors {
    type: left_outer
    sql_on: ${fact_gl_entries.sector_id} = ${dim_sectors.sector_id} ;;
    relationship: many_to_one
  }
  join: dim_calendar_bs_ad {
    type: left_outer
    sql_on: ${fact_gl_entries.bs_date} = ${dim_calendar_bs_ad.bs_date} ;;
    relationship: many_to_one
  }
}
