package com.tutpro.baresip.router.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ParsedWifiQr(
    val ssid: String,
    val password: String,
    val securityType: String = ""
)

object WifiQrParser {

    /**
     * Parses standard Android Wi-Fi Share QR payloads:
     * `WIFI:T:WPA;S:Airtel_5G;P:MyPass\;123;;`
     */
    fun parseWifiPayload(raw: String): ParsedWifiQr? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("WIFI:", ignoreCase = true)) return null
        val body = trimmed.substring(5)

        val fields = mutableMapOf<String, String>()
        val keyBuf = StringBuilder()
        val valBuf = StringBuilder()
        var readingValue = false
        var escaped = false

        for (ch in body) {
            if (escaped) {
                if (readingValue) valBuf.append(ch) else keyBuf.append(ch)
                escaped = false
                continue
            }
            if (ch == '\\') {
                escaped = true
                continue
            }
            if (!readingValue && ch == ':') {
                readingValue = true
                continue
            }
            if (ch == ';') {
                val key = keyBuf.toString().uppercase().trim()
                if (key.isNotEmpty()) {
                    fields[key] = valBuf.toString()
                }
                keyBuf.clear()
                valBuf.clear()
                readingValue = false
                continue
            }
            if (readingValue) valBuf.append(ch) else keyBuf.append(ch)
        }
        val trailingKey = keyBuf.toString().uppercase().trim()
        if (trailingKey.isNotEmpty() && readingValue) {
            fields[trailingKey] = valBuf.toString()
        }

        val password = fields["P"].orEmpty()
        if (password.isEmpty()) return null
        return ParsedWifiQr(
            ssid = fields["S"].orEmpty(),
            password = password,
            securityType = fields["T"].orEmpty()
        )
    }

    suspend fun decodeWifiQrFromUri(context: Context, uri: Uri): Result<ParsedWifiQr> = withContext(Dispatchers.Default) {
        runCatching {
            val bitmap = loadScaledBitmap(context, uri, maxDimension = 1600)
                ?: throw IllegalArgumentException("Could not open the selected image.")
            try {
                val qrText = decodeQrFromBitmap(bitmap)
                    ?: throw IllegalArgumentException("No QR code found in that screenshot. Make sure the full Wi-Fi Share QR is visible.")
                parseWifiPayload(qrText)
                    ?: throw IllegalArgumentException("Found a QR code, but it is not a Wi-Fi Share QR (missing WIFI: password).")
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun loadScaledBitmap(context: Context, uri: Uri, maxDimension: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: return null

        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        var sampleSize = 1
        while ((srcW / sampleSize) > maxDimension || (srcH / sampleSize) > maxDimension) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }

    private fun decodeQrFromBitmap(bitmap: Bitmap): String? {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val hints = mapOf(
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)
        )
        val reader = MultiFormatReader().apply { setHints(hints) }
        val baseSource: LuminanceSource = RGBLuminanceSource(width, height, pixels)

        // Try normal + inverted (handles dark-mode Android Wi-Fi Share screenshots)
        val sources = listOf(baseSource, baseSource.invert())
        for (source in sources) {
            try {
                return reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
            } catch (_: NotFoundException) {
                reader.reset()
            }
            try {
                return reader.decodeWithState(BinaryBitmap(GlobalHistogramBinarizer(source))).text
            } catch (_: NotFoundException) {
                reader.reset()
            }
        }
        return null
    }
}
