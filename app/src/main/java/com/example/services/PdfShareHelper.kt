package com.example.services

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Android-native secure PDF/CSV export, FileProvider sharing, and viewer helper.
 * Zero broad storage permissions; never writes to public external storage without SAF consent.
 */
object PdfShareHelper {

    private const val DIR_SLIPS = "salary_slips"
    private const val DIR_REPORTS = "payroll_reports"

    fun sanitizeFileName(raw: String, fallback: String = "document.pdf"): String {
        val cleaned = raw.trim()
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .replace(Regex("\\.{2,}"), ".")
            .trimStart('.')
            .take(96)
        return cleaned.ifBlank { fallback }
    }

    internal fun resolveConfinedFile(baseDir: File, rawFileName: String, fallback: String = "document.pdf"): File {
        val safeName = sanitizeFileName(rawFileName, fallback)
        val candidate = File(baseDir, safeName)
        val baseCanonical = baseDir.canonicalPath
        val targetCanonical = candidate.canonicalPath
        require(targetCanonical.startsWith(baseCanonical + File.separator)) {
            "Invalid export file path."
        }
        return candidate
    }

    fun writeSecureCacheFile(
        context: Context,
        bytes: ByteArray,
        fileName: String,
        isReport: Boolean = false,
    ): File {
        require(bytes.isNotEmpty()) { "Cannot share or save an empty file." }
        val dir = File(context.cacheDir, if (isReport) DIR_REPORTS else DIR_SLIPS).apply { mkdirs() }
        // Opportunistic cleanup of stale temporary files older than 24h
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.lastModified() < cutoff) f.delete()
        }
        val target = resolveConfinedFile(dir, fileName)
        val tmp = resolveConfinedFile(dir, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
        return target
    }

    fun contentUriForFile(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun writeBytesToSafUri(context: Context, uri: Uri, bytes: ByteArray): Result<Unit> = runCatching {
        require(bytes.isNotEmpty()) { "Cannot save empty file." }
        val out = context.contentResolver.openOutputStream(uri)
            ?: error("Unable to open selected save location.")
        out.use { it.write(bytes); it.flush() }
    }

    fun shareFileViaSharesheet(
        context: Context,
        file: File,
        mimeType: String,
        chooserTitle: String,
    ): Result<Unit> = runCatching {
        require(file.exists() && file.length() > 0L) { "File is incomplete or missing." }
        val uri = contentUriForFile(context, file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun openPdfViewer(context: Context, file: File): Result<Unit> = runCatching {
        require(file.exists() && file.length() > 0L) { "PDF file is incomplete or missing." }
        val uri = contentUriForFile(context, file)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(viewIntent)
        } catch (_: ActivityNotFoundException) {
            error("No PDF viewer app found on this device. Please install a PDF viewer or save the PDF.")
        }
    }

    fun writeReportCacheFile(
        context: Context,
        bytes: ByteArray,
        fileName: String,
    ): File {
        require(bytes.isNotEmpty()) { "Cannot share or save an empty file." }
        val dir = File(context.cacheDir, com.example.models.ReportConstants.EXPORT_CACHE_DIR).apply { mkdirs() }
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.lastModified() < cutoff) f.delete()
        }
        val target = resolveConfinedFile(dir, fileName, fallback = "report.pdf")
        val tmp = resolveConfinedFile(dir, "${target.name}.tmp", fallback = "report.pdf.tmp")
        tmp.writeBytes(bytes)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
        return target
    }

    fun openFileWithViewer(
        context: Context,
        file: File,
        mimeType: String,
        missingAppMessage: String = "No compatible app found to open this file. Please save or share it instead.",
    ): Result<Unit> = runCatching {
        require(file.exists() && file.length() > 0L) { "Exported file is incomplete or missing." }
        val uri = contentUriForFile(context, file)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(viewIntent)
        } catch (_: ActivityNotFoundException) {
            error(missingAppMessage)
        }
    }
}
