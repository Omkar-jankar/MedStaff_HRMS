package com.example.utils

import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DateTimeUtils {
    private const val DISPLAY_PATTERN = "dd MMM yyyy, HH:mm"

    fun formatTimestamp(timestamp: Timestamp?, locale: Locale = Locale.ENGLISH): String {
        val date = timestamp?.toDate() ?: return "--"
        val formatter = SimpleDateFormat(DISPLAY_PATTERN, locale)
        formatter.timeZone = TimeZone.getDefault()
        return formatter.format(date)
    }

    fun formatEpochMillis(epochMillis: Long, locale: Locale = Locale.ENGLISH): String {
        val formatter = SimpleDateFormat(DISPLAY_PATTERN, locale)
        formatter.timeZone = TimeZone.getDefault()
        return formatter.format(Date(epochMillis))
    }

    fun formatBytesAsMb(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024L * 1024L)
        return "$mb MB"
    }
}
