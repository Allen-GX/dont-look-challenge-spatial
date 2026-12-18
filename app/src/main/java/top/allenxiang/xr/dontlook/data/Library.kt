package top.allenxiang.xr.dontlook.data

import top.allenxiang.xr.dontlook.domain.model.*

import android.content.Context
import android.graphics.ImageDecoder
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.edit

class Library(private val context: Context) : GalleryRepository {
    private val prefs = context.getSharedPreferences("challenge", Context.MODE_PRIVATE)
    internal val workshop by lazy { Workshop(context.noBackupFilesDir.resolve("workshop-v1")) }
    internal var lastSeries: String?
        get() = prefs.getString("selected_series", null)
        set(value) { prefs.edit { putString("selected_series", value) } }

    internal fun lastChapter(key: String) = prefs.getString("series_chapter_$key", null)
    internal fun rememberChapter(key: String, id: String?) {
        prefs.edit { putString("series_chapter_$key", id) }
    }

    var gazeNoticeAccepted: Boolean
        get() = prefs.getBoolean("gaze_notice_v2", false)
        set(value) { prefs.edit { putBoolean("gaze_notice_v2", value) } }

    private val decks by lazy {
        context.assets.open("collection.csv").bufferedReader().useLines(::collection)
    }
    override fun photos(level: Level) = decks.getValue(level)
    override fun image(p: Photo) = ImageDecoder.decodeBitmap(
        p.localFile?.let { ImageDecoder.createSource(it) } ?: ImageDecoder.createSource(context.assets, p.asset)
    ) { decoder, info, _ ->
        val longest = maxOf(info.size.width, info.size.height)
        if (longest > 1920) {
            decoder.setTargetSize(info.size.width * 1920 / longest, info.size.height * 1920 / longest)
        }
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }.asImageBitmap()

    private val guest by lazy {
        prefs.getString("guest", null) ?: run {
            val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            val generated = "用户_" + List(5) { alphabet.random() }.joinToString("")
            prefs.edit { putString("guest", generated) }
            generated
        }
    }

    private fun digest(text: String) = java.security.MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    private var account = "guest"
    private var defaultName = guest
    fun useAccount(uid: String?, name: String?) {
        account = uid?.let(::digest) ?: "guest"
        defaultName = cleanName(name.orEmpty()).ifEmpty { guest }
    }

    var nickname: String
        get() = prefs.getString("name_$account", null) ?: defaultName
        set(value) {
            val name = cleanName(value)
            prefs.edit {
                if (name.isEmpty() || name == defaultName) remove("name_$account")
                else putString("name_$account", name)
            }
        }

    private val profile get() = digest("$account:$nickname")
    fun progress() = Progress.decode(prefs.getString("portrait_best_v2_$profile", null).orEmpty()) ?: Progress()

    fun merge(times: Progress): Progress {
        val current = progress()
        val merged = current.merged(times)
        if (current != merged) prefs.edit { putString("portrait_best_v2_$profile", merged.encode()) }
        return merged
    }

    private fun Score.qualifies(end: End) =
        end == End.CLEARED && !endless && passed == ROUNDS && penalty in 0 until PENALTY_LIMIT

    fun save(level: Level, score: Score, end: End): Boolean {
        if (!score.qualifies(end)) return false
        val before = progress()
        return merge(Progress(mapOf(level to score.penalty))) != before
    }
}
