package com.liquidglass.timer.ui.components

import android.Manifest
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.liquidglass.timer.alarm.*
import dev.glassomui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDate = DateTimeFormatter.ofPattern("M/d(E)", Locale.KOREAN)
private fun LocalDate.short() = format(shortDate)

internal fun AlarmPause.pauseLabel(): String =
    if (vacation) "휴가 · " + start.short() + " ~ " + end.short()
    else start.short() + " 건너뛰기"

@Composable
internal fun PauseMenu(
    target: PauseTarget, alarms: List<AlarmItem>, activeId: Long?,
    onApply: (PauseEdit) -> Unit, onCalendar: () -> Unit
) {
    val now = ZonedDateTime.now()
    val next = target.nextSkip(alarms, now, activeId)
    val count = next?.changes(alarms, now, activeId)?.size ?: 0
    if (next != null && count > 0) {
        val date = next.dates.single().start.short()
        SummaryRow("다음 한 번 건너뛰기", Icons.Outlined.SkipNext,
            if (target.group) "$date · ${count}개" else date) { onApply(next) }
        SummaryRow("날짜 선택 · 휴가 모드", Icons.Outlined.CalendarMonth, showDivider = true) { onCalendar() }
    } else {
        Text("켜진 반복 알람만 건너뛸 수 있어요. 진행 중인 알람은 계속 울립니다.",
            style = MaterialTheme.typography.bodyMedium, color = LocalGlassomPalette.current.muted)
    }
    val saved = alarms.filter(target::matches).flatMap { it.pauses }.distinct()
        .filter { it.end >= now.toLocalDate() && (!target.group || it.groupId == target.id) }.sortedBy { it.start }
    for (pause in saved) {
        val remove = PauseEdit(target, setOf(pause), remove = true)
        val canUndo = remove.changes(alarms, now, activeId).isNotEmpty()
        SummaryRow(pause.pauseLabel(), if (pause.vacation) Icons.Outlined.BeachAccess else Icons.Outlined.EventBusy,
            if (canUndo) "취소" else "진행 중", showDivider = true, enabled = canUndo) { onApply(remove) }
    }
}

@Composable
internal fun PauseCalendarSheet(
    target: PauseTarget, alarms: List<AlarmItem>, activeId: Long?,
    onApply: (PauseEdit) -> Unit, onDismiss: () -> Unit
) {
    val palette = LocalGlassomPalette.current
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("alarm_calendar", Context.MODE_PRIVATE) }
    val now = ZonedDateTime.now()
    val today = now.toLocalDate()
    val first = remember { target.nextSkip(alarms, now, activeId)?.dates?.single()?.start ?: today }
    var month by remember { mutableStateOf(YearMonth.from(first)) }
    var vacation by remember { mutableStateOf(false) }
    var days by remember { mutableStateOf(emptySet<LocalDate>()) }
    var start by remember { mutableStateOf<LocalDate?>(null) }
    var end by remember { mutableStateOf<LocalDate?>(null) }
    var focus by remember { mutableStateOf(first) }
    var holidays by remember { mutableStateOf(prefs.getBoolean("holidays", true)) }
    var sourcesOpen by remember { mutableStateOf(false) }
    var granted by remember { mutableStateOf(DeviceCalendar.allowed(context)) }
    var denied by remember { mutableStateOf(false) }
    var selectedIds by remember {
        mutableStateOf(prefs.getStringSet("ids", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet())
    }
    var revision by remember { mutableIntStateOf(0) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        denied = !it
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = DeviceCalendar.allowed(context)
        revision++
    }
    var calendars by remember { mutableStateOf(emptyMap<Long, String>()) }
    var events by remember { mutableStateOf(emptyMap<LocalDate, List<String>>()) }
    var readError by remember { mutableStateOf(false) }
    LaunchedEffect(granted, revision, month, selectedIds, sourcesOpen) {
        events = emptyMap()
        readError = false
        if (!granted || (!sourcesOpen && selectedIds.isEmpty())) return@LaunchedEffect
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val sources = DeviceCalendar.sources(context)
                sources to DeviceCalendar.events(context, month, selectedIds.intersect(sources.keys))
            }
        }
        result.onSuccess { (sources, dates) ->
            calendars = sources
            events = dates
        }.onFailure { readError = true }
    }
    val picks = when {
        !vacation -> days.mapTo(mutableSetOf()) { AlarmPause(it, groupId = target.owner) }
        start != null && end != null -> setOf(AlarmPause(start!!, end!!, target.owner, vacation = true))
        else -> emptySet()
    }
    val edit = PauseEdit(target, picks)
    val changes = edit.changes(alarms, now, activeId)
    val count = changes.size
    val applicable = changes.flatMap { it.pauses }.toSet().intersect(picks)
    val saved = alarms.filter(target::matches).flatMap { it.pauses }
        .filter { !target.group || it.groupId == target.id }
    val focusInfo = if (YearMonth.from(focus) == month) {
        listOfNotNull(if (holidays) KoreanHolidays[focus] else null) + events[focus].orEmpty()
    } else emptyList()
    val summary = when {
        vacation && start == null -> "휴가 첫날을 선택하세요"
        vacation && end == null -> start!!.short() + "부터 · 마지막 날을 선택하세요"
        vacation -> start!!.short() + " ~ " + end!!.short() + "까지 쉬고 자동 복귀"
        days.isEmpty() -> "공휴일도 직접 선택한 날에만 건너뜁니다"
        else -> days.sorted().joinToString(" · ") { it.short() }
    }
    BackHandler(enabled = sourcesOpen) { sourcesOpen = false }
    // Fit seven 44dp targets inside a 360dp viewport, keeping the sheet's 16dp outer margins.
    val gutter = ((LocalConfiguration.current.screenWidthDp - 32 - 7 * 44) / 2).coerceIn(6, 20).dp
    GlassomSheet(visible = true, title = if (sourcesOpen) "캘린더 표시" else "알람 건너뛰기",
        maxHeightFraction = 0.92f, horizontalPadding = gutter, onDismiss = onDismiss,
        footer = {
            if (sourcesOpen) {
                GlassomButton("달력으로 돌아가기", { sourcesOpen = false }, fullWidth = true,
                    variant = GlassomButtonVariant.Primary)
                return@GlassomSheet
            }
            if (focusInfo.isNotEmpty()) Text(focus.short() + " · " + focusInfo.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium, color = palette.accent, maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(summary, style = MaterialTheme.typography.labelLarge, color = palette.ink, maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            val action = when {
                count == 0 && picks.isNotEmpty() -> "해당 날짜에 울릴 반복 알람 없음"
                vacation -> "휴가 설정"
                days.isEmpty() -> "날짜를 선택하세요"
                applicable.size < days.size -> "선택한 날 중 ${applicable.size}일 건너뛰기"
                else -> "${days.size}일 건너뛰기"
            }
            GlassomButton(if (target.group && count > 0) "알람 ${count}개 · $action" else action,
                onClick = { onApply(edit) }, fullWidth = true, enabled = count > 0,
                variant = GlassomButtonVariant.Primary)
        }) {
        if (sourcesOpen) {
            GlassomRow(label = "한국 공휴일") {
                GlassomSwitch(checked = holidays, onCheckedChange = {
                    holidays = it
                    prefs.edit().putBoolean("holidays", it).apply()
                })
            }
            Text("기기에 동기화된 Google·네이버 등의 일정을 점으로 표시합니다. 선택한 캘린더는 읽기 전용입니다.",
                style = MaterialTheme.typography.bodySmall, color = palette.muted)
            when {
                !granted -> {
                    if (denied) Text("권한이 필요합니다. 앱 설정에서 캘린더 읽기를 허용할 수 있어요.",
                        color = palette.muted, style = MaterialTheme.typography.bodySmall)
                    SummaryRow("기기 캘린더 연결", Icons.Outlined.CalendarMonth) {
                        if (denied) context.startActivity(android.content.Intent(
                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:" + context.packageName)))
                        else permission.launch(Manifest.permission.READ_CALENDAR)
                    }
                }
                readError -> Text("기기 캘린더를 읽지 못했습니다", color = palette.danger)
                calendars.isEmpty() -> Text("기기에 동기화된 캘린더가 없습니다", color = palette.muted)
                else -> calendars.forEach { (id, name) ->
                    GlassomRow(label = name, labelMaxLines = 2) {
                        GlassomSwitch(checked = id in selectedIds, onCheckedChange = {
                            selectedIds = if (it) selectedIds + id else selectedIds - id
                            prefs.edit().putStringSet("ids", selectedIds.map { value -> value.toString() }.toSet()).apply()
                        })
                    }
                }
            }
            return@GlassomSheet
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GlassomChoicePill("날짜 선택", !vacation, { vacation = false }, Modifier.weight(1f), compact = true)
            GlassomChoicePill("휴가 모드", vacation, { vacation = true }, Modifier.weight(1f), compact = true)
            GlassomChoicePill("캘린더", false, { sourcesOpen = true }, Modifier.weight(1f), compact = true)
        }
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                if (month > YearMonth.from(today)) {
                    GlassomIconButton("이전 달", { month = month.minusMonths(1) }) {
                        Icon(Icons.Outlined.ChevronLeft, null)
                    }
                } else Spacer(Modifier.size(44.dp))
                Text("${month.year}년 ${month.monthValue}월", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, color = palette.ink)
                GlassomIconButton("다음 달", { month = month.plusMonths(1) }) {
                    Icon(Icons.Outlined.ChevronRight, null)
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                "일월화수목금토".forEach {
                    Text(it.toString(), modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium, color = palette.muted)
                }
            }
            val offset = month.atDay(1).dayOfWeek.value % 7
            repeat((offset + month.lengthOfMonth() + 6) / 7) { week ->
                Row(Modifier.fillMaxWidth()) {
                    repeat(7) { column ->
                        val day = week * 7 + column - offset + 1
                        if (day !in 1..month.lengthOfMonth()) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            val date = month.atDay(day)
                            val holiday = if (holidays) KoreanHolidays[date] else null
                            val marked = events.containsKey(date)
                            val paused = saved.any { date in it }
                            val picked = if (vacation) date == start || date == end else date in days
                            val inside = vacation && start != null && end != null && date in start!!..end!!
                            val bg = when {
                                picked -> palette.accent
                                inside -> palette.progress.copy(alpha = 0.24f)
                                today == date -> palette.progress.copy(alpha = 0.14f)
                                else -> Color.Transparent
                            }
                            val fg = when {
                                picked -> palette.paper
                                holiday != null || column == 0 -> palette.danger
                                column == 6 -> palette.accent
                                else -> palette.ink
                            }
                            Box(Modifier.weight(1f).height(44.dp).semantics {
                                selected = picked || inside
                                contentDescription = listOfNotNull(date.short(), holiday, if (marked) "일정" else null,
                                    if (paused) "건너뛰기 설정됨" else null).joinToString(" ")
                            }.clickable(enabled = date >= today, role = Role.Button) {
                                focus = date
                                when {
                                    !vacation -> days = if (picked) days - date else days + date
                                    start == null || end != null -> { start = date; end = null }
                                    date < start!! -> { end = start; start = date }
                                    else -> end = date
                                }
                            }, contentAlignment = Alignment.Center) {
                                Box(Modifier.size(44.dp).padding(3.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
                                    Text(day.toString(), color = fg.copy(alpha = if (date < today) 0.33f else 1f),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (picked || today == date || holiday != null) FontWeight.Bold else FontWeight.Normal,
                                        textDecoration = if (paused) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                                    if (marked) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp)
                                        .size(4.dp).background(fg, CircleShape))
                                }
                            }
                        }
                    }
                }
            }
        }
        val holidayList = if (!holidays) emptyList() else (1..month.lengthOfMonth()).mapNotNull { d ->
            KoreanHolidays[month.atDay(d)]?.let { "${d}일 $it" }
        }
        if (holidayList.isNotEmpty()) Text(holidayList.joinToString(" · "), color = palette.danger,
            style = MaterialTheme.typography.labelMedium)
        if (holidays && month.year !in KoreanHolidays.years) Text("내장 공휴일은 2026~2027년까지 제공됩니다",
            color = palette.muted, style = MaterialTheme.typography.labelMedium)
    }
}
