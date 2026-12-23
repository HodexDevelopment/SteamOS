package com.hodex.steamos

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Bundle
import android.widget.Toast

class ShortcutReceiverActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
            val request = launcherApps.getPinItemRequest(intent)
            if (request != null && request.shortcutInfo != null) {
                val info = request.shortcutInfo!!
                val label = info.shortLabel?.toString() ?: info.longLabel?.toString() ?: "Winlator Game"
                val targetIntent = info.intent ?: Intent()
                val uri = targetIntent.toUri(Intent.URI_INTENT_SCHEME)

                val prefs = getSharedPreferences("steamos_prefs", Context.MODE_PRIVATE)
                val existing = prefs.getStringSet("pinned_shortcuts", emptySet())?.toMutableSet() ?: mutableSetOf()
                existing.add("$label|||$uri")
                prefs.edit().putStringSet("pinned_shortcuts", existing).apply()

                request.accept()
                Toast.makeText(this, "Ярлык «$label» добавлен в SteamOS!", Toast.LENGTH_LONG).show()
            }
        }
        finish()
    }
}
