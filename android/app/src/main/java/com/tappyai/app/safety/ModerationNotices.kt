package com.tappyai.app.safety

import androidx.annotation.StringRes
import com.tappyai.app.R
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Violation notices and appeals (web `GET /api/moderation/decisions`, `POST /api/moderation/decisions/{id}/appeal`; iOS
 * Settings → Thông báo kiểm duyệt). Both routes answer 404 while the server flag `p8.moderationNotices`
 * (MODERATION_ADMIN_ENABLED) is off, so the app draws the entry only when [SafetyFlags.moderationNotices] is true and treats a
 * 404 as "no notices", never as an error.
 */
interface ModerationNoticesApi {
    @GET("api/moderation/decisions")
    suspend fun decisions(): Response<ModerationDecisionsDto>

    @POST("api/moderation/decisions/{id}/appeal")
    suspend fun appeal(@Path("id") id: String, @Body body: AppealBodyDto): Response<AppealAckDto>
}

@Serializable
data class ModerationDecisionsDto(val decisions: List<ModerationDecisionDto> = emptyList())

@Serializable
data class ModerationDecisionDto(
    val id: String,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("rule_group") val ruleGroup: String = "",
    val outcome: String = "",
    @SerialName("restrict_days") val restrictDays: Int? = null,
    @SerialName("strike_expires_at") val strikeExpiresAt: String? = null,
    val appeal: AppealStateDto? = null,
    @SerialName("can_appeal") val canAppeal: Boolean = false,
)

@Serializable
data class AppealStateDto(val status: String? = null, @SerialName("created_at") val createdAt: String? = null)

@Serializable
data class AppealBodyDto(val message: String)

@Serializable
data class AppealAckDto(val ok: Boolean = false, val status: String? = null)

/** What the author reads for one decision about their own content. */
enum class NoticeOutcome(val wire: String) {
    Warning("warning"), ContentRemoved("content_removed"), Restricted("restricted"), Banned("banned");

    companion object {
        /** Null for a value from a newer server: shown as a generic notice. */
        fun fromWire(value: String?): NoticeOutcome? = entries.firstOrNull { it.wire == value }
    }
}

/** The server's rule: an appeal is 10 to 1000 characters (after trimming). */
const val APPEAL_MIN_CHARS = 10
const val APPEAL_MAX_CHARS = 1000

/** The appeal window the web ladder uses (`LADDER.appealWindowDays`); the server decides `can_appeal`, this is only for the intro sentence. */
const val APPEAL_WINDOW_DAYS = 30

fun isValidAppeal(text: String): Boolean = text.trim().length in APPEAL_MIN_CHARS..APPEAL_MAX_CHARS

/** The words for an outcome; [days] fills "restricted for N days". */
@StringRes
fun NoticeOutcome?.labelRes(): Int = when (this) {
    NoticeOutcome.Warning -> R.string.notices_outcome_warning
    NoticeOutcome.ContentRemoved -> R.string.notices_outcome_content_removed
    NoticeOutcome.Restricted -> R.string.notices_outcome_restricted
    NoticeOutcome.Banned -> R.string.notices_outcome_banned
    null -> R.string.notices_outcome_other
}

/** The rule group's display name, or null for a group added later (the caller then shows the raw id, never a raw key). */
@StringRes
fun ruleGroupRes(group: String): Int? = when (group) {
    "spam" -> R.string.notices_rule_spam
    "harassment" -> R.string.notices_rule_harassment
    "hate" -> R.string.notices_rule_hate
    "sexual" -> R.string.notices_rule_sexual
    "violence_selfharm" -> R.string.notices_rule_violence_selfharm
    "scam_misinfo" -> R.string.notices_rule_scam_misinfo
    "impersonation" -> R.string.notices_rule_impersonation
    "ip_privacy" -> R.string.notices_rule_ip_privacy
    "illegal_goods" -> R.string.notices_rule_illegal_goods
    "child_safety" -> R.string.notices_rule_child_safety
    else -> null
}

/** The line under a decision that has an appeal (pending / upheld / reversed), or null for a status this build does not know. */
@StringRes
fun appealStatusRes(status: String?): Int? = when (status) {
    "pending" -> R.string.notices_appeal_pending
    "upheld" -> R.string.notices_appeal_upheld
    "reversed" -> R.string.notices_appeal_reversed
    else -> null
}

/** `yyyy-MM-dd` of a server timestamp, or the raw text when it does not parse. */
fun noticeDate(iso: String): String =
    if (Regex("""^\d{4}-\d{2}-\d{2}""").containsMatchIn(iso)) iso.substring(0, 10) else iso

sealed interface NoticesLoad {
    data class Loaded(val notices: List<ModerationDecisionDto>) : NoticesLoad
    data object Failed : NoticesLoad
}

sealed interface AppealResult {
    data object Sent : AppealResult
    data object Failed : AppealResult
}

/** HTTP status of the list call to what the screen shows: 404 = the feature is off = no notices (iOS does the same). */
fun noticesFor(status: Int, body: ModerationDecisionsDto?): NoticesLoad = when {
    status == 404 -> NoticesLoad.Loaded(emptyList())
    status in 200..299 && body != null -> NoticesLoad.Loaded(body.decisions)
    else -> NoticesLoad.Failed
}

@Singleton
class ModerationNoticesRepository @Inject constructor(private val api: ModerationNoticesApi) {
    suspend fun load(): NoticesLoad = try {
        val r = api.decisions()
        noticesFor(r.code(), r.body())
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        NoticesLoad.Failed
    }

    suspend fun appeal(id: String, message: String): AppealResult {
        if (!isValidAppeal(message)) return AppealResult.Failed
        return try {
            if (api.appeal(id, AppealBodyDto(message.trim())).isSuccessful) AppealResult.Sent else AppealResult.Failed
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            AppealResult.Failed
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object ModerationNoticesApiModule {
    @Provides
    @Singleton
    fun provideModerationNoticesApi(retrofit: Retrofit): ModerationNoticesApi = retrofit.create(ModerationNoticesApi::class.java)
}
