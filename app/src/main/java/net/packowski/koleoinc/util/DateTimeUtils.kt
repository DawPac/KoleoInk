package net.packowski.koleoinc.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

// ============================================================
// Date formatting utilities
// ============================================================

private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val dateFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)

fun Instant.formatTime(): String =
    atZone(ZoneId.systemDefault()).format(timeFormatter)

fun Instant.formatDate(): String =
    atZone(ZoneId.systemDefault()).format(dateFormatter.withLocale(Locale.getDefault()))
