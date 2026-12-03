package org.tablatureanalyzer.app


import java.util.prefs.Preferences
import java.io.File

internal actual val IsAndroidPlatform: Boolean = false

actual object PlatformPreferences {
    private val preferences = Preferences.userNodeForPackage(PlatformPreferences::class.java)
    private val lastTabAutosave = TabAutosaveStore(File(System.getProperty("user.home"), ".tablature-analyzer/last-tab.ta"))

    actual fun get(key: String): String? = if (key == LAST_TAB_DOCUMENT_PREFERENCE) {
        lastTabAutosave.read() ?: preferences.get(key, null)
    } else {
        preferences.get(key, null)
    }

    actual fun put(key: String, value: String) {
        if (key == LAST_TAB_DOCUMENT_PREFERENCE) {
            lastTabAutosave.write(value)
            preferences.remove(key)
        } else {
            preferences.put(key, value)
        }
    }
}
