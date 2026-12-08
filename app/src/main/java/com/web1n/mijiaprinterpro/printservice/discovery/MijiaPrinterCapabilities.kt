package com.web1n.mijiaprinterpro.printservice.discovery

import android.content.Context
import android.print.PrintAttributes
import android.print.PrinterCapabilitiesInfo
import android.print.PrinterId
import android.print.PrinterInfo
import com.web1n.mijiaprinterpro.R
import com.web1n.mijiaprinterpro.printer.MijiaPrinter

internal object MijiaPrinterCapabilities {
    private val resolution = PrintAttributes.Resolution("mijia_520dpi", "520 dpi", 520, 520)
    private val margins = PrintAttributes.Margins(0, 0, 0, 0)

    fun capabilities(context: Context, printerId: PrinterId): PrinterCapabilitiesInfo {
        return PrinterCapabilitiesInfo.Builder(printerId)
            .addMediaSize(
                PrintAttributes.MediaSize(
                    "mijia_2x3",
                    context.getString(R.string.paper_size_2x3),
                    2000,
                    3000,
                ),
                true,
            )
            .addResolution(resolution, true)
            .setMinMargins(margins)
            .setColorModes(PrintAttributes.COLOR_MODE_COLOR, PrintAttributes.COLOR_MODE_COLOR)
            .setDuplexModes(PrintAttributes.DUPLEX_MODE_NONE, PrintAttributes.DUPLEX_MODE_NONE)
            .build()
    }

    fun printerInfo(
        context: Context,
        printerId: PrinterId,
        printer: MijiaPrinter,
    ): PrinterInfo {
        val status = if (printer.isAvailable) {
            PrinterInfo.STATUS_IDLE
        } else {
            PrinterInfo.STATUS_UNAVAILABLE
        }
        return PrinterInfo.Builder(printerId, printer.name, status)
            .setCapabilities(capabilities(context, printerId))
            .build()
    }
}
