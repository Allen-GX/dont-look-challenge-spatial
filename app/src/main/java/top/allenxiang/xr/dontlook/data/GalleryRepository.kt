package top.allenxiang.xr.dontlook.data

import androidx.compose.ui.graphics.ImageBitmap
import top.allenxiang.xr.dontlook.domain.model.Level
import top.allenxiang.xr.dontlook.domain.model.Photo

interface GalleryRepository {
    fun photos(level: Level): List<Photo>
    fun image(p: Photo): ImageBitmap
}
