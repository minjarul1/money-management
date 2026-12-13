package com.moneymanager.app.util

import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/** 1,234.50 */
fun Double.tk(): String = String.format(Locale.US, "%,.2f", this)

/** 1,234 when whole, otherwise 1,234.50 (for big headline numbers). */
fun Double.tkShort(): String =
    if (this % 1.0 == 0.0) String.format(Locale.US, "%,.0f", this) else tk()

fun today(): Long = LocalDate.now().toEpochDay()

private val DAY_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.US)
private val DAY_SHORT_FMT = DateTimeFormatter.ofPattern("EEE, dd MMM", Locale.US)

fun dayString(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(DAY_FMT)

fun dayShort(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(DAY_SHORT_FMT)

fun timeString(ts: Long): String = SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(Date(ts))

fun clockString(ts: Long): String = SimpleDateFormat("hh:mm a", Locale.US).format(Date(ts))

fun epochDayOf(ts: Long): Long =
    java.time.Instant.ofEpochMilli(ts).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()

fun startOfDayMillis(epochDay: Long): Long =
    LocalDate.ofEpochDay(epochDay).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

/** First letters of up to two words: "Rahim Uddin" → "RU". */
fun initials(name: String): String =
    name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2)
        .joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
