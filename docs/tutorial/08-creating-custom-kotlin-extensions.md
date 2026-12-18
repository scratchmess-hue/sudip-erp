# Tutorial 08: Creating Custom Kotlin Extensions with `:sudip-plugin-api`

SUDIP extensions implement `SudipExtension` and declare explicit `ExtensionPermission` scopes in `ExtensionManifest`.

## Included Sample Extensions (`:extensions:samples`)
1. `GstInternationalTaxExtension` (`TaxRuleEngine`): Computes CGST+SGST (intra-state) or IGST (inter-state).
2. `BluetoothScaleAndThermalPrinterExtension` (`HardwareBridge`): Parses digital scale ASCII frames (`+0012.450kg` -> `12450g`) and builds 58mm/80mm ESC/POS byte streams.
3. `WebhookErpSyncExtension` (`VoucherLifecycleHook` + `BiExportSink`): Queues posted vouchers and BI batches offline for webhook delivery.

All extensions register via `ExtensionRegistry` (compile-time on Android/iOS for store compliance, `ServiceLoader` on Desktop JVM, ES/Wasm registry on Web).
