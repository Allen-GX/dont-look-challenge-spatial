package top.allenxiang.xr.dontlook.ui.lobby

import androidx.compose.ui.graphics.ImageBitmap
import top.allenxiang.xr.dontlook.data.*

internal enum class Page { HOME, BOARD, PROFILE, CREDITS, WORKSHOP, GAZE }

internal data class LobbyUiState(
    val page: Page = Page.HOME,
    val cover: ImageBitmap? = null,
    val local: List<LocalLevel> = emptyList(),
    val remote: List<RemoteLevel> = emptyList(),
    val address: String = "",
    val busy: Boolean = false,
    val completed: Int = 0,
    val total: Int = 0,
    val message: String = "",
    val failed: Boolean = false
)
