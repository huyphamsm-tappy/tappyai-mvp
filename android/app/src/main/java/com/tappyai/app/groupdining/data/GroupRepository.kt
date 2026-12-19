package com.tappyai.app.groupdining.data

import com.tappyai.app.groupdining.Group
import com.tappyai.core.network.NetworkResult

/**
 * Abstraction over the group backend. The ViewModels depend on this and the domain [Group] only —
 * never on Retrofit/OkHttp or the DTOs. All business logic (creator ownership, 10-member cap, AI
 * suggestion generation) stays server-side; this only transports and maps.
 */
interface GroupRepository {

    /** Create a group with [name]; returns the new group's id. */
    suspend fun createGroup(name: String): NetworkResult<String>

    /** Load a group and its members by [id]. A 404 (not found) surfaces as [NetworkResult.Error]. */
    suspend fun getGroup(id: String): NetworkResult<Group>

    /** Join group [id] with the member's details. Idempotent server-side (re-join → success). */
    suspend fun joinGroup(
        id: String,
        name: String,
        budget: String,
        foodPreferences: String,
        dietaryRestrictions: String,
        area: String,
    ): NetworkResult<Unit>

    /** Ask Tappy (creator-only, enforced by the backend) to suggest places; returns the text and the place cards (empty when the places could not be searched). */
    suspend fun suggest(id: String): NetworkResult<GroupSuggestion>

    /** The leader accepts / declines a request or removes a member (`approve` / `decline` / `remove`). */
    suspend fun manageMember(id: String, memberId: String, action: MemberAction): NetworkResult<Unit>

    /** A member leaves, or a person withdraws a request that is still waiting. */
    suspend fun leave(id: String): NetworkResult<Unit>

    /** Leader only. */
    suspend fun deleteGroup(id: String): NetworkResult<Unit>

    /** Leader only; [bytes] is the picked image as it is (the server checks, strips and caps it at 3 MB). */
    suspend fun uploadAvatar(id: String, bytes: ByteArray, mimeType: String): NetworkResult<Unit>

    suspend fun vote(id: String, optionId: String): NetworkResult<Unit>

    /** The leader settles a tie. */
    suspend fun choose(id: String, optionId: String): NetworkResult<Unit>

    suspend fun saveBill(id: String, draft: BillDraft): NetworkResult<Unit>

    suspend fun markPaid(id: String, memberKey: String, paid: Boolean): NetworkResult<Unit>

    suspend fun deleteBill(id: String): NetworkResult<Unit>
}

enum class MemberAction(val wire: String) { Approve("approve"), Decline("decline"), Remove("remove") }

data class GroupSuggestion(val text: String, val cards: List<com.tappyai.app.groupdining.GroupCard>)

/** What the payer enters: whole dong; `forId` and `excluded` are person keys from the group read. */
data class BillDraft(
    val totalVnd: Int,
    val tipVnd: Int = 0,
    val items: List<com.tappyai.app.groupdining.GroupBill.BillItem> = emptyList(),
    val excluded: List<String> = emptyList(),
)
