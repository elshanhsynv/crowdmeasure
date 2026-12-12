# Telephony Collector

Adds cellular network details.

It records carrier identity, radio access technology, 5G state, the status-bar network label (5G NSA, 5G+, LTE-CA), the serving cell, cells serving alongside it (the 5G NSA NR leg and carrier-aggregation secondary cells), neighboring cells, signal strength and quality when Android exposes them.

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
  "nrState": "nsa",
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
    "level": 4,
    "connectionStatus": "PRIMARY_SERVING"
  },
  "secondaryServing": [
    {
      "timestampOffsetMs": 150,
      "radio": {
        "type": "nr",
        "cellId": 68719476,
        "pci": 301,
        "nrarfcn": 643334,
        "bands": [78],
        "ss": { "rsrpDbm": -95, "rsrqDb": -11, "sinrDb": 12 }
      },
      "dbm": -95,
      "level": 3,
      "isRegistered": true,
      "connectionStatus": "NONE"
    }
  ],
  "neighbors": [],
  "displayOverrideNetworkType": "NR_NSA"
}
```
