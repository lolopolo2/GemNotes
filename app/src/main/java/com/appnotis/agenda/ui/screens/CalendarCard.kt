package com.appnotis.agenda.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.appnotis.agenda.data.Fmt
import com.appnotis.agenda.ui.components.pressScale
import com.appnotis.agenda.ui.components.softShadow
import com.appnotis.agenda.ui.theme.Nx
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private const val MIDDLE = 1200
private val WeekH = 58.dp
private val CellH = 46.dp
private val es = Locale.forLanguageTag("es-ES")
private val monthName = DateTimeFormatter.ofPattern("LLLL", es)
private val monthYear = DateTimeFormatter.ofPattern("LLLL yyyy", es)

private fun monday(d: LocalDate): LocalDate = d.minusDays((d.dayOfWeek.value - 1).toLong())

/**
 * El calendario de Hoy: la semana en una tira que se desliza y, al tocar el mes, el mes entero.
 * Cada día lleva hasta tres puntitos de color con lo que tiene.
 */
@Composable
fun CalendarCard(
    today: LocalDate,
    selected: LocalDate,
    expanded: Boolean,
    marks: (LocalDate) -> List<Color>,
    onSelect: (LocalDate) -> Unit,
    onExpand: (Boolean) -> Unit,
    /** El mes que se está viendo (para leer sus eventos). */
    onMonth: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(26.dp)
    val shownMonth = YearMonth.from(selected)
    Column(
        modifier.fillMaxWidth().softShadow(shape).clip(shape).background(Nx.Card).border(1.dp, Nx.RimTop, shape).padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            val src = remember { MutableInteractionSource() }
            Row(
                Modifier.pressScale(src).clip(RoundedCornerShape(50))
                    .clickable(src, androidx.compose.material3.ripple(), role = Role.Button, onClickLabel = if (expanded) "Ver solo la semana" else "Ver el mes") { onExpand(!expanded) }
                    .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedContent(shownMonth, transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (fadeIn(tween(200)) + slideInVertically { dir * it / 2 }) togetherWith (fadeOut(tween(120)) + slideOutVertically { -dir * it / 2 })
                }, label = "month") { m ->
                    Text(
                        m.format(if (m.year == today.year) monthName else monthYear).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.titleMedium, color = Nx.Text,
                    )
                }
                val flip by animateFloatAsState(if (expanded) 180f else 0f, spring(dampingRatio = 0.6f, stiffness = 400f), label = "chev")
                Icon(Icons.Outlined.ExpandMore, null, tint = Nx.TextDim, modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = flip })
            }
            Spacer(Modifier.weight(1f))
            AnimatedVisibility(selected != today, enter = fadeIn(), exit = fadeOut()) {
                TextButton(onClick = { onSelect(today) }) { Text("Ir a hoy") }
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 2.dp).clearAndSetSemantics { }) {
            listOf("L", "M", "X", "J", "V", "S", "D").forEach {
                Text(it, style = MaterialTheme.typography.labelSmall, color = Nx.TextFaint, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        AnimatedContent(
            expanded,
            transitionSpec = { fadeIn(tween(220, 60)) togetherWith fadeOut(tween(120)) using androidx.compose.animation.SizeTransform { _, _ -> spring(dampingRatio = 0.8f, stiffness = 380f) } },
            label = "mode",
        ) { full ->
            if (full) MonthPager(today, selected, marks, onSelect, onMonth) else WeekPager(today, selected, marks, onSelect, onMonth)
        }
    }
}

@Composable
private fun WeekPager(today: LocalDate, selected: LocalDate, marks: (LocalDate) -> List<Color>, onSelect: (LocalDate) -> Unit, onMonth: (YearMonth) -> Unit) {
    val base = remember(today) { monday(today) }
    fun page(d: LocalDate) = MIDDLE + ChronoUnit.WEEKS.between(base, monday(d)).toInt()
    val pager = rememberPagerState(page(selected)) { MIDDLE * 2 }
    Follow(pager, page(selected)) { p ->
        // Al pasar de semana se queda el mismo día de la semana (o hoy, si es la semana actual).
        val start = base.plusWeeks((p - MIDDLE).toLong())
        onSelect(if (p == MIDDLE) today else start.plusDays((selected.dayOfWeek.value - 1).toLong()))
    }
    LaunchedEffect(selected) { onMonth(YearMonth.from(selected)) }
    HorizontalPager(pager, Modifier.fillMaxWidth().height(WeekH), beyondViewportPageCount = 1) { p ->
        val start = base.plusWeeks((p - MIDDLE).toLong())
        Row(Modifier.fillMaxWidth()) {
            for (i in 0L..6L) DayCell(start.plusDays(i), today, selected, false, WeekH, marks, onSelect, Modifier.weight(1f))
        }
    }
}

@Composable
private fun MonthPager(today: LocalDate, selected: LocalDate, marks: (LocalDate) -> List<Color>, onSelect: (LocalDate) -> Unit, onMonth: (YearMonth) -> Unit) {
    val base = remember(today) { YearMonth.from(today) }
    fun page(d: LocalDate) = MIDDLE + ChronoUnit.MONTHS.between(base, YearMonth.from(d)).toInt()
    fun rows(m: YearMonth) = (m.atDay(1).dayOfWeek.value - 1 + m.lengthOfMonth() + 6) / 7
    val pager = rememberPagerState(page(selected)) { MIDDLE * 2 }
    Follow(pager, page(selected)) { p ->
        val m = base.plusMonths((p - MIDDLE).toLong())
        onSelect(if (m == base) today else m.atDay(1))
    }
    LaunchedEffect(selected) { onMonth(YearMonth.from(selected)) }
    // La tarjeta se ajusta a las semanas del mes que se ve.
    val height by animateDpAsState(CellH * rows(base.plusMonths((pager.targetPage - MIDDLE).toLong())), spring(dampingRatio = 0.85f, stiffness = 380f), label = "h")
    HorizontalPager(pager, Modifier.fillMaxWidth().height(height), verticalAlignment = Alignment.Top) { p ->
        val m = base.plusMonths((p - MIDDLE).toLong())
        val start = monday(m.atDay(1))
        Column(Modifier.fillMaxWidth()) {
            for (r in 0 until rows(m)) Row(Modifier.fillMaxWidth()) {
                for (i in 0..6) {
                    val d = start.plusDays((r * 7 + i).toLong())
                    DayCell(d, today, selected, YearMonth.from(d) != m, CellH, marks, onSelect, Modifier.weight(1f))
                }
            }
        }
    }
}

/** Une el paginador y el día elegido: deslizar cambia el día, y elegir un día lejano mueve la página. */
@Composable
private fun Follow(pager: androidx.compose.foundation.pager.PagerState, target: Int, onSwiped: (Int) -> Unit) {
    val current by rememberUpdatedState(target)
    val swiped by rememberUpdatedState(onSwiped)
    LaunchedEffect(target) { if (pager.currentPage != target) pager.animateScrollToPage(target) }
    LaunchedEffect(pager) {
        var dragged = false
        launch { pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) dragged = true } }
        snapshotFlow { pager.settledPage }.collect { p ->
            if (dragged && p != current) swiped(p)
            dragged = false
        }
    }
}

@Composable
private fun DayCell(
    d: LocalDate, today: LocalDate, selected: LocalDate, faded: Boolean, height: Dp,
    marks: (LocalDate) -> List<Color>, onSelect: (LocalDate) -> Unit, modifier: Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val sel = d == selected
    val src = remember { MutableInteractionSource() }
    val bg by animateColorAsState(if (sel) cs.primary else if (d == today) cs.primaryContainer else Color.Transparent, tween(200), label = "bg")
    val pop by animateFloatAsState(if (sel) 1f else 0.9f, spring(dampingRatio = 0.45f, stiffness = 500f), label = "pop")
    val dots = marks(d)
    Column(
        modifier.height(height).pressScale(src, 0.85f)
            .clickable(src, indication = null, role = Role.Button) {
                if (!sel) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(d)
            }
            .semantics {
                this.selected = sel
                contentDescription = Fmt.longDate(d) + if (dots.isEmpty()) "" else ", con cosas apuntadas"
            },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(34.dp).graphicsLayer { scaleX = pop; scaleY = pop }.clip(CircleShape).background(bg),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "${d.dayOfMonth}", style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (sel || d == today) FontWeight.SemiBold else FontWeight.Normal,
                color = when {
                    sel -> cs.onPrimary
                    d == today -> cs.onPrimaryContainer
                    faded -> Nx.TextFaint.copy(alpha = 0.4f)
                    d.dayOfWeek.value >= 6 -> Nx.TextDim
                    else -> Nx.Text
                },
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
        Row(Modifier.height(8.dp).graphicsLayer { alpha = if (faded) 0.4f else 1f }, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            dots.take(3).forEach { Box(Modifier.size(5.dp).clip(CircleShape).background(it)) }
        }
    }
}
