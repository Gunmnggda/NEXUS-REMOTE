package com.nexusremote.controller.ui.theme

import android.content.Context
import androidx.compose.ui.graphics.Color

enum class NexusBackgroundStyle(
    val key: String,
    val label: String,
    val topColor: Color,
    val midColor: Color,
    val bottomColor: Color,
    val primaryGlow: Color,
    val secondaryGlow: Color
) {
    AURORA_BIRU(
        key = "AURORA_BIRU",
        label = "Aurora Biru",
        topColor = Color(0xFF0E2954),
        midColor = Color(0xFF08142C),
        bottomColor = Color(0xFF040814),
        primaryGlow = Color(0xFF38BDF8),
        secondaryGlow = Color(0xFF8B5CF6)
    ),
    KACA_HITAM(
        key = "KACA_HITAM",
        label = "Kaca Hitam",
        topColor = Color(0xFF141824),
        midColor = Color(0xFF090B12),
        bottomColor = Color(0xFF020408),
        primaryGlow = Color(0xFF60A5FA),
        secondaryGlow = Color(0xFF34D399)
    ),
    SIAN_ELEKTRIK(
        key = "SIAN_ELEKTRIK",
        label = "Sian Elektrik",
        topColor = Color(0xFF0A344D),
        midColor = Color(0xFF061B2E),
        bottomColor = Color(0xFF030A14),
        primaryGlow = Color(0xFF22D3EE),
        secondaryGlow = Color(0xFF3B82F6)
    ),
    UNGU_KOSMIK(
        key = "UNGU_KOSMIK",
        label = "Ungu Kosmik",
        topColor = Color(0xFF26164D),
        midColor = Color(0xFF110C29),
        bottomColor = Color(0xFF050410),
        primaryGlow = Color(0xFFA78BFA),
        secondaryGlow = Color(0xFF22D3EE)
    );

    companion object {
        fun fromKey(key: String?): NexusBackgroundStyle =
            entries.firstOrNull { it.key == key } ?: AURORA_BIRU
    }
}

data class NexusGlassConfig(
    val glassTransparency: Float = 0.68f,
    val blurIntensity: Float = 18f,
    val borderOpacity: Float = 0.24f,
    val glowIntensity: Float = 0.55f,
    val animationSpeed: Float = 1.0f,
    val reducedAnimation: Boolean = false,
    val glassRadius: Float = 22f,
    val backgroundStyle: NexusBackgroundStyle = NexusBackgroundStyle.AURORA_BIRU,
    val dynamicLightEffects: Boolean = true,
    val monitoringRetentionCap: Int = 60,
    val autoRefreshEnabled: Boolean = true,
    val autoRefreshIntervalSec: Int = 20
)

class GlassSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("nexus_liquid_glass_prefs", Context.MODE_PRIVATE)

    fun load(): NexusGlassConfig = NexusGlassConfig(
        glassTransparency = prefs.getFloat("glass_transparency", 0.68f).coerceIn(0.35f, 0.92f),
        blurIntensity = prefs.getFloat("blur_intensity", 18f).coerceIn(0f, 36f),
        borderOpacity = prefs.getFloat("border_opacity", 0.24f).coerceIn(0.08f, 0.60f),
        glowIntensity = prefs.getFloat("glow_intensity", 0.55f).coerceIn(0f, 1f),
        animationSpeed = prefs.getFloat("animation_speed", 1.0f).coerceIn(0.4f, 2.0f),
        reducedAnimation = prefs.getBoolean("reduced_animation", false),
        glassRadius = prefs.getFloat("glass_radius", 22f).coerceIn(12f, 32f),
        backgroundStyle = NexusBackgroundStyle.fromKey(prefs.getString("background_style", null)),
        dynamicLightEffects = prefs.getBoolean("dynamic_light_effects", true),
        monitoringRetentionCap = prefs.getInt("monitoring_retention_cap", 60).coerceIn(15, 60),
        autoRefreshEnabled = prefs.getBoolean("auto_refresh_enabled", true),
        autoRefreshIntervalSec = prefs.getInt("auto_refresh_interval_sec", 20).coerceIn(5, 60)
    )

    fun loadServerBaseUrl(defaultUrl: String): String {
        val saved = prefs.getString("server_base_url", null)?.trim()
        return if (!saved.isNullOrBlank()) saved else defaultUrl.trimEnd('/')
    }

    fun saveServerBaseUrl(url: String) {
        prefs.edit().putString("server_base_url", url.trim().trimEnd('/')).apply()
    }

    fun loadLastUsername(): String {
        return prefs.getString("last_username", "")?.trim().orEmpty()
    }

    fun saveLastUsername(username: String) {
        prefs.edit().putString("last_username", username.trim()).apply()
    }

    fun save(config: NexusGlassConfig) {
        prefs.edit()
            .putFloat("glass_transparency", config.glassTransparency)
            .putFloat("blur_intensity", config.blurIntensity)
            .putFloat("border_opacity", config.borderOpacity)
            .putFloat("glow_intensity", config.glowIntensity)
            .putFloat("animation_speed", config.animationSpeed)
            .putBoolean("reduced_animation", config.reducedAnimation)
            .putFloat("glass_radius", config.glassRadius)
            .putString("background_style", config.backgroundStyle.key)
            .putBoolean("dynamic_light_effects", config.dynamicLightEffects)
            .putInt("monitoring_retention_cap", config.monitoringRetentionCap)
            .putBoolean("auto_refresh_enabled", config.autoRefreshEnabled)
            .putInt("auto_refresh_interval_sec", config.autoRefreshIntervalSec)
            .apply()
    }
}
