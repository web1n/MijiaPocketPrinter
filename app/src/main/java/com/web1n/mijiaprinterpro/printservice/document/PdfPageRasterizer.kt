package com.web1n.mijiaprinterpro.printservice.document

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.min

internal class PdfPageRasterizer private constructor(
    private val descriptor: ParcelFileDescriptor,
    private val temporaryPdf: File,
) : Closeable {
    private val renderer = PdfRenderer(descriptor)
    val pageCount: Int
        get() {
            return renderer.pageCount
        }

    fun renderPage(pageIndex: Int): ByteArray {
        val bitmap = createOutputBitmap()
        try {
            renderIntoBitmap(pageIndex, bitmap)
            return encodeJpeg(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    private fun createOutputBitmap(): Bitmap {
        val bitmap = Bitmap.createBitmap(OUTPUT_WIDTH, OUTPUT_HEIGHT, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        return bitmap
    }

    private fun renderIntoBitmap(pageIndex: Int, bitmap: Bitmap) {
        renderer.openPage(pageIndex).use { page ->
            if (DEBUG) Log.d(TAG, "Rendering PDF page ${pageIndex + 1} ${page.width}x${page.height}")
            page.render(
                bitmap,
                Rect(0, 0, OUTPUT_WIDTH, OUTPUT_HEIGHT),
                pageTransform(page.width, page.height),
                PdfRenderer.Page.RENDER_MODE_FOR_PRINT,
            )
        }
    }

    private fun pageTransform(pageWidth: Int, pageHeight: Int): Matrix {
        val landscape = pageWidth > pageHeight
        val orientedWidth = if (landscape) pageHeight else pageWidth
        val orientedHeight = if (landscape) pageWidth else pageHeight
        val scale = min(
            OUTPUT_WIDTH.toFloat() / orientedWidth,
            OUTPUT_HEIGHT.toFloat() / orientedHeight,
        )
        val left = (OUTPUT_WIDTH - orientedWidth * scale) / 2f
        val top = (OUTPUT_HEIGHT - orientedHeight * scale) / 2f
        val values = if (landscape) {
            floatArrayOf(
                0f, scale, left,
                -scale, 0f, top + pageWidth * scale,
                0f, 0f, 1f,
            )
        } else {
            floatArrayOf(
                scale, 0f, left,
                0f, scale, top,
                0f, 0f, 1f,
            )
        }
        return Matrix().apply { setValues(values) }
    }

    private fun encodeJpeg(bitmap: Bitmap): ByteArray {
        return ByteArrayOutputStream().use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                "Unable to encode rendered page as JPEG"
            }
            output.toByteArray()
        }
    }

    override fun close() {
        try {
            renderer.close()
        } finally {
            runCatching { descriptor.close() }
            temporaryPdf.delete()
        }
    }

    companion object {
        private const val DEBUG = true
        private val TAG = PdfPageRasterizer::class.java.simpleName
        private const val OUTPUT_WIDTH = 1040
        private const val OUTPUT_HEIGHT = 1560
        private const val JPEG_QUALITY = 94

        fun create(context: Context, sourceDescriptor: ParcelFileDescriptor): PdfPageRasterizer {
            val temporaryPdf = try {
                File.createTempFile("mijia-print-", ".pdf", context.cacheDir)
            } catch (error: Exception) {
                runCatching { sourceDescriptor.close() }
                throw error
            }
            var seekableDescriptor: ParcelFileDescriptor? = null
            try {
                ParcelFileDescriptor.AutoCloseInputStream(sourceDescriptor).use { input ->
                    FileOutputStream(temporaryPdf).use { output ->
                        input.copyTo(output)
                    }
                }
                val openedDescriptor = ParcelFileDescriptor.open(
                    temporaryPdf,
                    ParcelFileDescriptor.MODE_READ_ONLY,
                )
                seekableDescriptor = openedDescriptor
                val rasterizer = PdfPageRasterizer(openedDescriptor, temporaryPdf)
                seekableDescriptor = null
                return rasterizer
            } catch (error: Exception) {
                runCatching { seekableDescriptor?.close() }
                runCatching { sourceDescriptor.close() }
                temporaryPdf.delete()
                if (error is IOException) {
                    throw error
                }
                throw IOException("Unable to prepare a seekable PDF document", error)
            }
        }
    }
}
