package com.tappyai.app.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tappyai.app.R
import com.tappyai.app.chat.plan.PlanArea
import com.tappyai.app.chat.plan.PlanCardView
import com.tappyai.app.chat.plan.PlanDish
import com.tappyai.app.chat.plan.PlanImageManifest
import com.tappyai.app.chat.plan.PlanMarkdownLabels
import com.tappyai.app.chat.plan.PlanStay
import com.tappyai.app.chat.plan.planCardViewOf
import com.tappyai.app.chat.plan.planExtrasOf
import com.tappyai.app.chat.plan.planFactsLine
import com.tappyai.app.chat.plan.planImageRepository
import com.tappyai.app.chat.plan.planMarkdown
import com.tappyai.app.share.ShareArtifactBuilder
import com.tappyai.app.share.TappyShareSheet
import com.tappyai.core.designsystem.component.TappyImage
import java.util.Locale

/**
 * The plan card, drawn like iOS `ItineraryBlock` (mockup v206 itinerary, owner 07/12: follow iOS):
 *  - the hero: «HÀNH TRÌNH», the title, the tagline, pills (days · stops · destination · people · budget), the highlight themes and what the plan assumed;
 *  - the tabs: Tất cả · Ngày n · Dự toán (the budget tab only when the server sent cost lines);
 *  - the numbered timeline (stops are numbered through the whole plan), each stop with its time, price, picture, words, address, Bản đồ / Đặt ngay;
 *  - the budget table (the server's lines and its own total, nothing added here);
 *  - stays and dishes under the card; «Xem tất cả mẹo» (a sheet), «Tải PDF» and «Chia sẻ».
 * What is shown is decided in [planCardViewOf] (pure, unit-tested); this file only draws. No sum is made here, no tip is written here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripPlanCard(plan: TappyPlan, modifier: Modifier = Modifier, planJson: String? = null, stopPictures: Map<String, String> = emptyMap()) {
    val context = LocalContext.current
    val view = remember(plan, stopPictures) { com.tappyai.app.chat.subject.SubjectRules.withStopPictures(planCardViewOf(plan), stopPictures) }
    val manifest = rememberPlanImageManifest()
    val extras = remember(plan) { planExtrasOf(plan) }
    val costLines = remember(plan) { plan.costBreakdown?.filterValues { it.isNotBlank() }.orEmpty() }
    val total = remember(plan) { com.tappyai.app.chat.PlanPrice.amount(plan.budgetTotal) }
    val hasBudgetTab = costLines.isNotEmpty() || total != null
    val tips = remember(plan) { planTips(plan) }
    val stopCount = view.days.sumOf { it.stops.size }

    var shareOpen by remember(plan) { mutableStateOf(false) }
    var tipsOpen by remember(plan) { mutableStateOf(false) }
    var tab by remember(plan) { mutableIntStateOf(TAB_ALL) }
    if (shareOpen) {
        val artifact = remember(plan, planJson) { ShareArtifactBuilder.buildPlanArtifact(plan, Locale.getDefault().language, planJson) }
        TappyShareSheet(artifact = artifact, onDismiss = { shareOpen = false }, plan = plan)
    }
    if (tipsOpen) {
        ModalBottomSheet(onDismissRequest = { tipsOpen = false }, containerColor = PlanPal.Card) { TipsSheet(tips) }
    }

    val active = effectiveTab(tab, view.days.size, hasBudgetTab)

    Column(modifier = modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CARD)
                .background(PlanPal.Card)
                .border(1.dp, PlanPal.Line, CARD)
                .testTag("plan_card_v2")
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Hero(view, stopCount, extras.traveler?.let { t -> listOfNotNull(t.party, t.pace).joinToString(" · ") }.orEmpty(), extras.assumptions)
            if (view.days.size > 1 || hasBudgetTab) Tabs(view.days, hasBudgetTab, active) { tab = it }
            when {
                active == TAB_BUDGET -> Budget(costLines, total)
                active == TAB_ALL -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    view.days.forEachIndexed { i, day -> DayView(day, view.days.take(i).sumOf { it.stops.size }, view.area, manifest) }
                }
                else -> view.days.getOrNull(active)?.let { day -> DayView(day, view.days.take(active).sumOf { it.stops.size }, view.area, manifest) }
            }
        }
        if (extras.stays.isNotEmpty()) StaysCard(extras.stays) { url -> openUrl(context, url) }
        if (extras.dishes.isNotEmpty()) DishesCard(extras.dishes)
        Footer(plan, tips.size, onTips = { tipsOpen = true }, onShare = { shareOpen = true })
    }
}

/** -1 = «Tất cả», 0.. = the day at that position, [TAB_BUDGET] = «Dự toán». */
private const val TAB_ALL = -1
private const val TAB_BUDGET = -2

/** The chosen tab kept inside what the plan has (a new answer can shrink it); the first tab when the chosen one is gone (iOS `effectiveTab`). */
internal fun effectiveTab(tab: Int, dayCount: Int, hasBudgetTab: Boolean): Int {
    val first = if (dayCount > 1) TAB_ALL else if (dayCount == 0 && hasBudgetTab) TAB_BUDGET else 0
    return when {
        tab == TAB_ALL -> first
        tab == TAB_BUDGET -> if (hasBudgetTab) TAB_BUDGET else first
        tab in 0 until dayCount -> tab
        else -> first
    }
}

/** «Ngày 1» from «Ngày 1 — Vào phố»: the tab carries the number, the day's header carries the title. */
internal fun dayTabLabel(label: String): String {
    val head = label.split('—', '–', '-', ':').firstOrNull()?.trim().orEmpty()
    return head.ifEmpty { label }
}

/** The day's header: its label, and its title when the label does not already hold it. */
internal fun dayHeader(label: String, title: String?): String {
    val t = title?.trim().orEmpty()
    return if (t.isEmpty() || label.contains(t, ignoreCase = true)) label else "$label — $t"
}

/** The plan's tips as written: the one tied to a place names it, a general one has no place. */
internal fun planTips(plan: TappyPlan): List<Pair<String?, String>> =
    plan.localTips.orEmpty()
        .filter { it.text.isNotBlank() && (it.basis == "tool" || it.basis == "general") }
        .map { (if (it.basis == "tool") it.place?.takeIf { p -> p.isNotBlank() } else null) to it.text }

/** The manifest, loaded once per process; placeholders until it arrives (or when it cannot). */
@Composable
private fun rememberPlanImageManifest(): PlanImageManifest {
    if (LocalInspectionMode.current) return PlanImageManifest.EMPTY
    val context = LocalContext.current
    val repo = remember { planImageRepository(context) }
    LaunchedEffect(repo) { repo.ensureLoaded() }
    val manifest by repo.manifest.collectAsState()
    return manifest
}

private val CARD = RoundedCornerShape(20.dp)
private val INNER = RoundedCornerShape(14.dp)
private val BUTTON = RoundedCornerShape(12.dp)

/** The card's colours (iOS `BlockTheme`), fixed so the card reads the same in both themes. */
private object PlanPal {
    val Card = Color(0xFF0D162B)
    val Inner = Color(0xFF081022)
    val Line = Color(0x1FFFFFFF)
    val Text = Color.White
    val Muted = Color(0xFFA7B0C8)
    val Blue = Color(0xFF1D68FE)
}

/** The placeholder gradient of each area — drawn under a stop picture that has not arrived. */
internal fun PlanArea.placeholder(): Brush = when (this) {
    PlanArea.TRAVEL -> Brush.linearGradient(listOf(Color(0xFF0EA5E9), Color(0xFF1D4ED8), Color(0xFF312E81)))
    PlanArea.FOOD -> Brush.linearGradient(listOf(Color(0xFFF97316), Color(0xFFDB2777), Color(0xFF4C1D95)))
    PlanArea.ENTERTAINMENT -> Brush.linearGradient(listOf(Color(0xFF8B5CF6), Color(0xFFEC4899), Color(0xFF1E1B4B)))
    PlanArea.SHOPPING -> Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFFEF4444), Color(0xFF7C2D12)))
    PlanArea.SPA -> Brush.linearGradient(listOf(Color(0xFF2DD4BF), Color(0xFFA855F7), Color(0xFF1E1B4B)))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hero(view: PlanCardView, stopCount: Int, travelerLine: String, assumptions: List<String>) {
    Column(modifier = Modifier.fillMaxWidth().testTag("plan_hero"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.chat_plan_eyebrow), color = BlockColors.sky, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
        if (view.title.isNotBlank()) Text(view.title, color = PlanPal.Text, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
        view.tagline?.let { Text(it, color = PlanPal.Muted, fontSize = 13.sp, lineHeight = 18.sp) }
        if (travelerLine.isNotBlank()) Text(travelerLine, color = PlanPal.Muted, fontSize = 12.sp)
        val budget = view.overview.firstOrNull { it.kind == PlanCardView.OverviewKind.BUDGET }?.value
        val pills = listOfNotNull(
            view.duration,
            if (stopCount > 0) stringResource(R.string.chat_plan_pdf_stops, stopCount) else null,
            view.destination,
            view.people?.let { stringResource(R.string.chat_plan_v2_people, it) },
            budget,
        )
        if (pills.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            pills.forEach { Pill(it) }
        }
        if (view.highlights.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            view.highlights.forEach { h ->
                Text(
                    h.label, color = PlanPal.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).background(BlockColors.sky.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
        if (assumptions.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().clip(INNER).background(PlanPal.Inner).padding(10.dp).testTag("plan_assumptions"),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(stringResource(R.string.chat_plan_assumed), color = BlockColors.gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                assumptions.forEach { Text("• $it", color = PlanPal.Muted, fontSize = 12.sp, lineHeight = 16.sp) }
            }
        }
    }
}

@Composable
private fun Pill(text: String) {
    Text(
        text, color = PlanPal.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(CircleShape).background(PlanPal.Inner).border(1.dp, PlanPal.Line, CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/** Tất cả · Ngày n · Dự toán; the chosen one is gold. */
@Composable
private fun Tabs(days: List<PlanCardView.Day>, hasBudgetTab: Boolean, active: Int, onPick: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("plan_day_tabs"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (days.size > 1) TabButton(stringResource(R.string.chat_plan_tab_all), active == TAB_ALL, "plan_tab_all") { onPick(TAB_ALL) }
        days.forEachIndexed { i, day ->
            val label = if (day.label.isBlank()) stringResource(R.string.chat_plan_day_fallback, day.number) else dayTabLabel(day.label)
            TabButton(label, active == i, "plan_day_tab_${day.number}") { onPick(i) }
        }
        if (hasBudgetTab) TabButton(stringResource(R.string.chat_plan_tab_budget), active == TAB_BUDGET, "plan_tab_budget") { onPick(TAB_BUDGET) }
    }
}

@Composable
private fun TabButton(title: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Text(
        text = title,
        color = if (selected) BlockColors.onGold else PlanPal.Text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) BlockColors.gold else PlanPal.Inner)
            .then(if (selected) Modifier else Modifier.border(1.dp, PlanPal.Line, CircleShape))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
            .testTag(tag),
    )
}

@Composable
private fun DayView(day: PlanCardView.Day, before: Int, area: PlanArea, manifest: PlanImageManifest) {
    val context = LocalContext.current
    val label = day.label.ifBlank { stringResource(R.string.chat_plan_day_fallback, day.number) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("plan_day_${day.number}")) {
        Text(dayHeader(label, day.title).uppercase(), color = BlockColors.gold, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.4.sp)
        Column {
            day.stops.forEachIndexed { i, stop ->
                StopRow(stop, number = before + i + 1, last = i == day.stops.lastIndex, area = area, manifest = manifest) { url -> openUrl(context, url) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StopRow(stop: PlanCardView.Stop, number: Int, last: Boolean, area: PlanArea, manifest: PlanImageManifest, onOpenUrl: (String) -> Unit) {
    val picture = stop.photoUrl ?: manifest.urlFor(stop.imageKey)
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).testTag("plan_stop"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.width(26.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(PlanPal.Blue), contentAlignment = Alignment.Center) {
                Text("$number", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            if (!last) Box(Modifier.width(2.dp).weight(1f).background(PlanPal.Line))
        }
        Column(modifier = Modifier.weight(1f).padding(bottom = if (last) 0.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (stop.time.isNotBlank()) Text(stop.time, color = BlockColors.sky, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(listOf(stop.emoji, stop.name).filter { it.isNotBlank() }.joinToString(" "), color = PlanPal.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                // a price only for a priced stop (web: the chip shows only when the stop has a price)
                stop.priceLine?.let { Text(it, color = BlockColors.gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.testTag("plan_price")) }
            }
            if (picture != null) StopPicture(picture, area)
            // the description whole: a cut dropped the closing "(chưa xác minh)" caveat
            stop.description?.let { Text(it, color = PlanPal.Muted, fontSize = 13.sp, lineHeight = 18.sp) }
            stop.address?.let { Text(it, color = PlanPal.Muted, fontSize = 12.sp) }
            if (stop.mapsLink != null || stop.bookingLink != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    stop.mapsLink?.let { SmallButton(Icons.Filled.LocationOn, stringResource(R.string.chat_plan_map), gold = false) { onOpenUrl(it) } }
                    stop.bookingLink?.let { SmallButton(Icons.Filled.OpenInNew, stringResource(R.string.chat_plan_book), gold = true) { onOpenUrl(it) } }
                }
            }
        }
    }
}

/** A stop's own picture under its name; while it loads the area's tile, and if it cannot load nothing is left. */
@Composable
private fun StopPicture(url: String, area: PlanArea) {
    var failed by remember(url) { mutableStateOf(false) }
    if (failed) return
    TappyImage(
        url = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp)).background(area.placeholder()),
        // iOS: a picture that cannot load leaves nothing in its place
        onError = { LaunchedEffect(url) { failed = true } },
    )
}

@Composable
private fun SmallButton(icon: ImageVector, title: String, gold: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (gold) BlockColors.gold else PlanPal.Inner)
            .then(if (gold) Modifier else Modifier.border(1.dp, PlanPal.Line, RoundedCornerShape(10.dp)))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (gold) BlockColors.onGold else PlanPal.Text, modifier = Modifier.size(12.dp))
        Text(title, color = if (gold) BlockColors.onGold else PlanPal.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** The server's cost lines in its order, and its own total; nothing is added up here. */
@Composable
private fun Budget(lines: Map<String, String>, total: String?) {
    Column(modifier = Modifier.fillMaxWidth().clip(INNER).background(PlanPal.Inner).padding(12.dp).testTag("plan_costs")) {
        Row(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Text(stringResource(R.string.chat_plan_pdf_item).uppercase(), color = PlanPal.Muted, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.chat_plan_pdf_cost).uppercase(), color = PlanPal.Muted, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
        }
        lines.forEach { (k, v) ->
            Box(Modifier.fillMaxWidth().height(1.dp).background(PlanPal.Line))
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(k, color = PlanPal.Text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                // a long value (the server's note after the amount) must not squeeze the item's name out
                Text(v, color = BlockColors.gold, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.widthIn(max = 190.dp))
            }
        }
        total?.let { t ->
            Box(Modifier.fillMaxWidth().height(1.dp).background(PlanPal.Line))
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.chat_plan_v2_total_estimate), color = PlanPal.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(t, color = BlockColors.gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
            }
        }
    }
}

@Composable
private fun ListCard(title: String, tag: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(CARD).background(PlanPal.Card).border(1.dp, PlanPal.Line, CARD).padding(12.dp).testTag(tag),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title.uppercase(), color = BlockColors.sky, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
        content()
    }
}

/** "Chỗ ở gợi ý": hotels the turn's own lookups returned, with the nightly price and the booking page the server fixed. */
@Composable
private fun StaysCard(stays: List<PlanStay>, onOpenUrl: (String) -> Unit) {
    ListCard(stringResource(R.string.chat_plan_stays), "plan_stays") {
        stays.forEach { s ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.testTag("plan_stay")) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(s.name, color = PlanPal.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    s.price?.let { Text(it, color = BlockColors.gold, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
                s.why?.let { Text(it, color = PlanPal.Muted, fontSize = 13.sp) }
                s.address?.let { Text(it, color = PlanPal.Muted, fontSize = 12.sp) }
                s.bookingLink?.let { link -> SmallButton(Icons.Filled.OpenInNew, stringResource(R.string.chat_plan_book), gold = true) { onOpenUrl(link) } }
            }
        }
    }
}

/** "Món nên thử": a venue, address and price show only for a place the turn searched; otherwise the dish and a short note. */
@Composable
private fun DishesCard(dishes: List<PlanDish>) {
    ListCard(stringResource(R.string.chat_plan_dishes), "plan_dishes") {
        dishes.forEach { d ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.testTag("plan_dish")) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(d.dish, color = PlanPal.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    d.price?.let { Text(it, color = BlockColors.gold, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
                d.line?.let { Text(it, color = PlanPal.Muted, fontSize = 13.sp) }
                d.address?.let { Text(it, color = PlanPal.Muted, fontSize = 12.sp) }
            }
        }
    }
}

/** «Xem tất cả mẹo (n)», «Tải PDF» and «Chia sẻ». */
@Composable
private fun Footer(plan: TappyPlan, tipCount: Int, onTips: () -> Unit, onShare: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (tipCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(BUTTON)
                    .background(PlanPal.Card)
                    .border(1.dp, PlanPal.Line, BUTTON)
                    .clickable(onClick = onTips)
                    .padding(12.dp)
                    .testTag("plan_tips"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Filled.Lightbulb, contentDescription = null, tint = BlockColors.gold, modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.chat_plan_tips_all, tipCount), color = PlanPal.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = PlanPal.Muted, modifier = Modifier.size(16.dp))
            }
        }
        PdfButton(plan)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(BUTTON)
                .background(PlanPal.Inner)
                .border(1.dp, PlanPal.Line, BUTTON)
                .clickable(onClick = onShare)
                .testTag("plan_share"),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Share, contentDescription = null, tint = PlanPal.Text, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.chat_plan_share_short), color = PlanPal.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** «Xem tất cả mẹo»: the plan's own tips as written; a tip tied to a place names it, a general one says so. */
@Composable
private fun TipsSheet(tips: List<Pair<String?, String>>) {
    val general = stringResource(R.string.chat_plan_local_tip_general)
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.chat_plan_local_tips_title), color = PlanPal.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Column(modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tips.forEachIndexed { i, (place, text) ->
                Column(
                    modifier = Modifier.fillMaxWidth().clip(INNER).background(PlanPal.Inner).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text("%02d".format(i + 1) + " • " + (place ?: general).uppercase(), color = BlockColors.sky, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    Text(text, color = PlanPal.Text, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/**
 * "Tải PDF" (web `downloadPlanPdf`, iOS `pdfButton`): the plan as the designed PDF page, built on the phone from the plan's own words (days, stays, dishes,
 * budget, tips; [planMarkdown]) and written where the person chooses; nothing is uploaded.
 */
@Composable
private fun PdfButton(plan: TappyPlan) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val labels = PlanMarkdownLabels(
        facts = planFactsLine(
            plan,
            { n: Int -> context.getString(R.string.chat_plan_pdf_days, n) },
            { n: Int -> context.getString(R.string.chat_plan_pdf_stops, n) },
            { n: Int -> context.getString(R.string.chat_plan_pdf_people, n) },
        ),
        budget = stringResource(R.string.chat_plan_v2_budget), item = stringResource(R.string.chat_plan_pdf_item), cost = stringResource(R.string.chat_plan_pdf_cost),
        tips = stringResource(R.string.chat_plan_pdf_tips), total = stringResource(R.string.chat_plan_pdf_total),
        stays = stringResource(R.string.chat_plan_stays), dishes = stringResource(R.string.chat_plan_dishes),
    )
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { target ->
        if (target != null) saveReport(context, scope, target) { writeReportPdf(plan.title.ifBlank { "plan" }, planMarkdown(plan, labels), it) }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(BUTTON)
            .background(PlanPal.Inner)
            .border(1.dp, PlanPal.Line, BUTTON)
            .clickable { save.launch(reportFileName(plan.title.ifBlank { "plan" }, "pdf")) }
            .testTag("plan_pdf"),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.chat_plan_pdf), color = PlanPal.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun openUrl(context: android.content.Context, url: String) {
    com.tappyai.app.openSafeWebUrl(context, url)
}
