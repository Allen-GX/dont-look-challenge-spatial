package top.allenxiang.xr.dontlook.ui.lobby

import androidx.compose.ui.graphics.ImageBitmap
import top.allenxiang.xr.dontlook.data.*

internal enum class Page { HOME, SERIES, BOARD, PROFILE, CREDITS, WORKSHOP, GAZE }

internal data class LobbyUiState(
    val page: Page = Page.HOME,
    val cover: ImageBitmap? = null,
    val local: List<LocalSeries> = emptyList(),
    val remote: RemoteSeries? = null,
    val address: String = "",
    val busy: Boolean = false,
    val status: String = "",
    val completed: Int = 0,
    val total: Int = 0,
    val notification: String? = null,
    val message: String = "",
    val failed: Boolean = false
)
