package com.tappyai.app.groupdining.data

import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Retrofit contract for Group Dining. Built from the shared [retrofit2.Retrofit] (core:network) so
 * the [com.tappyai.core.network.AuthInterceptor] attaches `Authorization: Bearer …` for own-host
 * calls. Create/join/suggest require it (401/403 otherwise); the GET is public on the backend
 * (anyone with the link can view a group) but the interceptor harmlessly attaches the token anyway.
 */
interface GroupApi {

    @POST("api/group")
    suspend fun createGroup(@Body body: CreateGroupRequestDto): CreateGroupResponseDto

    @GET("api/group")
    suspend fun getGroup(@Query("id") id: String): GroupDto

    @POST("api/group/{id}/join")
    suspend fun joinGroup(
        @Path("id") id: String,
        @Body body: JoinGroupRequestDto,
    ): JoinGroupResponseDto

    @POST("api/group/{id}/suggest")
    suspend fun suggest(@Path("id") id: String): SuggestResponseDto

    /** The leader accepts / declines a request or removes a member. */
    @POST("api/group/{id}/members")
    suspend fun manageMember(@Path("id") id: String, @Body body: MemberActionRequestDto): GroupOkDto

    /** A member leaves, or a person withdraws a request still waiting. The leader deletes the group instead. */
    @POST("api/group/{id}/leave")
    suspend fun leave(@Path("id") id: String): GroupOkDto

    /** Leader only; members, requests, votes and bills go with it. */
    @DELETE("api/group/{id}")
    suspend fun deleteGroup(@Path("id") id: String): GroupOkDto

    /** Leader only (403 otherwise): one image part named `avatar` (the server sniffs the bytes, caps 3 MB, strips the metadata). */
    @Multipart
    @POST("api/group/{id}/avatar")
    suspend fun uploadAvatar(@Path("id") id: String, @Part avatar: MultipartBody.Part): GroupAvatarResponseDto

    /** One vote per person, changeable until the decision; 409 `already_decided` when someone settled it first. */
    @POST("api/group/{id}/vote")
    suspend fun vote(@Path("id") id: String, @Body body: OptionRequestDto): VoteResponseDto

    /** The leader settles a tie (everyone voted, no majority). */
    @POST("api/group/{id}/choose")
    suspend fun choose(@Path("id") id: String, @Body body: OptionRequestDto): VoteResponseDto

    /** Enter or replace the bill: the caller becomes its payer; only the payer edits it afterwards (403 `payer_only`). */
    @PUT("api/group/{id}/bill")
    suspend fun saveBill(@Path("id") id: String, @Body body: BillRequestDto): GroupBillResponseDto

    /** The payer marks a person as paid back, or unmarks. */
    @PATCH("api/group/{id}/bill")
    suspend fun markPaid(@Path("id") id: String, @Body body: MarkPaidRequestDto): GroupBillResponseDto

    /** The payer or the leader removes the bill. */
    @DELETE("api/group/{id}/bill")
    suspend fun deleteBill(@Path("id") id: String): GroupOkDto
}
