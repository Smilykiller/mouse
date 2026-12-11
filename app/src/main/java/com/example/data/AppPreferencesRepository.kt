package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.AppSettings
import com.example.model.ConnectionMode
import com.example.model.CustomMacroTile
import com.example.model.DesktopOs
import com.example.model.DeviceHistoryItem
import com.example.model.GamepadPresets
import com.example.model.KeyboardCatalog
import com.example.model.MousePadTheme
import com.example.model.TouchpadLayout
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Encapsulates all persistent AirGlide user preferences, onboarding state,
 * device history (including MAC & OS metadata for Wake-on-LAN), and custom macros.
 */
class AppPreferencesRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("airglide_prefs", Context.MODE_PRIVATE)

    fun getOrCreateDeviceId(): String {
        val existing = prefs.getString("device_id", null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString().substring(0, 8)
        prefs.edit().putString("device_id", created).apply()
        return created
    }

    var hasCompletedOnboarding: Boolean
        get() = prefs.getBoolean("onboarding_completed", false)
        set(value) = prefs.edit().putBoolean("onboarding_completed", value).apply()

    var showTelemetryCapsule: Boolean
        get() = prefs.getBoolean("show_telemetry_capsule", true)
        set(value) = prefs.edit().putBoolean("show_telemetry_capsule", value).apply()

    var showContextStrip: Boolean
        get() = prefs.getBoolean("show_context_strip", true)
        set(value) = prefs.edit().putBoolean("show_context_strip", value).apply()

    var inertialScrollEnabled: Boolean
        get() = prefs.getBoolean("inertial_scroll", true)
        set(value) = prefs.edit().putBoolean("inertial_scroll", value).apply()

    var autoFailoverEnabled: Boolean
        get() = prefs.getBoolean("auto_failover", true)
        set(value) = prefs.edit().putBoolean("auto_failover", value).apply()

    var walkAwayLockEnabled: Boolean
        get() = prefs.getBoolean("walk_away_lock", false)
        set(value) = prefs.edit().putBoolean("walk_away_lock", value).apply()

    var useVolumeNavigation: Boolean
        get() = prefs.getBoolean("volume_navigation", true)
        set(value) = prefs.edit().putBoolean("volume_navigation", value).apply()

    var manualTarget: Boolean
        get() = prefs.getBoolean("manual_target", false)
        set(value) = prefs.edit().putBoolean("manual_target", value).apply()

    fun loadAppSettings(suggestedIp: String): AppSettings {
        val savedIp = prefs.getString("target_ip", "") ?: ""
        return AppSettings(
            targetHostIp = if (savedIp.isNotBlank()) savedIp else suggestedIp,
            targetPort = prefs.getInt("target_port", 5055),
            sensitivity = prefs.getFloat("sensitivity", 1.3f),
            scrollSensitivity = prefs.getFloat("scroll_sensitivity", 1.0f),
            invertScroll = prefs.getBoolean("invert_scroll", false),
            hapticFeedback = prefs.getBoolean("haptics", true)
        )
    }

    fun saveTarget(ip: String, port: Int, manual: Boolean) {
        prefs.edit()
            .putString("target_ip", ip)
            .putInt("target_port", port)
            .putBoolean("manual_target", manual)
            .apply()
    }

    fun saveSensitivity(value: Float) = prefs.edit().putFloat("sensitivity", value).apply()
    fun saveScrollSensitivity(value: Float) = prefs.edit().putFloat("scroll_sensitivity", value).apply()
    fun saveInvertScroll(value: Boolean) = prefs.edit().putBoolean("invert_scroll", value).apply()
    fun saveHaptics(value: Boolean) = prefs.edit().putBoolean("haptics", value).apply()

    fun loadLayout(): TouchpadLayout =
        runCatching { TouchpadLayout.valueOf(prefs.getString("layout", TouchpadLayout.SPLIT.name)!!) }
            .getOrDefault(TouchpadLayout.SPLIT)

    fun saveLayout(layout: TouchpadLayout) = prefs.edit().putString("layout", layout.name).apply()

    fun loadTheme(): MousePadTheme {
        val id = prefs.getString("trackpad_theme", MousePadTheme.STEALTH.id)
        return MousePadTheme.values().firstOrNull { it.id == id } ?: MousePadTheme.STEALTH
    }

    fun saveTheme(theme: MousePadTheme) = prefs.edit().putString("trackpad_theme", theme.id).apply()

    fun loadCustomImagePath(): String? = prefs.getString("custom_trackpad_image_path", null)

    fun saveCustomImagePath(path: String?, theme: MousePadTheme) {
        prefs.edit()
            .putString("custom_trackpad_image_path", path)
            .putString("trackpad_theme", theme.id)
            .apply()
    }

    fun loadConnectionMode(): ConnectionMode =
        runCatching { ConnectionMode.valueOf(prefs.getString("connection_mode", ConnectionMode.WIFI_UDP.name)!!) }
            .getOrDefault(ConnectionMode.WIFI_UDP)

    fun saveConnectionMode(mode: ConnectionMode) =
        prefs.edit().putString("connection_mode", mode.name).apply()

    fun loadLastBluetoothDevice(): Pair<String?, String?> =
        prefs.getString("last_bt_address", null) to prefs.getString("last_bt_name", null)

    fun saveLastBluetoothDevice(address: String, name: String) {
        prefs.edit()
            .putString("last_bt_address", address)
            .putString("last_bt_name", name)
            .apply()
    }

    fun loadQuickKeys(): List<String> {
        val raw = prefs.getString("custom_quick_keys", null)
        if (raw.isNullOrBlank()) return KeyboardCatalog.DEFAULT_KEY_CODES
        val parsed = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(8)
        return parsed.ifEmpty { KeyboardCatalog.DEFAULT_KEY_CODES }
    }

    fun saveQuickKeys(keys: List<String>) {
        prefs.edit().putString("custom_quick_keys", keys.joinToString(",")).apply()
    }

    fun loadGamepadPresetName(): String = prefs.getString("gamepad_preset", "Default") ?: "Default"

    fun loadGamepadKeyMap(presetName: String): Map<String, String> {
        if (presetName == "Custom") {
            val raw = prefs.getString("gamepad_custom_map", null)
            if (!raw.isNullOrBlank()) {
                runCatching {
                    val obj = JSONObject(raw)
                    val out = GamepadPresets.DEFAULT_MAP.toMutableMap()
                    obj.keys().forEach { k -> out[k] = obj.getString(k) }
                    return out
                }
            }
        }
        return GamepadPresets.PRESETS[presetName] ?: GamepadPresets.DEFAULT_MAP
    }

    fun saveGamepadPreset(presetName: String) {
        prefs.edit().putString("gamepad_preset", presetName).remove("gamepad_custom_map").apply()
    }

    fun saveCustomGamepadMap(map: Map<String, String>) {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit()
            .putString("gamepad_preset", "Custom")
            .putString("gamepad_custom_map", obj.toString())
            .apply()
    }

    fun loadCustomMacroTiles(): List<CustomMacroTile> {
        val raw = prefs.getString("custom_macro_tiles_v1", null)
        if (raw.isNullOrBlank()) {
            val defaults = listOf(
                CustomMacroTile("snip", "Snipping Tool", "Win + Shift + S", "crop", 0xFF0284C7, "HOTKEY", "WIN+SHIFT+S"),
                CustomMacroTile("taskmgr", "Task Manager", "Ctrl + Shift + Esc", "dashboard", 0xFF10B981, "HOTKEY", "CTRL+SHIFT+ESC"),
                CustomMacroTile("closeapp", "Close Window", "Alt + F4", "close", 0xFFEF4444, "HOTKEY", "ALT+F4"),
                CustomMacroTile("explorer", "File Explorer", "Win + E", "folder", 0xFFF59E0B, "HOTKEY", "WIN+E")
            )
            saveCustomMacroTiles(defaults)
            return defaults
        }
        return runCatching {
            val jsonArr = JSONArray(raw)
            buildList {
                for (i in 0 until jsonArr.length()) {
                    val obj = jsonArr.getJSONObject(i)
                    add(
                        CustomMacroTile(
                            id = obj.getString("id"),
                            title = obj.getString("title"),
                            subtitle = obj.optString("subtitle", ""),
                            iconName = obj.optString("iconName", "bolt"),
                            colorHex = obj.optLong("colorHex", 0xFF8B5CF6),
                            actionType = obj.optString("actionType", "HOTKEY"),
                            actionPayload = obj.optString("actionPayload", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomMacroTiles(list: List<CustomMacroTile>) {
        runCatching {
            val jsonArr = JSONArray()
            for (item in list) {
                jsonArr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("title", item.title)
                        put("subtitle", item.subtitle)
                        put("iconName", item.iconName)
                        put("colorHex", item.colorHex)
                        put("actionType", item.actionType)
                        put("actionPayload", item.actionPayload)
                    }
                )
            }
            prefs.edit().putString("custom_macro_tiles_v1", jsonArr.toString()).apply()
        }
    }

    fun loadDeviceHistory(defaultIp: String, defaultPort: Int): List<DeviceHistoryItem> {
        val set = prefs.getStringSet("device_history", null)
        val items = mutableListOf<DeviceHistoryItem>()
        if (!set.isNullOrEmpty()) {
            for (raw in set) {
                val parts = raw.split("|")
                if (parts.size >= 3) {
                    items.add(
                        DeviceHistoryItem(
                            name = parts[0],
                            ipAddress = parts[1],
                            port = parts[2].toIntOrNull() ?: 5055,
                            lastUsedMs = parts.getOrNull(3)?.toLongOrNull() ?: 0L,
                            os = DesktopOs.fromCode(parts.getOrNull(4)),
                            macAddress = parts.getOrNull(5) ?: ""
                        )
                    )
                }
            }
            items.sortByDescending { it.lastUsedMs }
        }
        if (items.isEmpty() && defaultIp.isNotBlank()) {
            items.add(DeviceHistoryItem("Main Workstation", defaultIp, defaultPort, System.currentTimeMillis()))
            saveHistorySet(items)
        }
        return items
    }

    fun saveHistorySet(items: List<DeviceHistoryItem>) {
        val set = items.map {
            "${it.name}|${it.ipAddress}|${it.port}|${it.lastUsedMs}|${it.os.code}|${it.macAddress}"
        }.toSet()
        prefs.edit().putStringSet("device_history", set).apply()
    }
}
