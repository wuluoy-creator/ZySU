package com.zying.zysu.ui.navigation

import android.os.Parcelable
import androidx.navigation3.runtime.NavKey
import com.zying.zysu.ui.screen.FlashIt
import com.zying.zysu.ui.viewmodel.SuperUserViewModel
import com.zying.zysu.ui.viewmodel.TemplateViewModel
import kotlinx.parcelize.Parcelize

@Parcelize
sealed class ManagerRoute : NavKey, Parcelable {
    data object Home : ManagerRoute()
    data object Authorization : ManagerRoute()
    data object Modules : ManagerRoute()
    data object Settings : ManagerRoute()

    data object Install : ManagerRoute()
    data class Flash(val request: FlashIt) : ManagerRoute()
    data class ModuleAction(val moduleId: String) : ManagerRoute()
    data object Repository : ManagerRoute()
    data object RepositorySources : ManagerRoute()
    data class RepositoryModule(val sourceId: String, val moduleId: String) : ManagerRoute()

    data class Profile(val app: SuperUserViewModel.AppInfo) : ManagerRoute()
    data object Templates : ManagerRoute()
    data class TemplateEditor(val template: TemplateViewModel.TemplateInfo, val readOnly: Boolean = true) : ManagerRoute()
    data object AuthorizationPolicies : ManagerRoute()
    data object AuthorizationRecords : ManagerRoute()

    data object KernelPolicy : ManagerRoute()
    data object MountIsolation : ManagerRoute()
    data object Diagnostics : ManagerRoute()
    data object KernelLogs : ManagerRoute()
    data object Sumh : ManagerRoute()
    data object FeatureControl : ManagerRoute()
    data object MoreSettings : ManagerRoute()
    data object Partitions : ManagerRoute()
    data class Ramdisk(val partitionName: String, val targetSlot: String?) : ManagerRoute()
}
