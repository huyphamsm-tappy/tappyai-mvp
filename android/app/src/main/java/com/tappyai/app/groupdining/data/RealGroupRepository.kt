package com.tappyai.app.groupdining.data

import com.tappyai.app.groupdining.Group
import com.tappyai.core.network.NetworkResult
import com.tappyai.core.network.safeApiCall
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Backend-backed [GroupRepository]. Every call goes through core:network's [safeApiCall], which maps
 * HttpException/IOException/timeout/serialization into [NetworkResult.Error] and rethrows
 * CancellationException so coroutine cancellation keeps working. DTO→domain mapping happens here.
 */
@Singleton
class RealGroupRepository @Inject constructor(
    private val api: GroupApi,
) : GroupRepository {

    override suspend fun createGroup(name: String): NetworkResult<String> =
        safeApiCall { api.createGroup(CreateGroupRequestDto(name = name)).id }

    override suspend fun getGroup(id: String): NetworkResult<Group> =
        safeApiCall { api.getGroup(id).toDomain() }

    override suspend fun joinGroup(
        id: String,
        name: String,
        budget: String,
        foodPreferences: String,
        dietaryRestrictions: String,
        area: String,
    ): NetworkResult<Unit> = safeApiCall {
        api.joinGroup(
            id = id,
            body = JoinGroupRequestDto(
                name = name,
                budget = budget,
                foodPreferences = foodPreferences,
                dietaryRestrictions = dietaryRestrictions,
                area = area,
            ),
        )
        Unit
    }

    override suspend fun suggest(id: String): NetworkResult<GroupSuggestion> =
        safeApiCall {
            val r = api.suggest(id)
            GroupSuggestion(r.suggestion, r.options.mapNotNull { it.toDomain() })
        }

    override suspend fun manageMember(id: String, memberId: String, action: MemberAction): NetworkResult<Unit> =
        safeApiCall { api.manageMember(id, MemberActionRequestDto(memberId, action.wire)); Unit }

    override suspend fun leave(id: String): NetworkResult<Unit> = safeApiCall { api.leave(id); Unit }

    override suspend fun deleteGroup(id: String): NetworkResult<Unit> = safeApiCall { api.deleteGroup(id); Unit }

    override suspend fun uploadAvatar(id: String, bytes: ByteArray, mimeType: String): NetworkResult<Unit> =
        safeApiCall {
            val body = bytes.toRequestBody(mimeType.toMediaType())
            api.uploadAvatar(id, MultipartBody.Part.createFormData("avatar", "avatar", body))
            Unit
        }

    override suspend fun vote(id: String, optionId: String): NetworkResult<Unit> =
        safeApiCall { api.vote(id, OptionRequestDto(optionId)); Unit }

    override suspend fun choose(id: String, optionId: String): NetworkResult<Unit> =
        safeApiCall { api.choose(id, OptionRequestDto(optionId)); Unit }

    override suspend fun saveBill(id: String, draft: BillDraft): NetworkResult<Unit> =
        safeApiCall { api.saveBill(id, draft.toRequest()); Unit }

    override suspend fun markPaid(id: String, memberKey: String, paid: Boolean): NetworkResult<Unit> =
        safeApiCall { api.markPaid(id, MarkPaidRequestDto(memberKey, paid)); Unit }

    override suspend fun deleteBill(id: String): NetworkResult<Unit> = safeApiCall { api.deleteBill(id); Unit }
}
