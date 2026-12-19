package com.tappyai.app.groupdining

import com.tappyai.app.groupdining.data.BillDraft

/** The server's hard cap on a room, mirrored so the screen can say "full" without a round trip that can only come back rejected (the server stays the authority). */
const val GROUP_MAX_MEMBERS = 10

/** Whole-dong amounts of a shared bill (iOS `GroupMoney`): written the Vietnamese way (`1.250.000 ₫`) and read back from what a person types. */
object GroupMoney {
    /** The web's cap (`MAX_BILL_VND`); the server refuses anything above it. */
    const val MAX_VND = 1_000_000_000

    fun text(vnd: Int): String {
        val digits = Math.abs(vnd.toLong()).toString()
        val grouped = digits.reversed().chunked(3).joinToString(".").reversed()
        return (if (vnd < 0) "-" else "") + grouped + " ₫"
    }

    /** The amount a person typed (`1.250.000`, `1 250 000`, `1250000`), or null when it is empty or above the cap. Anything that is not a digit is ignored, so a pasted `đ` or a dot is fine. */
    fun parse(typed: String): Int? {
        val digits = typed.filter { it in '0'..'9' }
        if (digits.isEmpty() || digits.length > 10) return null
        val n = digits.toLongOrNull() ?: return null
        return if (n <= MAX_VND) n.toInt() else null
    }
}

/** What a person may do in a group, decided from what the server says about them (iOS `GroupDetailViewModel`). The server enforces every one of these again. */
object GroupRules {
    fun isCreator(group: Group, currentUserId: String?): Boolean =
        group.state == "creator" || (currentUserId != null && group.creatorId.isNotEmpty() && group.creatorId == currentUserId)

    fun isPending(group: Group): Boolean = group.state == "pending"

    /** A person the server told only the name of (not yet asked, or asked and waiting) sees no members, votes or bill. */
    fun seesGroup(group: Group, currentUserId: String?): Boolean =
        group.state == null || isCreator(group, currentUserId) || group.state == "member"

    /** An accepted member who is not the leader can leave; the leader deletes instead. */
    fun canLeave(group: Group, currentUserId: String?): Boolean = group.state == "member" && !isCreator(group, currentUserId)

    fun isFull(group: Group): Boolean = group.members.size >= GROUP_MAX_MEMBERS

    fun isDecided(group: Group): Boolean = group.chosenOption != null

    /** Anyone in the group (the leader or an accepted member) may vote until it is decided; a person only asking to join may not. */
    fun canVote(group: Group, currentUserId: String?): Boolean =
        group.cards.isNotEmpty() && !isDecided(group) && (isCreator(group, currentUserId) || group.state == "member")

    /** The leader settles a tie: everyone voted and no place has more than half. */
    fun canChoose(group: Group, currentUserId: String?): Boolean =
        group.cards.isNotEmpty() && isCreator(group, currentUserId) && !isDecided(group) && (group.votes?.isTie ?: false)

    /** Two or more people share the meal, so a bill makes sense (what the web requires). */
    fun canShowBill(group: Group, currentUserId: String?): Boolean =
        group.people.size >= 2 && (isCreator(group, currentUserId) || group.state == "member")

    fun chosenCard(group: Group): GroupCard? = group.cards.firstOrNull { it.id == group.chosenOption }
}

/** One personal item of the bill form, kept as typed text so a person can type freely. */
data class BillItemInput(val name: String = "", val amount: String = "", val forKey: String = "")

/** The bill form's validation: builds the draft from the typed text; the server stays the judge of what is valid (iOS `GroupBillView.save`). */
object BillForm {
    const val MAX_ITEMS = 20

    /** Null = invalid: no total of at least 1 dong, an unreadable tip, or an item with no amount / no owner. An empty tip is 0. */
    fun draft(totalText: String, tipText: String, items: List<BillItemInput>, excluded: Set<String>): BillDraft? {
        val total = GroupMoney.parse(totalText)?.takeIf { it >= 1 } ?: return null
        val tip = if (tipText.isBlank()) 0 else GroupMoney.parse(tipText) ?: return null
        if (items.size > MAX_ITEMS) return null
        val parsed = items.map { row ->
            val amount = GroupMoney.parse(row.amount)?.takeIf { it >= 1 } ?: return null
            if (row.forKey.isEmpty()) return null
            GroupBill.BillItem(row.name.trim(), amount, row.forKey)
        }
        return BillDraft(totalVnd = total, tipVnd = tip, items = parsed, excluded = excluded.toList())
    }
}
