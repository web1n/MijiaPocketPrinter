package com.web1n.mijiaprinterpro.printer

sealed class MijiaPrinter(
    open val name: String,
    open val macAddress: String,
    val isAvailable: Boolean,
) {
    data class Available(
        override val name: String,
        override val macAddress: String,
        val firmware: String,
        val model: String,
        val sku: String,
        val serialNumber: String,
    ) : MijiaPrinter(name, macAddress, true)

    data class Unavailable(
        override val name: String,
        override val macAddress: String,
    ) : MijiaPrinter(name, macAddress, false)
}
