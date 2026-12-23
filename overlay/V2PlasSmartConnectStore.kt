// DEST: core/V2PlasSmartConnectStore.kt
package com.v2ray.ang.core

import android.content.Context
import android.content.Intent
import com.v2ray.ang.handler.MmkvManager

/**
 * Process-safe storage for Smart Connect preferences and diagnostics.
 *
 * VPN services run in :daemon while settings UI runs in the app process.
 * SharedPreferences is not a reliable cross-process store, so live values are
 * written to MmkvManager's MULTI_PROCESS_MODE settings store.
 */
internal object V2PlasSmartConnectStore {
    private const val LEGACY_FILE = "v2plas_smart_connect_v1"
    private const val KEY_PREFIX = "v2plas_smart_connect_v1."
    private const val MIGRATION_KEY = KEY_PREFIX + "__migration_version"
    private const val MIGRATION_VERSION = "2"
    private val migrationLock = Any()

    fun preferences(context: Context): Preferences {
        migrateLegacyPreferences(context.applicationContext)
        return Preferences()
    }

    fun notifyDnsSettingsChanged(context: Context) {
        val app = context.applicationContext
        val action = app.packageName + ".action.V2PLAS_SMART_CONNECT_DNS_SETTINGS_CHANGED"
        try {
            app.sendBroadcast(Intent(action).setPackage(app.packageName))
        } catch (_: RuntimeException) {
            // The next connection will still read the persisted MMKV values.
        }
    }

    private fun storageKey(key: String): String = KEY_PREFIX + key

    private fun migrateLegacyPreferences(context: Context) {
        if (MmkvManager.decodeSettingsString(MIGRATION_KEY) == MIGRATION_VERSION) return
        synchronized(migrationLock) {
            if (MmkvManager.decodeSettingsString(MIGRATION_KEY) == MIGRATION_VERSION) return
            try {
                val legacy = context.getSharedPreferences(LEGACY_FILE, Context.MODE_PRIVATE)
                legacy.all.forEach { (key, value) ->
                    val destination = storageKey(key)
                    when (value) {
                        is Boolean -> MmkvManager.encodeSettings(destination, value)
                        is String -> MmkvManager.encodeSettings(destination, value)
                        is Int -> MmkvManager.encodeSettings(destination, value)
                        is Long -> MmkvManager.encodeSettings(destination, value)
                        is Float -> MmkvManager.encodeSettings(destination, value)
                        is Set<*> -> MmkvManager.encodeSettings(
                            destination,
                            value.filterIsInstance<String>().toMutableSet()
                        )
                    }
                }
                MmkvManager.encodeSettings(MIGRATION_KEY, MIGRATION_VERSION)
            } catch (_: RuntimeException) {
                // Leave the migration marker unset so a later access can retry.
            }
        }
    }

    class Preferences internal constructor() {
        fun getBoolean(key: String, defaultValue: Boolean): Boolean =
            MmkvManager.decodeSettingsBool(storageKey(key), defaultValue)

        fun getString(key: String, defaultValue: String?): String? =
            MmkvManager.decodeSettingsString(storageKey(key), defaultValue)

        fun getInt(key: String, defaultValue: Int): Int =
            MmkvManager.decodeSettingsInt(storageKey(key), defaultValue)

        fun getLong(key: String, defaultValue: Long): Long =
            MmkvManager.decodeSettingsLong(storageKey(key), defaultValue)

        fun edit(): Editor = Editor()
    }

    class Editor internal constructor() {
        private val pending = LinkedHashMap<String, Any?>()

        fun putBoolean(key: String, value: Boolean): Editor = apply {
            pending[key] = value
        }

        fun putString(key: String, value: String?): Editor = apply {
            pending[key] = value
        }

        fun putInt(key: String, value: Int): Editor = apply {
            pending[key] = value
        }

        fun putLong(key: String, value: Long): Editor = apply {
            pending[key] = value
        }

        fun apply() {
            pending.forEach { (key, value) ->
                val destination = storageKey(key)
                when (value) {
                    null -> MmkvManager.encodeSettings(destination, null as String?)
                    is Boolean -> MmkvManager.encodeSettings(destination, value)
                    is String -> MmkvManager.encodeSettings(destination, value)
                    is Int -> MmkvManager.encodeSettings(destination, value)
                    is Long -> MmkvManager.encodeSettings(destination, value)
                }
            }
        }
    }
}
