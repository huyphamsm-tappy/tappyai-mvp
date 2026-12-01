package com.tappyai.app.groupdining.data

import com.tappyai.app.groupdining.Group
import com.tappyai.app.groupdining.GroupBill
import com.tappyai.app.groupdining.GroupCard
import com.tappyai.app.groupdining.GroupMember
import com.tappyai.app.groupdining.GroupPerson
import com.tappyai.app.groupdining.GroupVotes
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Wire DTOs for the group endpoints, matching the web JSON shapes exactly:
 *  - `POST /api/group` `{name}` → `{id, name}`
 *  - `GET  /api/group?id=` → `{id, name, creator_id, status, suggestion, created_at, members[]}`
 *  - `POST /api/group/{id}/join` `{name, budget, food_preferences, dietary_restrictions, area}` → `{ok}`
 *  - `POST /api/group/{id}/suggest` → `{suggestion}`
 *
 * snake_case field names come straight from the backend (`select(...)` columns); the shared lenient
 * Json drops the columns the client doesn't need (`status`, `created_at`, `user_id`, …). DTO→domain
 * mapping lives here so the ViewModels only ever see [Group]/[GroupMember].
 */
@Serializable
data class CreateGroupRequestDto(val name: String)

@Serializable
data class CreateGroupResponseDto(
    val id: String = "",
    val name: String = "",
)

@Serializable
data class GroupDto(
    val id: String = "",
    val name: String = "",
    @SerialName("creator_id") val creatorId: String = "",
    val suggestion: String? = null,
    val members: List<GroupMemberDto> = emptyList(),
    /** `creator` / `member` / `pending` / `none`; absent from an older server. */
    val state: String? = null,
    val pendingRequests: List<GroupMemberDto> = emptyList(),
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("suggestion_options") val suggestionOptions: List<GroupCardDto>? = null,
    @SerialName("chosen_option") val chosenOption: String? = null,
    val votes: GroupVotesDto? = null,
    val bill: GroupBillDto? = null,
    val people: List<GroupPersonDto> = emptyList(),
    val myKey: String? = null,
)

@Serializable
data class GroupCardDto(
    val id: String = "",
    val name: String = "",
    val address: String? = null,
    val rating: Double? = null,
    val why: String? = null,
    val mapsLink: String? = null,
    val photoUrl: String? = null,
)

@Serializable
data class GroupVotesDto(
    val counts: Map<String, Int> = emptyMap(),
    val voted: Int = 0,
    val participants: Int = 0,
    val majority: String? = null,
    val allVoted: Boolean = false,
    val mine: String? = null,
)

@Serializable
data class GroupPersonDto(val key: String = "", val name: String = "")

@Serializable
data class GroupBillItemDto(val name: String = "", val amountVnd: Int = 0, val forId: String = "")

@Serializable
data class GroupShareDto(val id: String = "", val name: String = "", val personalVnd: Int = 0, val dueVnd: Int = 0)

@Serializable
data class GroupSettlementDto(val sharedVnd: Int = 0, val shares: List<GroupShareDto> = emptyList())

@Serializable
data class GroupBillDto(
    val payerKey: String? = null,
    val payerName: String? = null,
    val totalVnd: Int = 0,
    val tipVnd: Int = 0,
    val items: List<GroupBillItemDto> = emptyList(),
    val excluded: List<String> = emptyList(),
    val paid: Map<String, Boolean> = emptyMap(),
    val isPayer: Boolean = false,
    val settlement: GroupSettlementDto? = null,
)

/** `PUT /api/group/{id}/bill` body: whole dong; `forId` and `excluded` are person KEYS from the group read. Only the payer's numbers; the server computes the split. */
@Serializable
data class BillRequestDto(
    val totalVnd: Int,
    val tipVnd: Int = 0,
    val items: List<GroupBillItemDto> = emptyList(),
    val excluded: List<String> = emptyList(),
)

/** `PATCH /api/group/{id}/bill` body: the payer marks a person as paid back, or unmarks. */
@Serializable
data class MarkPaidRequestDto(val memberKey: String, val paid: Boolean)

/** `POST /api/group/{id}/members` body: `approve` / `decline` / `remove`. */
@Serializable
data class MemberActionRequestDto(val memberId: String, val action: String)

/** `POST /api/group/{id}/vote` and `/choose` body. */
@Serializable
data class OptionRequestDto(val optionId: String)

/** `{ ok: true }` of the members, leave, delete and bill-delete calls: only success matters. */
@Serializable
data class GroupOkDto(val ok: Boolean = false)

/** The bill call answers carry the stored bill; the screen reloads the group, so only success matters. */
@Serializable
data class GroupBillResponseDto(val ok: Boolean = false)

@Serializable
data class GroupAvatarResponseDto(@SerialName("avatar_url") val avatarUrl: String? = null)

@Serializable
data class VoteResponseDto(val ok: Boolean = false, val chosen: String? = null)

@Serializable
data class GroupMemberDto(
    val id: String = "",
    val name: String = "",
    val budget: String? = null,
    @SerialName("food_preferences") val foodPreferences: String? = null,
    @SerialName("dietary_restrictions") val dietaryRestrictions: String? = null,
    val area: String? = null,
)

@Serializable
data class JoinGroupRequestDto(
    val name: String,
    val budget: String,
    @SerialName("food_preferences") val foodPreferences: String,
    @SerialName("dietary_restrictions") val dietaryRestrictions: String,
    val area: String,
)

/** `{ok:true}` or `{ok:true, alreadyJoined:true}` — any 2xx means the caller is now a member. */
@Serializable
data class JoinGroupResponseDto(
    val ok: Boolean = false,
    val alreadyJoined: Boolean = false,
    /** The newer server holds a join until the leader accepts it. */
    val pending: Boolean = false,
)

@Serializable
data class SuggestResponseDto(
    val suggestion: String = "",
    /** The cards of the places the AI chose among (empty for a group whose places could not be searched). */
    val options: List<GroupCardDto> = emptyList(),
)

fun GroupDto.toDomain(): Group = Group(
    id = id,
    name = name,
    creatorId = creatorId,
    suggestion = suggestion?.takeIf { it.isNotBlank() },
    members = members.map { it.toDomain() },
    state = state?.takeIf { it.isNotBlank() },
    pendingRequests = pendingRequests.map { it.toDomain() },
    avatarUrl = avatarUrl?.takeIf { it.isNotBlank() },
    cards = suggestionOptions.orEmpty().mapNotNull { it.toDomain() },
    chosenOption = chosenOption?.takeIf { it.isNotBlank() },
    votes = votes?.toDomain(),
    bill = bill?.toDomain(),
    people = people.filter { it.key.isNotBlank() }.map { GroupPerson(it.key, it.name) },
    myKey = myKey?.takeIf { it.isNotBlank() },
)

fun BillDraft.toRequest(): BillRequestDto = BillRequestDto(
    totalVnd = totalVnd, tipVnd = tipVnd,
    items = items.map { GroupBillItemDto(it.name, it.amountVnd, it.forId) },
    excluded = excluded,
)

/** A card with no id or no name is not a place: it is dropped, not the room. */
fun GroupCardDto.toDomain(): GroupCard? =
    if (id.isBlank() || name.isBlank()) null
    else GroupCard(
        id = id, name = name, address = address?.takeIf { it.isNotBlank() },
        rating = rating?.takeIf { it.isFinite() }, why = why?.takeIf { it.isNotBlank() },
        mapsLink = mapsLink?.takeIf { it.isNotBlank() }, photoUrl = photoUrl?.takeIf { it.isNotBlank() },
    )

fun GroupVotesDto.toDomain(): GroupVotes = GroupVotes(
    counts = counts, voted = voted.coerceIn(0, 1000), participants = participants.coerceIn(0, 1000),
    majority = majority?.takeIf { it.isNotBlank() }, allVoted = allVoted, mine = mine?.takeIf { it.isNotBlank() },
)

fun GroupBillDto.toDomain(): GroupBill = GroupBill(
    payerKey = payerKey, payerName = payerName, totalVnd = totalVnd, tipVnd = tipVnd,
    items = items.filter { it.forId.isNotBlank() }.map { GroupBill.BillItem(it.name, it.amountVnd, it.forId) },
    excluded = excluded, paid = paid, isPayer = isPayer,
    settlement = settlement?.let { s ->
        GroupBill.Settlement(s.sharedVnd, s.shares.filter { it.id.isNotBlank() }.map { GroupBill.Share(it.id, it.name, it.personalVnd, it.dueVnd) })
    },
)

fun GroupMemberDto.toDomain(): GroupMember = GroupMember(
    id = id,
    name = name,
    budget = budget.orEmpty(),
    foodPreferences = foodPreferences.orEmpty(),
    dietaryRestrictions = dietaryRestrictions.orEmpty(),
    area = area.orEmpty(),
)
