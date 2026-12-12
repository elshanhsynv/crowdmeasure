# Telephony Collector

Adds cellular network details.

It records carrier identity, radio access technology, 5G state, serving cell, neighboring cells, signal strength and quality when Android exposes them. Carrier-aggregation secondary cells and the 5G NSA NR cell are not recorded yet.

On dual SIM it measures the SIM carrying mobile data. The `cellular` snapshot client used by call sampling measures the SIM in the call instead, on Android 12 and later.

Field availability varies heavily by Android version, chipset, carrier, SIM state, and permissions. Use the [cell field glossary](../cell-field-glossary.md) for plain-English field definitions.

Successful sample:

```json
{
  "simCarriers": [
    {
      "carrierName": "Example Mobile",
      "mcc": "400",
      "mnc": "01",
      "countryIso": "az",
      "isDefaultData": true
    }
  ],
  "rat": "LTE",
  "nrState": "none",
  "dataNetworkType": "LTE",
  "voiceNetworkType": "LTE",
  "roaming": false,
  "serving": {
    "timestampOffsetMs": 150,
    "radio": {
      "type": "lte",
      "cellId": 12345678,
      "tac": 321,
      "pci": 42,
      "earfcn": 1300,
      "bands": [3],
      "bandwidthKhz": 20000,
      "rsrpDbm": -86,
      "rsrqDb": -9,
      "rssnrDb": 18
    },
    "dbm": -86,
    "level": 4
  },
  "neighbors": []
}
```
