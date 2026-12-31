package com.example.services

import android.graphics.Bitmap
import android.graphics.Color
import com.example.domain.usecase.DocumentIdCardPolicy
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * Offline ZXing QR generator producing crisp scannable QR codes containing ONLY
 * opaque verification tokens (never Aadhaar, PAN, salary, passwords, tokens, or Firestore paths).
 */
object QrCodeGenerator {

    fun encodeToBooleanMatrix(payload: String, sizePx: Int = 256): Array<BooleanArray> {
        require(DocumentIdCardPolicy.validateQrPayloadNoSensitiveData(payload)) {
            "Refusing to encode QR code containing disallowed or sensitive content."
        }
        val writer = QRCodeWriter()
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 1,
        )
        val matrix = writer.encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        return Array(matrix.height) { y ->
            BooleanArray(matrix.width) { x -> matrix.get(x, y) }
        }
    }

    fun generateBitmap(payload: String, sizePx: Int = 384): Bitmap {
        require(DocumentIdCardPolicy.validateQrPayloadNoSensitiveData(payload)) {
            "Refusing to encode QR code containing disallowed or sensitive content."
        }
        val writer = QRCodeWriter()
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 1,
        )
        val bitMatrix = writer.encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val width = bitMatrix.width
        val height = bitMatrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = if (bitMatrix.get(x, y)) Color.rgb(11, 37, 69) else Color.WHITE
            }
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }
}
