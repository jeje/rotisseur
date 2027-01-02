// The permissions pairing needs, and the refusals Android does not tell the app about
// (`probe-pairing` › Permissions without location, `gateway-pairing` › Local network permission,
// docs/UX.md A2, D2, D2b and G1).
package org.rotisseur.system

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import org.rotisseur.pairing.PermissionRoute
import org.rotisseur.pairing.permissionRoute

/** Nearby devices: finding the probe, and connecting to its charger. Never location. */
val NEARBY_DEVICES: List<String> = listOf(
    Manifest.permission.BLUETOOTH_SCAN,
    Manifest.permission.BLUETOOTH_CONNECT,
)

/**
 * The local network, where a gateway is: a permission of its own from API 37 on; null below, where
 * Android asks nothing for it.
 */
val LOCAL_NETWORK: String? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) Manifest.permission.ACCESS_LOCAL_NETWORK else null

/**
 * What a request for Nearby devices asks: Android counts the local network among them, so that
 * one dialog grants both.
 */
val NEARBY_DEVICES_REQUEST: List<String> = NEARBY_DEVICES + listOfNotNull(LOCAL_NETWORK)

/** Notifications, a permission from API 33 on; null below, where Android grants them unasked. */
val NOTIFICATIONS: String? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.POST_NOTIFICATIONS else null

/** Whether the app holds [permission]. */
fun Context.holds(permission: String): Boolean =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/**
 * The Nearby devices permissions a probe in Bluetooth range needs and the app does not hold. The
 * local network is not one of them: a phone that refuses it still pairs over Bluetooth.
 */
fun Context.missingNearbyDevices(): List<String> = NEARBY_DEVICES.filterNot(::holds)

/** The local network permission when a gateway needs it and the app does not hold it, or nothing. */
fun Context.missingLocalNetwork(): List<String> = listOfNotNull(LOCAL_NETWORK).filterNot(::holds)

/**
 * The permissions the person refused before. Android tells only whether to show a rationale,
 * which it stops doing both before the first request and after the second refusal; the app tells
 * the two apart by recording the first refusal.
 */
class PermissionRefusals(context: Context) {
    private val preferences = context.getSharedPreferences("permission-refusals", Context.MODE_PRIVATE)

    /** Whether the person refused [permission] before, and has not allowed it since. */
    fun deniedBefore(permission: String): Boolean = preferences.getBoolean(permission, false)

    /**
     * Records the answers to Android's request: a refusal after which Android asks for a
     * rationale is the first one; a granted permission is no longer refused.
     */
    fun record(granted: Map<String, Boolean>, showsRationale: (String) -> Boolean) {
        preferences.edit {
            for ((permission, isGranted) in granted) {
                when {
                    isGranted -> remove(permission)
                    showsRationale(permission) -> putBoolean(permission, true)
                }
            }
        }
    }

    /** Forgets the refusals of the permissions the app now holds, allowed in the settings. */
    fun forgetGranted(isGranted: (String) -> Boolean) {
        val allowed = preferences.all.keys.filter(isGranted)
        if (allowed.isNotEmpty()) preferences.edit { allowed.forEach(::remove) }
    }

    /** Where to lead the person for the [missing] permissions, Nearby devices or the local network. */
    fun route(missing: List<String>, showsRationale: (String) -> Boolean): PermissionRoute =
        permissionRoute(missing, ::deniedBefore, showsRationale)
}
