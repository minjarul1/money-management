package com.moneymanager.app.util

import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

fun Double.tk(): String = String.format(Locale.US, "%,.2f", this)

fun today(): Long = LocalDate.now().toEpochDay()

private val DAY_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.US)

fun dayString(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(DAY_FMT)

fun timeString(ts: Long): String = SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(Date(ts))
