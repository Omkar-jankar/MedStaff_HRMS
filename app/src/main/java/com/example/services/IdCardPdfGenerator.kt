package com.example.services

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import com.example.domain.usecase.DocumentIdCardPolicy
import com.example.models.Employee
import com.example.models.EmployeeIdCard
import com.example.models.Hospital
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream

/**
 * Generates a print-ready 2-page (Front & Back) CR80-proportioned Digital Employee ID Card PDF
 * using native Android `PdfDocument` (supports English & Marathi Unicode via system typeface).
 * Zero hardcoded hospital or employee sample data.
 */
object IdCardPdfGenerator {
    // CR80 landscape ratio scaled to crisp vector/text PDF points (1 pt = 1/72 in): 243x153 -> x2 = 486x306
    const val CARD_WIDTH_PT = 486
    const val CARD_HEIGHT_PT = 306

    private val NAVY = Color.rgb(11, 37, 69)
    private val CYAN = Color.rgb(0, 180, 216)
    private val SLATE = Color.rgb(71, 85, 105)
    private val LIGHT_BG = Color.rgb(245, 248, 252)
    private val BORDER = Color.rgb(203, 213, 225)
    private val AMBER_BG = Color.rgb(254, 243, 199)
    private val AMBER_FG = Color.rgb(146, 64, 14)

    data class CardRenderData(
        val hospital: Hospital,
        val employee: Employee,
        val departmentName: String,
        val designationName: String,
        val idCard: EmployeeIdCard,
    )

    fun writePdf(
        context: Context,
        data: CardRenderData,
        outputStream: OutputStream,
    ) {
        val pdf = PdfDocument()
        try {
            val hospitalLogo = decodeLocalImage(context, data.hospital.logoUri, 128)
            val employeePhoto = decodeLocalImage(context, data.employee.profilePhotoLocalUri, 180)
            val qrBitmap = runCatching {
                QrCodeGenerator.generateBitmap(data.idCard.qrPayload, 240)
            }.getOrNull()

            // Page 1: Front
            val frontInfo = PdfDocument.PageInfo.Builder(CARD_WIDTH_PT, CARD_HEIGHT_PT, 1).create()
            val frontPage = pdf.startPage(frontInfo)
            drawFront(frontPage.canvas, data, hospitalLogo, employeePhoto)
            pdf.finishPage(frontPage)

            // Page 2: Back
            val backInfo = PdfDocument.PageInfo.Builder(CARD_WIDTH_PT, CARD_HEIGHT_PT, 2).create()
            val backPage = pdf.startPage(backInfo)
            drawBack(backPage.canvas, data, qrBitmap)
            pdf.finishPage(backPage)

            pdf.writeTo(outputStream)
            outputStream.flush()
        } finally {
            pdf.close()
        }
    }

    internal fun renderPagesToBitmaps(
        context: Context,
        data: CardRenderData,
    ): Pair<Bitmap, Bitmap> {
        val hospitalLogo = decodeLocalImage(context, data.hospital.logoUri, 128)
        val employeePhoto = decodeLocalImage(context, data.employee.profilePhotoLocalUri, 180)
        val qrBitmap = runCatching {
            QrCodeGenerator.generateBitmap(data.idCard.qrPayload, 240)
        }.getOrNull()

        val frontBitmap = Bitmap.createBitmap(CARD_WIDTH_PT, CARD_HEIGHT_PT, Bitmap.Config.ARGB_8888)
        drawFront(Canvas(frontBitmap), data, hospitalLogo, employeePhoto)

        val backBitmap = Bitmap.createBitmap(CARD_WIDTH_PT, CARD_HEIGHT_PT, Bitmap.Config.ARGB_8888)
        drawBack(Canvas(backBitmap), data, qrBitmap)

        return frontBitmap to backBitmap
    }

    fun writeCachePdfForShare(context: Context, data: CardRenderData): Pair<File, Uri> {
        val dir = File(context.cacheDir, "id_cards").apply { mkdirs() }
        val file = File(dir, DocumentIdCardPolicy.buildIdCardPdfFilename(data.employee.employeeCode))
        FileOutputStream(file).use { writePdf(context, data, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return file to uri
    }

    fun printIdCard(context: Context, data: CardRenderData) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val fileName = DocumentIdCardPolicy.buildIdCardPdfFilename(data.employee.employeeCode)
        val (cachedFile, _) = writeCachePdfForShare(context, data)
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?,
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(fileName)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(2)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out android.print.PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback,
            ) {
                try {
                    FileInputStream(cachedFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(android.print.PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(fileName, adapter, PrintAttributes.Builder().build())
    }

    private fun drawFront(
        canvas: Canvas,
        data: CardRenderData,
        hospitalLogo: Bitmap?,
        employeePhoto: Bitmap?,
    ) {
        val w = CARD_WIDTH_PT.toFloat()
        val h = CARD_HEIGHT_PT.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Card background
        paint.color = LIGHT_BG
        canvas.drawRect(0f, 0f, w, h, paint)

        // Navy Header
        paint.color = NAVY
        canvas.drawRect(0f, 0f, w, 84f, paint)
        // Cyan accent bar
        paint.color = CYAN
        canvas.drawRect(0f, 84f, w, 90f, paint)

        // Hospital Logo (if present)
        val textStartX = if (hospitalLogo != null) {
            val logoRect = RectF(20f, 16f, 72f, 68f)
            canvas.drawBitmap(hospitalLogo, null, logoRect, paint)
            86f
        } else {
            24f
        }

        // Hospital Name + Short Address
        paint.color = Color.WHITE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 18f
        canvas.drawText(data.hospital.name.ifBlank { data.hospital.hospitalCode }.take(34), textStartX, 42f, paint)
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 11f
        paint.color = Color.argb(220, 255, 255, 255)
        val shortAddr = listOfNotNull(
            data.hospital.city.takeIf { it.isNotBlank() },
            data.hospital.state.takeIf { it.isNotBlank() },
        ).joinToString(", ")
        if (shortAddr.isNotBlank()) {
            canvas.drawText(shortAddr.take(44), textStartX, 62f, paint)
        }

        // Photo placeholder / Employee Photo
        val photoRect = RectF(24f, 114f, 134f, 244f)
        paint.color = Color.WHITE
        canvas.drawRoundRect(photoRect, 10f, 10f, paint)
        paint.style = Paint.Style.STROKE
        paint.color = BORDER
        paint.strokeWidth = 2f
        canvas.drawRoundRect(photoRect, 10f, 10f, paint)
        paint.style = Paint.Style.FILL
        if (employeePhoto != null) {
            canvas.drawBitmap(employeePhoto, null, photoRect, paint)
        } else {
            paint.color = NAVY
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 30f
            paint.textAlign = Paint.Align.CENTER
            val initials = data.employee.fullName
                .split(" ")
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString("") { it.first().uppercase() }
                .ifBlank { "ID" }
            canvas.drawText(initials, photoRect.centerX(), photoRect.centerY() + 10f, paint)
            paint.textAlign = Paint.Align.LEFT
        }

        // Employee Details
        val infoX = 156f
        paint.color = NAVY
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 20f
        canvas.drawText(data.employee.fullName.take(28), infoX, 134f, paint)

        paint.color = CYAN
        paint.typeface = Typeface.MONOSPACE
        paint.textSize = 13f
        canvas.drawText(data.employee.employeeCode, infoX, 156f, paint)

        paint.typeface = Typeface.DEFAULT
        drawField(canvas, paint, infoX, 182f, "Department", data.departmentName.ifBlank { "—" })
        drawField(canvas, paint, infoX, 206f, "Designation", data.designationName.ifBlank { "—" })
        drawField(canvas, paint, infoX, 230f, "Joined / Type", "${data.employee.joiningDateIso.ifBlank { "—" }} • ${data.employee.parsedEmploymentType().label}")

        // Footer bar
        paint.color = NAVY
        canvas.drawRect(0f, h - 32f, w, h, paint)
        paint.color = Color.WHITE
        paint.textSize = 10f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("EMPLOYEE IDENTITY CARD • ${if (data.employee.isRecordActive()) "ACTIVE" else "INACTIVE"}", 24f, h - 12f, paint)
    }

    private fun drawBack(canvas: Canvas, data: CardRenderData, qrBitmap: Bitmap?) {
        val w = CARD_WIDTH_PT.toFloat()
        val h = CARD_HEIGHT_PT.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        paint.color = Color.WHITE
        canvas.drawRect(0f, 0f, w, h, paint)

        paint.color = NAVY
        canvas.drawRect(0f, 0f, w, 46f, paint)
        paint.color = CYAN
        canvas.drawRect(0f, 46f, w, 50f, paint)

        paint.color = Color.WHITE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 14f
        canvas.drawText("VERIFICATION & HOSPITAL DETAILS", 24f, 29f, paint)

        // Left: hospital contact & verification instructions
        paint.color = NAVY
        paint.textSize = 14f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(data.hospital.name.ifBlank { data.hospital.hospitalCode }.take(32), 24f, 84f, paint)

        paint.typeface = Typeface.DEFAULT
        paint.color = SLATE
        paint.textSize = 11f
        val addrLine = listOfNotNull(
            data.hospital.address?.takeIf { it.isNotBlank() },
            data.hospital.city.takeIf { it.isNotBlank() },
            data.hospital.state.takeIf { it.isNotBlank() },
        ).joinToString(", ")
        if (addrLine.isNotBlank()) {
            canvas.drawText(addrLine.take(44), 24f, 106f, paint)
        }
        var y = 130f
        data.hospital.officialMobile?.takeIf { it.isNotBlank() }?.let {
            canvas.drawText("Tel: $it", 24f, y, paint); y += 18f
        }
        data.hospital.email?.takeIf { it.isNotBlank() }?.let {
            canvas.drawText("Email: $it", 24f, y, paint); y += 18f
        }
        canvas.drawText("Card Issued: ${data.idCard.issuedAtIso.ifBlank { "—" }}", 24f, y + 6f, paint)
        y += 24f
        data.idCard.validUntilIso?.takeIf { it.isNotBlank() }?.let {
            canvas.drawText("Valid Until: $it", 24f, y + 6f, paint)
        }

        // Honest QR Verification status badge
        val badgeRect = RectF(24f, h - 78f, 286f, h - 38f)
        paint.color = AMBER_BG
        canvas.drawRoundRect(badgeRect, 8f, 8f, paint)
        paint.color = AMBER_FG
        paint.textSize = 10f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("QR Verification: NOT_CONFIGURED", 36f, h - 60f, paint)
        paint.typeface = Typeface.DEFAULT
        canvas.drawText("Token contains no Aadhaar, PAN, or salary data.", 36f, h - 46f, paint)

        // Right: QR Code
        val qrRect = RectF(w - 164f, 76f, w - 24f, 216f)
        paint.style = Paint.Style.STROKE
        paint.color = BORDER
        paint.strokeWidth = 1.5f
        canvas.drawRoundRect(qrRect, 8f, 8f, paint)
        paint.style = Paint.Style.FILL
        if (qrBitmap != null) {
            canvas.drawBitmap(qrBitmap, null, RectF(qrRect.left + 6f, qrRect.top + 6f, qrRect.right - 6f, qrRect.bottom - 6f), paint)
        }
        paint.color = SLATE
        paint.textSize = 9f
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(data.idCard.verificationToken.take(22), qrRect.centerX(), qrRect.bottom + 14f, paint)
        paint.textAlign = Paint.Align.LEFT
    }

    private fun drawField(canvas: Canvas, paint: Paint, x: Float, y: Float, label: String, value: String) {
        paint.color = SLATE
        paint.textSize = 10f
        canvas.drawText(label.uppercase(), x, y - 10f, paint)
        paint.color = NAVY
        paint.textSize = 12f
        canvas.drawText(value.take(36), x, y + 4f, paint)
    }

    private fun decodeLocalImage(context: Context, uriString: String?, targetPx: Int): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        return runCatching {
            val uri = Uri.parse(uriString)
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val bmp = BitmapFactory.decodeStream(stream) ?: return null
                Bitmap.createScaledBitmap(bmp, targetPx, targetPx, true)
            }
        }.getOrNull()
    }
}
