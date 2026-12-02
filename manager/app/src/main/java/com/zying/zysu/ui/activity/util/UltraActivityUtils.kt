package com.zying.zysu.ui.activity.util

import com.zying.zysu.ui.navigation.ManagerNavigator
import com.zying.zysu.ui.navigation.ManagerRoute
import android.content.Context
import androidx.lifecycle.LifecycleCoroutineScope
import com.zying.zysu.Natives
import app.entry.Launcher
import com.zying.zysu.ui.util.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.*
import android.net.Uri
import androidx.lifecycle.lifecycleScope
import com.zying.zysu.ui.component.ZipFileDetector
import com.zying.zysu.ui.component.ZipFileInfo
import com.zying.zysu.ui.component.ZipType
import com.zying.zysu.ui.component.Ak3FlashOptions
import com.zying.zysu.ui.screen.FlashIt
import kotlinx.coroutines.withContext
import androidx.core.content.edit

object UltraActivityUtils {

    suspend fun detectZipTypeAndShowConfirmation(
        activity: Launcher,
        zipUris: ArrayList<Uri>,
        onResult: (List<ZipFileInfo>) -> Unit
    ) {
        val infos = ZipFileDetector.detectAndParseZipFiles(activity, zipUris)
        withContext(Dispatchers.Main) { onResult(infos) }
    }

    fun navigateToFlashScreen(
        activity: Launcher,
        zipFiles: List<ZipFileInfo>,
        ak3Options: Ak3FlashOptions?,
        navigator: ManagerNavigator
    ) {
        activity.lifecycleScope.launch {
            val moduleUris = zipFiles.filter { it.type == ZipType.MODULE }.map { it.uri }
            val kernelFile = zipFiles.singleOrNull { it.type == ZipType.KERNEL }

            if (kernelFile != null && moduleUris.isEmpty() && ak3Options != null) {
                navigator.navigate(
                    ManagerRoute.Flash(
                        FlashIt.FlashAk3(
                            zipPath = kernelFile.stagedPath,
                            targetSlot = ak3Options.targetSlot,
                            useMkbootfs = ak3Options.useMkbootfs,
                        )
                    )
                )
            } else if (moduleUris.isNotEmpty() && kernelFile == null) {
                navigator.navigate(
                    ManagerRoute.Flash(
                        FlashIt.FlashModules(ArrayList(moduleUris))
                    )
                )
            }
        }
    }
}

object AppData {
    object DataRefreshManager {
        private val _superuserCount = MutableStateFlow(0)
        private val _moduleCount = MutableStateFlow(0)
        private val _isFullFeatured = MutableStateFlow(false)

        val superuserCount: StateFlow<Int> = _superuserCount.asStateFlow()
        val moduleCount: StateFlow<Int> = _moduleCount.asStateFlow()
        val isFullFeatured: StateFlow<Boolean> = _isFullFeatured.asStateFlow()

        fun refreshData() {
            val sc = getSuperuserCountUse()
            val mc = getModuleCountUse()
            val ff = isFullFeatured()
            if (_superuserCount.value != sc) _superuserCount.value = sc
            if (_moduleCount.value != mc) _moduleCount.value = mc
            if (_isFullFeatured.value != ff) _isFullFeatured.value = ff
        }
    }

    fun getSuperuserCountUse(): Int {
        return try {
            if (!rootAvailable()) return 0
            getSuperuserCount()
        } catch (_: Exception) {
            0
        }
    }

    fun getModuleCountUse(): Int {
        return try {
            if (!rootAvailable()) return 0
            getModuleCount()
        } catch (_: Exception) {
            0
        }
    }

    fun isFullFeatured(): Boolean {
        return Natives.isFullFeatured()
    }
}

object DataRefreshUtils {
    fun startDataRefreshCoroutine(scope: LifecycleCoroutineScope) {
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                AppData.DataRefreshManager.refreshData()
                delay(10000) // 10s，减少轮询频率
            }
        }
    }

    fun startSettingsMonitorCoroutine(
        scope: LifecycleCoroutineScope,
        activity: Launcher,
        settingsStateFlow: MutableStateFlow<Launcher.SettingsState>
    ) {
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                val prefs = activity.getSharedPreferences("settings", Context.MODE_PRIVATE)
                val newState = Launcher.SettingsState(
                    isHideOtherInfo = prefs.getBoolean("is_hide_other_info", false)
                )
                if (settingsStateFlow.value != newState) {
                    settingsStateFlow.value = newState
                }
                delay(5000) // 5s，减少轮询频率
            }
        }
    }

    fun refreshData(scope: LifecycleCoroutineScope) {
        scope.launch {
            AppData.DataRefreshManager.refreshData()
        }
    }
}

object DisplayUtils {
    fun applyCustomDpi(context: Context) {
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val customDpi = prefs.getInt("app_dpi", 0)

        if (customDpi > 0) {
            try {
                val resources = context.resources
                val metrics = resources.displayMetrics
                metrics.density = customDpi / 160f
                @Suppress("DEPRECATION")
                metrics.scaledDensity = customDpi / 160f
                metrics.densityDpi = customDpi
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
