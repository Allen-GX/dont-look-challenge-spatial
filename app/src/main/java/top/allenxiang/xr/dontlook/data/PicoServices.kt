package top.allenxiang.xr.dontlook.data

import android.content.Context
import android.util.Log
import com.bytedance.pico.matrix.proto.v2.AUTH_TYPE
import com.bytedance.pico.matrix.proto.v2.SignInRequest
import com.bytedance.pico.platformsdk.business.Platform
import com.bytedance.pico.platformsdk.jni.ppfLeaderboardFilterType.ppfLeaderboard_FilterNone
import com.bytedance.pico.platformsdk.jni.ppfLeaderboardStartAt.ppfLeaderboard_StartAtTop
import com.bytedance.pico.platformsdk.message.LeaderboardEntry
import com.pico.pps.sdk.auth.PicoSignInClient
import com.pico.pps.sdk.base.*
import com.pico.pps.sdk.leaderboard.LeaderboardClient
import kotlinx.coroutines.*
import top.allenxiang.xr.dontlook.Session
import top.allenxiang.xr.dontlook.domain.model.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class Account(val uid: String, val name: String, val avatar: String)
internal data class RowScore(val rank: Int, val standing: Standing, val avatar: String, val mine: Boolean)
internal data class BoardData(val rows: List<RowScore> = emptyList(), val message: String = "")

private const val BOARD = "dontlook_china_rank"
private const val FIRST_PAGE = 0
private const val TAG = "DontLookPPS"

private suspend fun <T : Any> Task<T>.awaitData(): T = suspendCancellableCoroutine { c ->
    fun fail(code: Int? = null) {
        if (c.isActive) c.resumeWithException(IllegalStateException("PPS ${code ?: -1}"))
    }
    addOnSuccessListener(object : OnSuccessListener<T> {
        override fun onSuccess(result: MatrixResult<T>) {
            val value = result.data
            if (result.isSuccess() && value != null) {
                if (c.isActive) c.resume(value)
            } else fail(result.errorInfo?.errorCode)
        }
    })
    addOnFailureListener(object : OnFailureListener {
        override fun onFailure(exc: Exception) = fail((exc as? PPSSDKException)?.error?.errorCode)
    })
    addOnCancelListener(object : OnCancelListener {
        override fun onCancel() = fail()
    })
}

private suspend fun <T> attempt(timeout: Long, action: String, block: suspend () -> T): T? {
    return runCatching { withTimeout(timeout) { block() } }.getOrElse {
        currentCoroutineContext().ensureActive()
        val code = it.message?.takeIf { m -> m.matches(Regex("PPS -?[0-9]+")) }.orEmpty()
        Log.w(TAG, "$action ${it.javaClass.simpleName} $code")
        null
    }
}

internal class PicoServices(private val context: Context) {
    @Suppress("DEPRECATION")
    suspend fun login(interactive: Boolean): Account? {
        PPSSdkCore.init()
        val checker = PicoSignInClient.getApiAvailableChecker(context)
        val client = PicoSignInClient.getSignInClient(context)
        if (checker.isGetAuthorizedScopesAvailable && checker.isGetUserInfoAvailable) {
            val grant = attempt(3000, "scopes") { client.getAuthorizedScopes().awaitData() }
            if (grant != null && "user_info" in grant.authorizedScopes) {
                val user = attempt(4000, "profile") { client.getUserInfo().awaitData().loginUser }
                if (user != null && !user.openUid.isNullOrBlank() && user.openUid == grant.openUid)
                    return Account(user.openUid, user.displayName.orEmpty(), user.avatarUrl.orEmpty())
            }
        }
        if (!interactive || !checker.isSignInAvailable) return null
        val request = SignInRequest.Builder().scopeList(listOf("user_info"))
            .authType(AUTH_TYPE.ID_TOKEN).build()
        val signed = try {
            withTimeout(60000) { client.signIn(request).awaitData() }
        } catch (e: CancellationException) {
            if (checker.isCancelAuthorizationAvailable) client.cancelAuthorization()
            throw e
        }
        val user = signed.userInfo
        val full = if (checker.isGetUserInfoAvailable && (user?.openUid.isNullOrBlank() ||
            user?.displayName.isNullOrBlank() || user?.avatarUrl.isNullOrBlank()))
            attempt(4000, "profile") { client.getUserInfo().awaitData().loginUser } else null
        val uid = (user?.openUid?.ifBlank { null } ?: full?.openUid)?.takeIf { it.isNotBlank() } ?: return null
        if (full != null && full.openUid != uid) return null
        return Account(uid, full?.displayName ?: user?.displayName.orEmpty(), full?.avatarUrl ?: user?.avatarUrl.orEmpty())
    }

    suspend fun ready(uid: String) {
        val client = PicoSignInClient.getSignInClient(context)
        if (PicoSignInClient.getApiAvailableChecker(context).isGetAuthorizedScopesAvailable) {
            val grant = client.getAuthorizedScopes().awaitData()
            check(grant.openUid == uid && "user_info" in grant.authorizedScopes)
        }
        LeaderboardClient.init(context)
        while (!Platform.getCoreApi().isInitialized()) delay(120)
    }

    private val ranks by lazy { LeaderboardClient.getLeaderboardClient(context) }
    private fun LeaderboardEntry.record() = extraData?.let { Standing.parse(score, it) }

    suspend fun own(uid: String): Standing? {
        val entries = ranks.getEntriesByIds(BOARD, 1, FIRST_PAGE, ppfLeaderboard_StartAtTop, listOf(uid)).awaitData()
        return entries.entryList.firstOrNull { it.user?.id == uid }?.record()
    }

    suspend fun post(entry: Standing) {
        // Never force a lower-quality result over a better score from another device.
        ranks.writeEntry(BOARD, entry.progress.key, entry.payload(), false).awaitData()
    }

    suspend fun top(uid: String): List<RowScore> {
        val entries = ranks.getEntries(BOARD, 50, FIRST_PAGE, ppfLeaderboard_FilterNone, ppfLeaderboard_StartAtTop).awaitData()
        return entries.entryList.mapNotNull { row ->
            val player = row.user ?: return@mapNotNull null
            val record = row.record() ?: return@mapNotNull null
            RowScore(row.rank, record, player.smallImageUrl?.ifBlank { null } ?: player.imageUrl.orEmpty(), player.id == uid)
        }.sortedBy { it.standing.progress.key }.take(10).mapIndexed { i, row -> row.copy(rank = i + 1) }
    }
}

internal suspend fun Session.connect(platform: PicoServices) {
    signingIn = true
    val profile = attempt(72000, "signIn") { platform.login(authAttempt > 0) }
    library.useAccount(profile?.uid, profile?.name)
    account = profile
    signingIn = false
    revision++
    if (external == null && !level.available(library.progress())) level = Level.ONE
    Log.i(TAG, if (profile == null) "Guest" else "Profile ready")
}

internal suspend fun Session.sync(platform: PicoServices) {
    if (external != null) return
    val player = account ?: return
    val name = library.nickname
    board = BoardData(message = "正在同步…")
    val ready = attempt(7500, "connect") { platform.ready(player.uid) }
    if (ready == null) {
        board = BoardData(message = "总榜暂时无法连接")
        return
    }
    val previous = attempt(4200, "personal") { platform.own(player.uid) }
    if (name != library.nickname) return
    if (previous?.name == name) {
        library.merge(previous.progress)
        revision++
    }
    val local = library.progress()
    val shouldPost = local.count > 0 && (previous == null || local.key < previous.progress.key)
    val pending = shouldPost && attempt(5000, "publish") { platform.post(Standing(name, local)) } == null
    val rows = attempt(6000, "read") { platform.top(player.uid) }
    if (rows != null) Log.i(TAG, "Leaderboard ready")
    board = BoardData(rows.orEmpty(), when {
        rows == null -> "总榜暂时无法连接"
        pending -> "成绩待同步"
        rows.isEmpty() -> "暂无通关成绩"
        else -> ""
    })
}
