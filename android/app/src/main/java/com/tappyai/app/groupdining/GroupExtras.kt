package com.tappyai.app.groupdining

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tappyai.app.R
import com.tappyai.core.designsystem.component.TappyButton
import com.tappyai.core.designsystem.component.TappyButtonSize
import com.tappyai.core.designsystem.component.TappyButtonVariant
import com.tappyai.core.designsystem.component.TappyCard
import com.tappyai.core.designsystem.component.TappyDialog
import com.tappyai.core.designsystem.component.TappyTextField
import com.tappyai.core.designsystem.theme.TappySpacing

/** The group says the leader has not answered this person's request yet: nothing else of the group is shown, and the request can be withdrawn. */
@Composable
internal fun PendingCard(working: Boolean, onWithdraw: () -> Unit) {
    TappyCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(TappySpacing.sm),
        ) {
            Text(text = "⏳", fontSize = 32.sp)
            Text(text = stringResource(R.string.groupdining_pending_title), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(R.string.groupdining_pending_message),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TappyButton(
                text = stringResource(R.string.groupdining_pending_withdraw),
                onClick = onWithdraw,
                variant = TappyButtonVariant.Secondary,
                enabled = !working,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Join requests waiting for the leader: accept (the group holds at most 10) or decline. */
@Composable
internal fun RequestsCard(requests: List<GroupMember>, working: Boolean, onAction: (GroupMember, com.tappyai.app.groupdining.data.MemberAction) -> Unit) {
    if (requests.isEmpty()) return
    TappyCard {
        Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.sm)) {
            Text(
                text = stringResource(R.string.groupdining_requests_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 1.sp,
            )
            requests.forEachIndexed { index, member ->
                if (index > 0) HorizontalDivider()
                Text(text = member.name.ifBlank { stringResource(R.string.groupdining_unnamed) }, style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm)) {
                    TappyButton(
                        text = stringResource(R.string.groupdining_requests_approve),
                        onClick = { onAction(member, com.tappyai.app.groupdining.data.MemberAction.Approve) },
                        size = TappyButtonSize.Small,
                        enabled = !working,
                    )
                    TappyButton(
                        text = stringResource(R.string.groupdining_requests_decline),
                        onClick = { onAction(member, com.tappyai.app.groupdining.data.MemberAction.Decline) },
                        size = TappyButtonSize.Small,
                        variant = TappyButtonVariant.Secondary,
                        enabled = !working,
                    )
                }
            }
        }
    }
}

/** The places the AI chose among, with the vote (one per person, changeable until decided) and, for a tie, the leader's choice. */
@Composable
internal fun CardsSection(group: Group, userId: String?, working: Boolean, onVote: (GroupCard) -> Unit, onChoose: (GroupCard) -> Unit) {
    if (group.cards.isEmpty()) return
    val context = LocalContext.current
    val canVote = GroupRules.canVote(group, userId)
    val canChoose = GroupRules.canChoose(group, userId)
    val chosen = GroupRules.chosenCard(group)
    val votes = group.votes
    TappyCard {
        Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.md)) {
            Row(horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Text(text = "🍽️", fontSize = 24.sp)
                Text(text = stringResource(R.string.groupdining_suggestion_title), style = MaterialTheme.typography.titleMedium)
            }
            if (chosen != null) {
                Text(
                    text = stringResource(R.string.groupdining_vote_chosen) + ": " + chosen.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else if (votes != null) {
                Text(
                    text = stringResource(R.string.groupdining_vote_progress, votes.voted, votes.participants),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (votes.isTie) {
                    Text(
                        text = stringResource(if (canChoose) R.string.groupdining_vote_tie_leader else R.string.groupdining_vote_tie_wait),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            group.cards.forEachIndexed { index, card ->
                if (index > 0) HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(text = card.name, style = MaterialTheme.typography.titleSmall)
                    card.rating?.let { Text(text = "★ " + String.format(java.util.Locale.US, "%.1f", it), style = MaterialTheme.typography.bodySmall) }
                    card.address?.let { Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    card.why?.let { Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    val count = votes?.counts?.get(card.id) ?: 0
                    if (votes != null) Text(text = stringResource(R.string.groupdining_vote_count, count), style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                        val mine = votes?.mine == card.id
                        if (mine) Text(text = stringResource(R.string.groupdining_vote_mine), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        if (canVote && !mine) {
                            TappyButton(text = stringResource(R.string.groupdining_vote_button), onClick = { onVote(card) }, size = TappyButtonSize.Small, variant = TappyButtonVariant.Secondary, enabled = !working)
                        }
                        if (canChoose) {
                            TappyButton(text = stringResource(R.string.groupdining_vote_choose), onClick = { onChoose(card) }, size = TappyButtonSize.Small, enabled = !working)
                        }
                        card.mapsLink?.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { link ->
                            TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }) {
                                Text(stringResource(R.string.groupdining_vote_map))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "Chia tiền": whoever paid enters the bill; the SERVER computes the split and this only shows it (iOS `GroupBillView`). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun BillSection(
    group: Group,
    isLeader: Boolean,
    working: Boolean,
    error: String?,
    onSave: (com.tappyai.app.groupdining.data.BillDraft) -> Unit,
    onMarkPaid: (String, Boolean) -> Unit,
    onDelete: () -> Unit,
    onEditStart: () -> Unit,
    saved: Int,
) {
    val bill = group.bill
    var editing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var invalid by remember { mutableStateOf(false) }
    var totalText by remember { mutableStateOf("") }
    var tipText by remember { mutableStateOf("") }
    var excluded by remember { mutableStateOf(setOf<String>()) }
    val items = remember { mutableStateListOf<BillItemInput>() }

    // The form closes when the server accepted the bill (the counter moves once per accepted save).
    androidx.compose.runtime.LaunchedEffect(saved) { if (saved > 0) editing = false }

    fun startEditing() {
        totalText = bill?.totalVnd?.toString().orEmpty()
        tipText = bill?.tipVnd?.takeIf { it > 0 }?.toString().orEmpty()
        excluded = bill?.excluded.orEmpty().toSet()
        items.clear()
        bill?.items?.forEach { items.add(BillItemInput(it.name, it.amountVnd.toString(), it.forId)) }
        invalid = false
        onEditStart()
        editing = true
    }

    Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.sm)) {
        Text(text = stringResource(R.string.groupdining_bill_title), style = MaterialTheme.typography.titleMedium)
        when {
            editing -> TappyCard {
                Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.sm)) {
                    TappyTextField(value = totalText, onValueChange = { totalText = it }, label = stringResource(R.string.groupdining_bill_total), keyboardType = KeyboardType.Number)
                    TappyTextField(value = tipText, onValueChange = { tipText = it }, label = stringResource(R.string.groupdining_bill_tip), keyboardType = KeyboardType.Number)
                    Text(text = stringResource(R.string.groupdining_bill_who), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    group.people.forEach { person ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = person.key !in excluded,
                                onCheckedChange = { shares -> excluded = if (shares) excluded - person.key else excluded + person.key },
                            )
                            Text(text = person.name.ifBlank { stringResource(R.string.groupdining_unnamed) }, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Text(text = stringResource(R.string.groupdining_bill_items_title), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    items.forEachIndexed { index, row ->
                        Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.xs)) {
                            TappyTextField(value = row.name, onValueChange = { items[index] = row.copy(name = it.take(40)) }, label = stringResource(R.string.groupdining_bill_item_name))
                            TappyTextField(value = row.amount, onValueChange = { items[index] = row.copy(amount = it) }, label = stringResource(R.string.groupdining_bill_item_amount), keyboardType = KeyboardType.Number)
                            Text(text = stringResource(R.string.groupdining_bill_item_for), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(TappySpacing.xs)) {
                                group.people.forEach { person ->
                                    androidx.compose.material3.FilterChip(
                                        selected = row.forKey == person.key,
                                        onClick = { items[index] = row.copy(forKey = person.key) },
                                        label = { Text(person.name.ifBlank { stringResource(R.string.groupdining_unnamed) }) },
                                    )
                                }
                            }
                            TextButton(onClick = { items.removeAt(index) }) { Text(stringResource(R.string.groupdining_bill_remove_item)) }
                        }
                    }
                    if (items.size < BillForm.MAX_ITEMS) {
                        TextButton(onClick = { items.add(BillItemInput(forKey = group.people.firstOrNull()?.key.orEmpty())) }) {
                            Text(stringResource(R.string.groupdining_bill_add_item))
                        }
                    }
                    val message = error ?: if (invalid) stringResource(R.string.groupdining_bill_invalid) else null
                    if (message != null) Text(text = message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    Row(horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm)) {
                        TappyButton(
                            text = stringResource(R.string.groupdining_bill_save),
                            onClick = {
                                val draft = BillForm.draft(totalText, tipText, items.toList(), excluded)
                                if (draft == null) invalid = true else { invalid = false; onSave(draft) }
                            },
                            enabled = !working,
                        )
                        TappyButton(text = stringResource(R.string.groupdining_confirm_cancel), onClick = { editing = false }, variant = TappyButtonVariant.Secondary)
                    }
                }
            }
            bill != null -> TappyCard {
                Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.xs)) {
                    val settlement = bill.settlement
                    val payer = bill.payerName
                    if (settlement != null && payer != null) {
                        Text(text = stringResource(R.string.groupdining_bill_paid_by, payer, GroupMoney.text(bill.totalVnd + bill.tipVnd)), style = MaterialTheme.typography.titleSmall)
                        Text(text = stringResource(R.string.groupdining_bill_shared, GroupMoney.text(settlement.sharedVnd)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        settlement.shares.forEach { share ->
                            val isPayerRow = share.id == bill.payerKey
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val label = when {
                                    isPayerRow -> share.name
                                    share.dueVnd > 0 -> stringResource(R.string.groupdining_bill_owes, share.name, payer) + " " + GroupMoney.text(share.dueVnd)
                                    else -> stringResource(R.string.groupdining_bill_nothing, share.name)
                                }
                                Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                if (!isPayerRow && share.dueVnd > 0) {
                                    val isPaid = bill.paid[share.id] == true
                                    if (bill.isPayer) {
                                        TextButton(onClick = { onMarkPaid(share.id, !isPaid) }, enabled = !working) {
                                            Text(stringResource(if (isPaid) R.string.groupdining_bill_unmark else R.string.groupdining_bill_mark_paid))
                                        }
                                    } else if (isPaid) {
                                        Text(text = stringResource(R.string.groupdining_bill_paid), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    } else {
                        // The payer left the group: there is nothing to split until it is entered again.
                        Text(text = stringResource(R.string.groupdining_bill_needs_update), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(TappySpacing.sm)) {
                        if (bill.isPayer || bill.settlement == null) {
                            TappyButton(text = stringResource(R.string.groupdining_bill_edit), onClick = ::startEditing, variant = TappyButtonVariant.Secondary, size = TappyButtonSize.Small, enabled = !working)
                        }
                        if (bill.isPayer || isLeader) {
                            TappyButton(text = stringResource(R.string.groupdining_bill_delete), onClick = { confirmDelete = true }, variant = TappyButtonVariant.Secondary, size = TappyButtonSize.Small, enabled = !working)
                        }
                    }
                    if (error != null) Text(text = error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            else -> TappyCard {
                Column(verticalArrangement = Arrangement.spacedBy(TappySpacing.sm)) {
                    Text(text = stringResource(R.string.groupdining_bill_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TappyButton(text = stringResource(R.string.groupdining_bill_start), onClick = ::startEditing, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    if (confirmDelete) {
        TappyDialog(
            title = stringResource(R.string.groupdining_bill_confirm_delete),
            message = "",
            confirmText = stringResource(R.string.groupdining_bill_delete),
            onConfirm = { confirmDelete = false; onDelete() },
            onDismiss = { confirmDelete = false },
            dismissText = stringResource(R.string.groupdining_confirm_cancel),
        )
    }
}

/** Leave (a member) or delete (the leader), each behind a confirmation: nothing is destroyed silently. */
@Composable
internal fun LeaveDeleteSection(canLeave: Boolean, isLeader: Boolean, working: Boolean, onLeave: () -> Unit, onDelete: () -> Unit) {
    var confirmLeave by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    if (canLeave) {
        TappyButton(text = stringResource(R.string.groupdining_leave_button), onClick = { confirmLeave = true }, variant = TappyButtonVariant.Secondary, enabled = !working, modifier = Modifier.fillMaxWidth())
    }
    if (isLeader) {
        TappyButton(text = stringResource(R.string.groupdining_delete_button), onClick = { confirmDelete = true }, variant = TappyButtonVariant.Destructive, enabled = !working, modifier = Modifier.fillMaxWidth())
    }
    if (confirmLeave) {
        TappyDialog(
            title = stringResource(R.string.groupdining_leave_confirm),
            message = "",
            confirmText = stringResource(R.string.groupdining_leave_button),
            onConfirm = { confirmLeave = false; onLeave() },
            onDismiss = { confirmLeave = false },
            dismissText = stringResource(R.string.groupdining_confirm_cancel),
        )
    }
    if (confirmDelete) {
        TappyDialog(
            title = stringResource(R.string.groupdining_delete_button),
            message = stringResource(R.string.groupdining_delete_confirm),
            confirmText = stringResource(R.string.groupdining_delete_button),
            onConfirm = { confirmDelete = false; onDelete() },
            onDismiss = { confirmDelete = false },
            dismissText = stringResource(R.string.groupdining_confirm_cancel),
        )
    }
}
