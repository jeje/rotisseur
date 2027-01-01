// Brings every surface of the watch up to the cooks held: the ongoing activity at once, the tile and
// the complication by asking the system to fetch them again (`watch-companion` › When the phone
// sends).
package org.rotisseur.wear

import android.content.ComponentName
import android.content.Context
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester

/** Refreshes the ongoing activity, the tile and the complication from [received], at [nowMillis]. */
fun refreshSurfaces(context: Context, received: Received?, nowMillis: Long) {
    CookOngoing.update(context, received, nowMillis)
    TileService.getUpdater(context).requestUpdate(CookTileService::class.java)
    ComplicationDataSourceUpdateRequester
        .create(context, ComponentName(context, CookComplicationService::class.java))
        .requestUpdateAll()
}
