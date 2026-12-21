// The permissions pairing needs, and the refusals Android does not tell the app about
// (`probe-pairing` › Permissions without location, docs/UX.md A2, D2 and D2b).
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

/** What the wizard asks for at once: Nearby devices, and notifications from API 33 on. */
val PAIRING_PERMISSIONS: List<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        NEARBY_DEVICES + Manifest.permission.POST_NOTIFICATIONS
    } else {
        NEARBY_DEVICES
    }

/** Whether the app holds [permission]. */
fun Context.holds(permission: String): Boolean =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/** The Nearby devices permissions the app does not hold. */
fun Context.missingNearbyDevices(): List<String> = NEARBY_DEVICES.filterNot(::holds)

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

    /** Where to lead the person for the [missing] Nearby devices permissions. */
    fun route(missing: List<String>, showsRationale: (String) -> Boolean): PermissionRoute =
        permissionRoute(missing, ::deniedBefore, showsRationale)
}
