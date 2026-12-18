package top.allenxiang.xr.dontlook.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import top.allenxiang.xr.dontlook.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
