package com.tappyai.app.groupdining

/**
 * Domain models for Group Dining — mirror the web `/group/[id]` (`GroupPage`) types. The backend
 * is the source of truth for all business logic (creator ownership, 10-member cap, AI suggestion);
 * these are plain data the ViewModels render. Wire DTOs and DTO→domain mapping live in
 * `groupdining.data`; nothing here knows about Retrofit/serialization.
 */

/** A member who has joined a group. `id` is the `group_members` row id (list key). */
data class GroupMember(
    val id: String,
    val name: String,
    val budget: String,
    val foodPreferences: String,
    val dietaryRestrictions: String,
    val area: String,
)

/**
 * A dining group. [creatorId] is compared against the signed-in user's id to decide the
 * creator-vs-member view (same rule as the web's `group.creator_id === currentUserId`); the
 * backend independently enforces creator-only actions server-side. [suggestion] is Tappy's AI
 * recommendation once generated (null until the creator requests it).
 */
data class Group(
    val id: String,
    val name: String,
    val creatorId: String,
    val suggestion: String?,
    val members: List<GroupMember>,
    /**
     * Who is asking, as the server sees it: `creator`, `member`, `pending` (asked to join, waiting for the leader) or `none` (only the name is
     * returned). Null from an older server that does not send it: the group is then read as before (a readable room).
     */
    val state: String? = null,
    /** Join requests waiting for the leader (sent to the leader only). */
    val pendingRequests: List<GroupMember> = emptyList(),
    /** The group's own picture, already filtered to a servable URL by the server. */
    val avatarUrl: String? = null,
    /** The real places the AI chose among (empty: the plain [suggestion] text is the whole answer). */
    val cards: List<GroupCard> = emptyList(),
    /** The id of the card the group settled on, once decided. */
    val chosenOption: String? = null,
    val votes: GroupVotes? = null,
    /** The bill of the meal as the server computed it (null: none yet, or a server without the bill migration). */
    val bill: GroupBill? = null,
    /** The people of the meal by opaque key (the leader is `leader`, the others their member-row id) — never account ids. */
    val people: List<GroupPerson> = emptyList(),
    /** Which of [people] is the caller. */
    val myKey: String? = null,
)

/** One suggested place; every fact on it was read from a real place row by the server. */
data class GroupCard(
    val id: String,
    val name: String,
    val address: String?,
    val rating: Double?,
    /** One sentence on why it suits this group. */
    val why: String?,
    val mapsLink: String?,
    val photoUrl: String?,
)

/** The state of a group's vote: one vote per person, changeable until the decision; more than half of the participants' votes settles it (the server decides). */
data class GroupVotes(
    val counts: Map<String, Int>,
    val voted: Int,
    val participants: Int,
    val majority: String?,
    val allVoted: Boolean,
    /** The card this person voted for. */
    val mine: String?,
) {
    /** Everyone has voted and no place has more than half: only the leader's choice can settle it. */
    val isTie: Boolean get() = allVoted && majority == null
}

data class GroupPerson(val key: String, val name: String)

/** The bill of a group meal. The SERVER computes the split ([settlement]); the app shows it and never recalculates. */
data class GroupBill(
    val payerKey: String?,
    val payerName: String?,
    val totalVnd: Int,
    val tipVnd: Int,
    val items: List<BillItem>,
    val excluded: List<String>,
    /** Person key -> has paid the payer back. */
    val paid: Map<String, Boolean>,
    val isPayer: Boolean,
    /** Null when the payer has left the group: the bill must be entered again. */
    val settlement: Settlement?,
) {
    data class BillItem(val name: String, val amountVnd: Int, val forId: String)
    data class Share(val id: String, val name: String, val personalVnd: Int, val dueVnd: Int)
    data class Settlement(val sharedVnd: Int, val shares: List<Share>)
}

/**
 * Budget tiers a member picks when joining, shown as selectable chips — mirrors the web
 * `BUDGET_OPTIONS`. Labels are English to match the rest of the native app's copy (the web is
 * Vietnamese); the chosen [label] is submitted verbatim as free-form display text (the backend
 * stores it as-is and the AI prompt interpolates it — there is no canonical token to match).
 */
enum class BudgetOption(val label: String) {
    LOW("Under 100k"),
    MID("100–200k"),
    HIGH("Over 200k"),
}
