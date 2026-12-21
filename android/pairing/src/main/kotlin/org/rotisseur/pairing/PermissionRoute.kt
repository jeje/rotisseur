// Where to lead the person for the permissions still missing: Android's request, or the app's
// system settings once Android no longer shows it (`probe-pairing` › Permissions without location,
// docs/UX.md D2b).
package org.rotisseur.pairing

/** How to get the permissions still missing. */
enum class PermissionRoute { REQUEST, SETTINGS }

/**
 * The route for the [missing] permissions. Android shows a request until a permission is refused
 * twice; after the first refusal it asks for a rationale, after the second it stops asking. So a
 * permission refused before, for which Android no longer asks for a rationale, takes the person to
 * the settings. [deniedBefore] tells whether the person refused a permission before, which the app
 * records; [showsRationale] is Android's `shouldShowRequestPermissionRationale`.
 */
fun permissionRoute(
    missing: Collection<String>,
    deniedBefore: (String) -> Boolean,
    showsRationale: (String) -> Boolean,
): PermissionRoute {
    require(missing.isNotEmpty()) { "no permission missing" }
    return if (missing.any { deniedBefore(it) && !showsRationale(it) }) {
        PermissionRoute.SETTINGS
    } else {
        PermissionRoute.REQUEST
    }
}
