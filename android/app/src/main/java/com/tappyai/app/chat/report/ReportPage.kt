package com.tappyai.app.chat.report

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tappyai.app.R
import com.tappyai.app.chat.ResearchChartView
import com.tappyai.app.chat.data.ResearchChart
import com.tappyai.app.chat.data.ResearchLink
import com.tappyai.app.chat.reader.ReaderLinkScope
import com.tappyai.app.chat.reportFileName
import com.tappyai.app.chat.reportForPdf
import com.tappyai.app.chat.saveReport
import com.tappyai.app.chat.withChartTables
import com.tappyai.app.chat.reportPdfLogo
import com.tappyai.app.chat.writeDesignedReportPdf
import com.tappyai.core.designsystem.component.TappyMarkdown
import java.net.URI

/**
 * The summary card of a finished research report (iOS `ReportSummaryCard`, owner spec 26/11 step 4): title, the first section's excerpt, "Sources: N" and three
 * actions - the full page, the PDF (the same file the progress card saves) and share. The progress card above it keeps its own downloads (Markdown, PDF, Word, HTML).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReportSummaryCard(report: String, title: String, links: List<ResearchLink>, charts: List<ResearchChart>, lang: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showPage by rememberSaveable(report) { mutableStateOf(false) }
    val excerpt = remember(report) { ResearchReportModel.excerpt(report) }
    val sourceCount = remember(report, links) { if (links.isEmpty()) ResearchReportModel.restoredSourceCount(report) else ResearchReportModel.sourceCount(report, links.size) }
    val shownTitle = title.ifBlank { stringResource(R.string.chat_report_fallback_title) }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { target ->
        if (target != null) saveReport(context, scope, target) { writeDesignedReportPdf(shownTitle, reportForPdf(withChartTables(report, charts, lang), links), lang, it, reportPdfLogo(context)) }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .padding(16.dp)
            .testTag("report-summary"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(shownTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (excerpt.isNotEmpty()) Text(excerpt, style = MaterialTheme.typography.bodyMedium, maxLines = 10, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        if (sourceCount > 0) {
            Text(stringResource(R.string.chat_report_source_count, sourceCount), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReportChip(stringResource(R.string.chat_report_open_full), selected = true, tag = "report-open") { showPage = true }
            ReportChip(stringResource(R.string.chat_report_pdf), tag = "report-pdf") { savePdf.launch(reportFileName(shownTitle, "pdf")) }
            ReportChip(stringResource(R.string.chat_report_share), tag = "report-share") {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
    }
    if (showPage) ReportPageSheet(report, shownTitle, links, charts, lang) { showPage = false }
}

@Composable
private fun ReportChip(text: String, selected: Boolean = false, tag: String, onClick: () -> Unit) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .border(1.dp, color, CircleShape)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag(tag),
    )
}

/** The tabs of the full report page, in order: Summary, Content, Data, Sources (iOS `ReportPageSheet.Tab`). */
internal enum class ReportTab(val labelRes: Int) {
    Summary(R.string.chat_report_tab_summary),
    Content(R.string.chat_report_tab_content),
    Data(R.string.chat_report_tab_data),
    Sources(R.string.chat_report_tab_sources),
}

/**
 * The full report: four tabs over the same text. "Tom tat" is the first section; "Noi dung" the sections as closed accordions under a contents line;
 * "Du lieu" the report's charts and data tables; "Nguon" the sources the report links to.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReportPageSheet(report: String, title: String, links: List<ResearchLink>, charts: List<ResearchChart>, lang: String, onDismiss: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(modifier = Modifier.fillMaxHeight(0.92f).navigationBarsPadding().testTag("report-page")) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            TabRow(selectedTabIndex = tab) {
                ReportTab.entries.forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(t.labelRes), maxLines = 1) }, modifier = Modifier.testTag("report-tab-${t.name.lowercase()}"))
                }
            }
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ReaderLinkScope {
                    when (ReportTab.entries[tab]) {
                        ReportTab.Summary -> Text(remember(report) { ResearchReportModel.excerpt(report) }, style = MaterialTheme.typography.bodyMedium)
                        ReportTab.Content -> ContentTab(report)
                        ReportTab.Data -> DataTab(report, charts, lang)
                        ReportTab.Sources -> SourcesTab(report, links)
                    }
                }
            }
        }
    }
}

@Composable
private fun sectionTitle(title: String): String =
    if (title == ResearchReportModel.INTRO_TITLE) stringResource(R.string.chat_report_intro) else title

/** Each `##` section as a closed accordion, under a contents line of the section titles. */
@Composable
private fun ContentTab(report: String) {
    val sections = remember(report) { ResearchReportModel.sections(report) }
    if (sections.size > 1) {
        Column(
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)).padding(12.dp).testTag("report-toc"),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(stringResource(R.string.chat_report_toc), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            sections.forEachIndexed { i, s -> Text("${i + 1}. ${sectionTitle(s.title)}", style = MaterialTheme.typography.bodySmall) }
        }
    }
    sections.forEachIndexed { i, s ->
        var open by rememberSaveable(report, i) { mutableStateOf(false) }
        Column(modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(12.dp).testTag("report-section-$i"),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(sectionTitle(s.title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
            }
            if (open) Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) { TappyMarkdown(s.body) }
        }
    }
}

/** The report's charts (in order) and its data tables. */
@Composable
private fun DataTab(report: String, charts: List<ResearchChart>, lang: String) {
    val tables = remember(report) { ResearchReportModel.dataTables(report) }
    charts.forEach { ResearchChartView(it) }
    tables.forEach { TappyMarkdown(it) }
    if (charts.isEmpty() && tables.isEmpty()) {
        Text(stringResource(R.string.chat_report_no_data), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The sources the report links to; a reopened report has no stored link list, so the report's own sources section stands in. */
@Composable
private fun SourcesTab(report: String, links: List<ResearchLink>) {
    val uri = LocalUriHandler.current
    if (links.isNotEmpty()) {
        links.forEach { l ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${l.id}.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    l.title.ifBlank { runCatching { URI(l.url).host }.getOrNull() ?: l.url },
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { runCatching { uri.openUri(l.url) } },
                )
            }
        }
    } else {
        val section = remember(report) { ResearchReportModel.sourcesSection(report) }
        val found = remember(report) { ResearchReportModel.linksIn(report) }
        if (section != null) TappyMarkdown(section.body)
        else if (found.isNotEmpty()) {
            found.forEach { l ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${l.id}.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        l.title.ifBlank { runCatching { URI(l.url).host }.getOrNull() ?: l.url },
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { runCatching { uri.openUri(l.url) } },
                    )
                }
            }
        } else Text(stringResource(R.string.chat_report_no_sources), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
