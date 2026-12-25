// All dates in the board are local "YYYY-MM-DD" text.
package com.techomato.dailyboard.data

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()
fun now(): LocalDateTime = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
fun LocalDateTime.millis(): Long = toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds()
fun localOf(millis: Long): LocalDateTime = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault())
fun today(): LocalDate = now().date

fun LocalDate.key(): String = toString()
/** A bad or empty key from old data reads as today rather than crashing a screen. */
fun fromKey(k: String): LocalDate = runCatching { LocalDate.parse(k) }.getOrElse { today() }
fun todayKey() = today().key()
fun LocalDate.plusDays(n: Int): LocalDate = plus(n, DateTimeUnit.DAY)
/** The date n days before today (a negative n is in the future). */
fun ago(n: Int): String = today().plusDays(-n).key()
/** n days from today. */
fun dk(n: Int): String = ago(-n)
fun daysBetween(from: String, to: String): Int = fromKey(from).daysUntil(fromKey(to))
val LocalDate.monthNo: Int get() = month.ordinal + 1
/** 0 = Sunday ... 6 = Saturday, the numbering repeats are stored with. */
val LocalDate.sunday0: Int get() = (dayOfWeek.ordinal + 1) % 7
fun monthLength(year: Int, month: Int): Int = LocalDate(year, month, 1).plus(1, DateTimeUnit.MONTH).plus(-1, DateTimeUnit.DAY).day
fun pad(n: Int) = n.toString().padStart(2, '0')
fun hm(t: LocalDateTime) = pad(t.hour) + ":" + pad(t.minute)
/** Minutes after midnight for "HH:MM"; 0 when the text is not a time. */
fun minutesOf(t: String): Int = (t.substringBefore(':').toIntOrNull() ?: 0) * 60 + (t.substringAfter(':', "").toIntOrNull() ?: 0)
fun at(dayKey: String, time: String): LocalDateTime { val m = minutesOf(time); return LocalDateTime(fromKey(dayKey), LocalTime((m / 60).coerceIn(0, 23), (m % 60).coerceIn(0, 59))) }

val WeekdayNames = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
val MonthNames = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
val LocalDate.weekdayName get() = WeekdayNames[dayOfWeek.ordinal]
val LocalDate.monthName get() = MonthNames[month.ordinal]

/** How the phone or browser writes dates and times. Each app sets this at start; tests keep the English fallbacks. */
object DeviceFormat {
    var date: ((LocalDate, String) -> String)? = null
    var time: ((hour: Int, minute: Int) -> String)? = null
}
/** skeleton: the parts wanted, such as "EEEdMMM". The device picks their order and language. */
fun LocalDate.said(skeleton: String, english: String): String = DeviceFormat.date?.invoke(this, skeleton) ?: english
/** A time to read, 12 or 24 hour as the device is set. Stored times stay [hm]. */
fun clock(t: LocalDateTime): String = DeviceFormat.time?.invoke(t.hour, t.minute) ?: hm(t)

/** "Today", "Yesterday", "Tomorrow" or a short weekday and date. */
fun dayLabel(k: String): String = when (k) {
    todayKey() -> "Today"
    ago(1) -> "Yesterday"
    ago(-1) -> "Tomorrow"
    else -> fromKey(k).let { it.said("EEEdMMM", "${it.weekdayName.take(3)}, ${it.day} ${it.monthName.take(3)}") }
}

private fun dayList(rep: String) = rep.drop(1).filter { it in '0'..'6' }.ifEmpty { "0123456" }

/** Whether a repeat whose current date is [from] also falls on the later date [day]. */
fun occursOn(rep: String, from: String, day: String, dom: Int? = null): Boolean {
    if (rep.isEmpty() || day <= from) return false
    val f = fromKey(from)
    val d = fromKey(day)
    if (rep == "d") return true
    if (rep[0] == 'D') return d.sunday0.digitToChar() in dayList(rep)
    if (rep == "w") return f.daysUntil(d) % 7 == 0
    val on = minOf(anchor(from, dom), monthLength(d.year, d.monthNo)) // the 31st falls on the month end in short months
    return if (rep == "m") d.day == on else rep == "y" && d.month == f.month && d.day == on
}

/** The day of month a repeat was set for. [dom] counts only while [k] is a month end that was cut short of it. */
fun anchor(k: String, dom: Int?): Int {
    val d = fromKey(k)
    return if (dom != null && dom > d.day && d.day == monthLength(d.year, d.monthNo)) dom else d.day
}

/** The next occurrence after [k] for "d", "w", "m", "y" or chosen weekdays ("D135"). Month and year steps go to day [dom], or the month end. */
fun addRep(k: String, rep: String, dom: Int? = null): String {
    var d = fromKey(k)
    when {
        rep.startsWith("D") -> {
            val days = dayList(rep)
            do d = d.plusDays(1) while (d.sunday0.digitToChar() !in days)
        }
        rep == "d" -> d = d.plusDays(1)
        rep == "w" -> d = d.plusDays(7)
        else -> {
            val next = d.plus(if (rep == "m") 1 else 12, DateTimeUnit.MONTH) // clamps: 31 Jan -> 28 Feb
            d = LocalDate(next.year, next.monthNo, minOf(dom ?: d.day, monthLength(next.year, next.monthNo)))
        }
    }
    return d.key()
}
