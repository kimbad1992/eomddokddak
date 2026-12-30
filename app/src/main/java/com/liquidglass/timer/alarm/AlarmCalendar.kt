package com.liquidglass.timer.alarm

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

/** Korean civil holidays, from the annual KASA calendar announcements and the April 2026 amendment. */
object KoreanHolidays {
    val years = 2026..2027
    private val names = buildMap<LocalDate, String> {
        for (year in years) {
            fun day(month: Int, day: Int, name: String) { put(LocalDate.of(year, month, day), name) }
            fun holidayBreak(month: Int, date: Int, name: String) {
                day(month, date - 1, "$name 연휴")
                day(month, date, name)
                day(month, date + 1, "$name 연휴")
            }
            day(1, 1, "신정")
            day(3, 1, "삼일절")
            day(5, 1, "노동절")
            day(5, 5, "어린이날")
            day(6, 6, "현충일")
            day(7, 17, "제헌절")
            day(8, 15, "광복절")
            day(10, 3, "개천절")
            day(10, 9, "한글날")
            day(12, 25, "성탄절")
            when (year) {
                2026 -> {
                    holidayBreak(2, 17, "설날")
                    day(3, 2, "삼일절 대체공휴일")
                    day(5, 24, "부처님오신날")
                    day(5, 25, "부처님오신날 대체공휴일")
                    day(6, 3, "전국동시지방선거")
                    day(8, 17, "광복절 대체공휴일")
                    holidayBreak(9, 25, "추석")
                    day(10, 5, "개천절 대체공휴일")
                }
                2027 -> {
                    holidayBreak(2, 7, "설날")
                    day(2, 9, "설날 대체공휴일")
                    day(5, 3, "노동절 대체공휴일")
                    day(5, 13, "부처님오신날")
                    day(7, 19, "제헌절 대체공휴일")
                    day(8, 16, "광복절 대체공휴일")
                    holidayBreak(9, 15, "추석")
                    day(10, 4, "개천절 대체공휴일")
                    day(10, 11, "한글날 대체공휴일")
                    day(12, 27, "성탄절 대체공휴일")
                }
            }
        }
    }
    operator fun get(date: LocalDate): String? = names[date]
}

/** CalendarContract stores all-day boundaries in UTC and the event end is exclusive. */
fun calendarEventDays(month: YearMonth, begin: Long, end: Long, allDay: Boolean, zone: ZoneId): List<LocalDate> {
    val clock = if (allDay) ZoneOffset.UTC else zone
    val first = maxOf(month.atDay(1), Instant.ofEpochMilli(begin).atZone(clock).toLocalDate())
    val last = minOf(month.atEndOfMonth(), Instant.ofEpochMilli(if (end > begin) end - 1 else begin)
        .atZone(clock).toLocalDate())
    return generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }.toList()
}
