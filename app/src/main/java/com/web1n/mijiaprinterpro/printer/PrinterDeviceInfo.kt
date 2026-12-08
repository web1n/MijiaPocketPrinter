package com.web1n.mijiaprinterpro.printer

import java.io.IOException
import org.json.JSONObject

data class PrinterDeviceInfo(
    val model: String,
    val firmware: String,
    val sku: String,
    val serialNumber: String,
) {
    companion object {
        fun fromGetPropResponse(response: JSONObject): PrinterDeviceInfo {
            val deviceInfo = response.optJSONArray("result")?.optJSONObject(0)
                ?: throw IOException("Printer returned no device information")
            return PrinterDeviceInfo(
                model = deviceInfo.requiredString("model", "model"),
                firmware = deviceInfo.requiredString("fw_ver", "firmware"),
                sku = deviceInfo.requiredString("sku", "SKU"),
                serialNumber = deviceInfo.requiredString("sn_all", "serial number"),
            )
        }

        private fun JSONObject.requiredString(key: String, label: String): String {
            val value = opt(key) as? String
            if (value.isNullOrBlank()) {
                throw IOException("Printer returned no $label")
            }
            return value
        }
    }
}
