package com.bykite.mortisespace

import android.app.Application
import android.content.pm.ApplicationInfo
import android.util.Log
import com.bykite.mortisespace.render.ProceduralMaterialLibrary
import com.bykite.mortisespace.state.MortiseStudioStore
import com.pico.spatial.ui.foundation.dsl.launch

class MortiseSpaceApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Log.e("MortiseSpace", "MortiseSpaceApplication onCreate: booting PICO Spatial app v3.0.0-local (7 joints + mortisecore)")
        ProceduralMaterialLibrary.prewarmBitmapsAsync(assets)
        MortiseStudioStore.restorePersistence(this)
        MortiseStudioStore.startTrial()
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            MortiseStudioStore.registerDebugReceiver(this)
        }
        launch(::mainApp)
    }
}
