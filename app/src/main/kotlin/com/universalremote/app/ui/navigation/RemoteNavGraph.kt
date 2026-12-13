package com.universalremote.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.universalremote.app.ui.admin.IrDatabaseAdminScreen
import com.universalremote.app.ui.discovery.DiscoveryScreen
import com.universalremote.app.ui.home.HomeDashboardScreen
import com.universalremote.app.ui.remote.UniversalRemoteScreen
import com.universalremote.app.ui.secondary.DeviceSettingsScreen
import com.universalremote.app.ui.secondary.DiagnosticsScreen
import com.universalremote.app.ui.secondary.OnboardingScreen
import com.universalremote.app.ui.secondary.PairingScreen
import com.universalremote.app.ui.secondary.SettingsScreen
import com.universalremote.app.ui.splash.SplashScreen

object Routes {
    const val SPLASH = "splash"
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val REMOTE = "remote/{deviceId}"
    const val DISCOVERY = "discovery"
    const val PAIRING = "pairing/{deviceId}"
    const val DEVICE_SETTINGS = "device_settings/{deviceId}"
    const val DIAGNOSTICS = "diagnostics"
    const val SETTINGS = "settings"
    const val IR_DB_ADMIN = "ir_db_admin"

    fun remote(deviceId: String) = "remote/$deviceId"
    fun pairing(deviceId: String) = "pairing/$deviceId"
    fun deviceSettings(deviceId: String) = "device_settings/$deviceId"
}

@Composable
fun RemoteNavHost(onboardingCompleted: Boolean) {
    val navController = rememberNavController()
    val nextDestination by rememberUpdatedState(if (onboardingCompleted) Routes.HOME else Routes.ONBOARDING)

    NavHost(navController = navController, startDestination = Routes.SPLASH) {
        composable(Routes.SPLASH) {
            SplashScreen(
                onFinished = {
                    navController.navigate(nextDestination) {
                        popUpTo(Routes.SPLASH) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                onFinish = {
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.HOME) {
            HomeDashboardScreen(
                onOpenRemote = { deviceId -> navController.navigate(Routes.remote(deviceId)) },
                onAddDevice = { navController.navigate(Routes.DISCOVERY) },
                onOpenDiagnostics = { navController.navigate(Routes.DIAGNOSTICS) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenDeviceSettings = { deviceId -> navController.navigate(Routes.deviceSettings(deviceId)) }
            )
        }
        composable(
            route = Routes.REMOTE,
            arguments = listOf(navArgument("deviceId") { type = NavType.StringType })
        ) {
            UniversalRemoteScreen(
                onBack = { navController.popBackStack() },
                onOpenPairing = { deviceId -> navController.navigate(Routes.pairing(deviceId)) },
                onOpenDeviceSettings = { deviceId -> navController.navigate(Routes.deviceSettings(deviceId)) }
            )
        }
        composable(Routes.DISCOVERY) {
            DiscoveryScreen(
                onBack = { navController.popBackStack() },
                onDeviceSaved = { deviceId, requiresPairing ->
                    navController.popBackStack()
                    if (requiresPairing) {
                        navController.navigate(Routes.pairing(deviceId))
                    } else {
                        navController.navigate(Routes.remote(deviceId))
                    }
                }
            )
        }
        composable(
            route = Routes.PAIRING,
            arguments = listOf(navArgument("deviceId") { type = NavType.StringType })
        ) {
            PairingScreen(
                onBack = { navController.popBackStack() },
                onPaired = { deviceId ->
                    navController.popBackStack()
                    navController.navigate(Routes.remote(deviceId))
                }
            )
        }
        composable(
            route = Routes.DEVICE_SETTINGS,
            arguments = listOf(navArgument("deviceId") { type = NavType.StringType })
        ) {
            DeviceSettingsScreen(
                onBack = { navController.popBackStack() },
                onDeleted = {
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.HOME) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.DIAGNOSTICS) {
            DiagnosticsScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenDiagnostics = { navController.navigate(Routes.DIAGNOSTICS) },
                onOpenIrDatabaseAdmin = { navController.navigate(Routes.IR_DB_ADMIN) }
            )
        }
        composable(Routes.IR_DB_ADMIN) {
            IrDatabaseAdminScreen(onBack = { navController.popBackStack() })
        }
    }
}
