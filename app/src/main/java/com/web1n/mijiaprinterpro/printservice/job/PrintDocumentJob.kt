package com.web1n.mijiaprinterpro.printservice.job

import android.content.Context
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.util.Log
import com.web1n.mijiaprinterpro.R
import com.web1n.mijiaprinterpro.printservice.document.PdfPageRasterizer
import com.web1n.mijiaprinterpro.protocol.PrinterClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException

internal class PrintDocumentJob(
    private val context: Context,
    private val running: RunningPrintJob,
    private val client: PrinterClient,
    private val reporter: PrintJobReporter,
) {
    private val pageSender = PrintPageSender(context, running, client, reporter)

    suspend fun print(
        document: ParcelFileDescriptor,
        pageRanges: Array<PageRange>?,
        requestedCopies: Int,
    ) {
        reporter.setStatus(context.getString(R.string.print_status_preparing))
        PdfPageRasterizer.create(context, document).use { rasterizer ->
            if (DEBUG) Log.d(TAG, "Rasterizing ${rasterizer.pageCount} document pages")
            printSelectedPages(rasterizer, pageRanges, requestedCopies)
        }
    }

    private suspend fun printSelectedPages(
        rasterizer: PdfPageRasterizer,
        pageRanges: Array<PageRange>?,
        requestedCopies: Int,
    ) {
        val pages = selectPages(pageRanges, rasterizer.pageCount)
        if (pages.isEmpty()) {
            throw IOException("The print job has no printable pages.")
        }
        val copies = requestedCopies.coerceAtLeast(1)
        val totalPageCopies = pages.size * copies
        Log.i(TAG, "Job ${running.id} contains $totalPageCopies page copies")
        printPageCopies(rasterizer, pages, copies, totalPageCopies)
    }

    private suspend fun printPageCopies(
        rasterizer: PdfPageRasterizer,
        pages: List<Int>,
        copies: Int,
        totalPageCopies: Int,
    ) {
        var completedPageCopies = 0
        for (copyIndex in 0 until copies) {
            for (pageIndex in pages) {
                ensureActive()
                printPageCopy(
                    rasterizer,
                    pageIndex,
                    copyIndex,
                    completedPageCopies,
                    totalPageCopies,
                )
                completedPageCopies++
                updateCompletedProgress(completedPageCopies, totalPageCopies)
            }
        }
    }

    private suspend fun printPageCopy(
        rasterizer: PdfPageRasterizer,
        pageIndex: Int,
        copyIndex: Int,
        completedPageCopies: Int,
        totalPageCopies: Int,
    ) {
        val pageNumber = pageIndex + 1
        val taskNumber = completedPageCopies + 1
        reporter.setStatus(
            context.getString(R.string.print_status_preparing_page, pageNumber, rasterizer.pageCount),
        )
        Log.i(TAG, "Job ${running.id} preparing page copy $taskNumber/$totalPageCopies")
        val jpeg = rasterizer.renderPage(pageIndex)
        try {
            pageSender.send(jpeg, taskNumber, totalPageCopies, completedPageCopies)
        } finally {
            jpeg.fill(0)
        }
    }

    private fun selectPages(pageRanges: Array<PageRange>?, pageCount: Int): List<Int> {
        val ranges = pageRanges.orEmpty().filter { range ->
            range.start >= 0 && range.end >= range.start
        }
        if (ranges.isEmpty() || ranges.any { range -> range == PageRange.ALL_PAGES }) {
            return (0 until pageCount).toList()
        }
        return (0 until pageCount).filter { pageIndex ->
            ranges.any { range -> pageIndex in range.start..range.end }
        }
    }

    private suspend fun updateCompletedProgress(completedPageCopies: Int, totalPageCopies: Int) {
        val completedFraction = completedPageCopies.toFloat() / totalPageCopies
        reporter.setProgress(completedFraction * PrintPageSender.DATA_TRANSFER_PROGRESS_LIMIT)
    }

    private suspend fun ensureActive() {
        currentCoroutineContext().ensureActive()
        if (running.cancelled.get()) {
            throw CancellationException("Print job cancelled")
        }
    }

    private companion object {
        const val DEBUG = true
        val TAG = PrintDocumentJob::class.java.simpleName
    }
}
