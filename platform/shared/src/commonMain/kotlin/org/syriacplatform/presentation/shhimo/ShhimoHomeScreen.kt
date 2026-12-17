package org.syriacplatform.presentation.shhimo

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.syriacplatform.presentation.components.glass.GlassFloatingToolbar
import org.syriacplatform.presentation.components.glass.GlassSurface
import org.syriacplatform.presentation.search.SearchEntryButton
import org.syriacplatform.presentation.theme.LiturgicalFontFamilies
import org.syriacplatform.resources.*

internal data class ShhimoHomeDay(val id: Long, val name: String)

private val CoverGold = Color(0xFFC5A05D)
private val CoverTodayGold = Color(0xFFF1D79E)
private val CoverTodayGlow = Color(0x66E8BD72)
private val CoverWine = Color(0xFF4D1121)
private val CoverHeadingExtraGap = 14.dp
private const val CoverBookName = "ܫܚܝܡܐ"
private const val CoverTitle = "ܨ̈ܠܰܘܳܬܳܐ ܕܝܰܘ̈ܡܳܬܳܐ ܫܚܺܝ̈ܡܶܐ ܕܫܰܒܬܳܐ"
private const val CoverSubtitle = "ܠܦܽܘܬ ܥܝܳܕܳܐ ܕܥܺܕܬܳܐ ܩܰܕܺܝܫܬܳܐ ܕܰܐܢܛܝܳܘܟܺܝܰܐ ܕܣܽܘܪ̈ܝܳܝܶܐ"

/** Independent book-cover home presentation; content and navigation are supplied by the caller. */
@Composable
internal fun ShhimoHomeScreen(
    days: List<ShhimoHomeDay>,
    loading: Boolean,
    errorMessage: String?,
    onSelectDay: (Long) -> Unit,
    modifier: Modifier = Modifier,
    settings: @Composable () -> Unit = {},
    qintoSelector: @Composable () -> Unit = {},
    serviceControl: @Composable () -> Unit = {},
    onSearch: (() -> Unit)? = null
) {
    val todayId = rememberCurrentCivilWeekdayId()
    Box(modifier.fillMaxSize().background(CoverWine)) {
        Image(
            painter = painterResource(Res.drawable.shhimo_home_velvet),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize()
        )
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 6.dp)) {
            val viewportHeight = maxHeight
            val viewportWidth = maxWidth
            val landscape = viewportWidth > viewportHeight
            val density = LocalDensity.current
            var toolbarHeightPx by remember { mutableIntStateOf(0) }
            val toolbarHeight = with(density) { toolbarHeightPx.toDp() }
            val side = minOf(viewportWidth, 420.dp)
            val wheelWidth = if (landscape) minOf(viewportWidth, 760.dp) else side
            val wheelHeight = if (landscape) (viewportHeight - toolbarHeight - 4.dp).coerceAtLeast(1.dp) else side
            val font = LiturgicalFontFamilies.syriac()
            val measure = rememberTextMeasurer()
            val baseStyle = TextStyle(
                fontFamily = font,
                color = CoverGold,
                textAlign = TextAlign.Center,
                textDirection = TextDirection.Rtl
            )
            val bookStyle = baseStyle.copy(fontSize = 44.sp, lineHeight = 54.sp)
            val titleStyle = baseStyle.copy(fontSize = 28.sp, lineHeight = 37.sp)
            val subtitleStyle = baseStyle.copy(fontSize = 19.sp, lineHeight = 27.sp)
            val labels = days.map { day ->
                day.copy(name = day.name.takeIf { text ->
                    text.any { it in '\u0700'..'\u074F' } &&
                        text.none { it in 'A'..'Z' || it in 'a'..'z' || it in '\u0600'..'\u06FF' }
                } ?: dayLabel(day.id))
            }
            var layout: ShhimoWheelLayout? = null
            var dayStyle = baseStyle.copy(fontSize = 24.sp, lineHeight = 32.sp)
            val sizes = if (density.fontScale <= 1.25f) listOf(24, 22, 20) else listOf(24)
            for (size in sizes) {
                val style = baseStyle.copy(fontSize = size.sp, lineHeight = (size + 8).sp)
                val measured = labels.map { day ->
                    val text = measure.measure(
                        AnnotatedString(day.name), style = style, softWrap = false, maxLines = 1
                    ).size
                    with(density) {
                        ShhimoWheelLabel(
                            day.id,
                            maxOf(48f, text.width.toDp().value + 6f),
                            maxOf(48f, text.height.toDp().value + 4f)
                        )
                    }
                }
                val candidate = if (landscape) {
                    planShhimoLandscapeWheel(wheelWidth.value, wheelHeight.value, measured)
                } else planShhimoWheel(side.value, measured)
                if (candidate != null) {
                    layout = candidate
                    dayStyle = style
                    break
                }
            }
            val textWidth = (viewportWidth - 16.dp).coerceAtLeast(1.dp)
            val textConstraints = Constraints(maxWidth = with(density) { textWidth.roundToPx() })
            fun measuredHeight(text: String, style: TextStyle): Dp = with(density) {
                measure.measure(AnnotatedString(text), style, constraints = textConstraints).size.height.toDp()
            }
            val wheel = layout
            val showSubtitle = wheel != null && viewportHeight >= toolbarHeight +
                measuredHeight(CoverBookName, bookStyle) + CoverHeadingExtraGap + measuredHeight(CoverTitle, titleStyle) +
                side + measuredHeight(CoverSubtitle, subtitleStyle) + 36.dp

            // The wheel is a full viewport item in landscape. Starting at item 1
            // focuses the seven days instead of the preceding book title. Both
            // inscriptions remain reachable by scrolling in either direction.
            if (landscape) {
                val listState = rememberLazyListState(initialFirstVisibleItemIndex = 1)
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    item(key = "title") {
                        Column(
                            Modifier.fillMaxWidth().padding(top = toolbarHeight + 12.dp, bottom = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CoverHeading(bookStyle, titleStyle)
                        }
                    }
                    item(key = "wheel") {
                        if (wheel != null) {
                            Box(
                                Modifier.fillMaxWidth().height(viewportHeight).padding(top = toolbarHeight),
                                contentAlignment = Alignment.Center
                            ) {
                                CoverWheel(wheel, labels, dayStyle, wheelWidth, wheelHeight, todayId, onSelectDay)
                            }
                        } else {
                            Column(
                                Modifier.fillMaxWidth().heightIn(min = viewportHeight)
                                    .padding(top = toolbarHeight + 8.dp, bottom = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CoverCenterFallback(labels, dayStyle, loading, errorMessage,
                                    minOf(side * 0.45f, 160.dp), todayId, onSelectDay)
                            }
                        }
                    }
                    item(key = "subtitle") {
                        Text(CoverSubtitle, style = subtitleStyle,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 24.dp))
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = viewportHeight)
                        .padding(top = toolbarHeight + 8.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
                ) {
                    CoverHeading(bookStyle, titleStyle)
                    if (wheel != null) {
                        CoverWheel(wheel, labels, dayStyle, side, side, todayId, onSelectDay)
                    } else {
                        CoverCenterFallback(labels, dayStyle, loading, errorMessage,
                            minOf(side * 0.45f, 160.dp), todayId, onSelectDay)
                    }
                    if (showSubtitle) {
                        Text(CoverSubtitle, style = subtitleStyle,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp))
                    }
                }
            }

            // Draw only the floating controls over the scroll viewport; do not
            // reserve a solid/clipped strip above the content.
            Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .onSizeChanged { toolbarHeightPx = it.height }) {
                GlassFloatingToolbar {
                    GlassSurface(shape = RoundedCornerShape(24.dp)) { qintoSelector() }
                    GlassSurface(shape = RoundedCornerShape(24.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            serviceControl()
                            onSearch?.let { SearchEntryButton(it) }
                        }
                    }
                }
                settings()
            }
        }
    }
}

@Composable
private fun CoverHeading(bookStyle: TextStyle, titleStyle: TextStyle) {
    Text(CoverBookName, style = bookStyle,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = CoverHeadingExtraGap))
    Text(CoverTitle, style = titleStyle, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp))
}

@Composable
private fun CoverWheel(
    wheel: ShhimoWheelLayout,
    labels: List<ShhimoHomeDay>,
    dayStyle: TextStyle,
    width: Dp,
    height: Dp,
    todayId: Long,
    onSelectDay: (Long) -> Unit
) {
    Box(Modifier.size(width, height).semantics { isTraversalGroup = true },
        contentAlignment = Alignment.Center) {
        HomeMedallion(Modifier.size(wheel.iconDiameter.dp))
        for (position in wheel.labels) {
            val day = labels.first { it.id == position.dayId }
            HomeDayButton(
                day, dayStyle, { onSelectDay(day.id) },
                Modifier.align(Alignment.Center)
                    .absoluteOffset(position.x.dp, position.y.dp)
                    .rotate(position.rotation)
                    .size(position.width.dp, position.height.dp),
                singleLine = true,
                isToday = day.id == todayId
            )
        }
    }
}

@Composable
private fun CoverCenterFallback(
    labels: List<ShhimoHomeDay>,
    style: TextStyle,
    loading: Boolean,
    errorMessage: String?,
    iconSize: Dp,
    todayId: Long,
    onSelectDay: (Long) -> Unit
) {
    HomeMedallion(Modifier.size(iconSize))
    if (loading || errorMessage != null || labels.isEmpty()) {
        Text(errorMessage ?: if (loading) stringResource(Res.string.loading)
            else stringResource(Res.string.shhimo_no_days),
            color = CoverGold, textAlign = TextAlign.Center, modifier = Modifier.padding(12.dp))
    } else {
        Column(Modifier.fillMaxWidth().semantics { isTraversalGroup = true },
            horizontalAlignment = Alignment.CenterHorizontally) {
            labels.forEach { day ->
                HomeDayButton(day, style, { onSelectDay(day.id) },
                    Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).padding(horizontal = 8.dp),
                    singleLine = false,
                    isToday = day.id == todayId)
            }
        }
    }
}

@Composable
private fun HomeMedallion(modifier: Modifier) {
    Image(
        painter = painterResource(Res.drawable.shhimo_home_medallion),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier
    )
}

@Composable
private fun HomeDayButton(
    day: ShhimoHomeDay,
    style: TextStyle,
    onClick: () -> Unit,
    modifier: Modifier,
    singleLine: Boolean,
    isToday: Boolean
) {
    val localizedName = stringResource(when (day.id) {
        1L -> Res.string.shhimo_day_sunday
        2L -> Res.string.shhimo_day_monday
        3L -> Res.string.shhimo_day_tuesday
        4L -> Res.string.shhimo_day_wednesday
        5L -> Res.string.shhimo_day_thursday
        6L -> Res.string.shhimo_day_friday
        else -> Res.string.shhimo_day_saturday
    })
    val todayDescription = if (isToday) stringResource(Res.string.shhimo_today) else null
    val density = LocalDensity.current
    val displayStyle = if (isToday) style.copy(
        color = CoverTodayGold,
        shadow = Shadow(CoverTodayGlow, Offset.Zero, with(density) { 3.dp.toPx() })
    ) else style
    Box(
        modifier = modifier.semantics {
            contentDescription = localizedName
            if (todayDescription != null) stateDescription = todayDescription
            traversalIndex = day.id.toFloat()
        }.clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = day.name,
            style = displayStyle,
            softWrap = !singleLine,
            maxLines = if (singleLine) 1 else Int.MAX_VALUE,
            modifier = Modifier.clearAndSetSemantics {}
        )
    }
}
