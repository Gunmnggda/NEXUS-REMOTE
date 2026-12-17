package com.nexusremote.controller.ui.theme

import android.content.Context
import androidx.compose.ui.graphics.Color

enum class NexusBackgroundStyle(
    val key: String,
    val label: String,
    val subtitle: String,
    val topColor: Color,
    val midColor: Color,
    val bottomColor: Color,
    val primaryGlow: Color,
    val secondaryGlow: Color,
    val isPureClear: Boolean = false,
    val isAnimeDark: Boolean = false,
    val isCobaltLiquid: Boolean = false
) {
    KACA_GELAP_ANIME(
        key = "KACA_GELAP_ANIME",
        label = "Kaca Gelap Anime",
        subtitle = "Kaca asap gelap monokrom · ilustrasi anime & aksen ///",
        topColor = Color(0xFF0A0B0E),
        midColor = Color(0xFF050608),
        bottomColor = Color(0xFF020203),
        primaryGlow = Color(0xFFFFFFFF),
        secondaryGlow = Color(0xFFD4D4D8),
        isPureClear = true,
        isAnimeDark = true,
        isCobaltLiquid = false
    ),
    KACA_BENING(
        key = "KACA_BENING",
        label = "Kaca Bening",
        subtitle = "Kaca obsidian jernih monokrom · tanpa warna biru/ungu",
        topColor = Color(0xFF0B0C0F),
        midColor = Color(0xFF050608),
        bottomColor = Color(0xFF020203),
        primaryGlow = Color(0xFFFFFFFF),
        secondaryGlow = Color(0xFFE4E4E7),
        isPureClear = true,
        isAnimeDark = false,
        isCobaltLiquid = false
    ),
    KACA_CAIR_BENING(
        key = "KACA_CAIR_BENING",
        label = "Kaca Cair Bening",
        subtitle = "Gelombang kaca cair biru kobalt · kilau lensa & tetesan air",
        topColor = Color(0xFF0C2A6E),
        midColor = Color(0xFF06163C),
        bottomColor = Color(0xFF020718),
        primaryGlow = Color(0xFF60A5FA),
        secondaryGlow = Color(0xFF38BDF8),
        isPureClear = false,
        isAnimeDark = false,
        isCobaltLiquid = true
    );

    companion object {
        fun fromKey(key: String?): NexusBackgroundStyle = when (key?.uppercase()) {
            "KACA_GELAP_ANIME" -> KACA_GELAP_ANIME
            "KACA_BENING" -> KACA_BENING
            "KACA_CAIR_BENING" -> KACA_CAIR_BENING
            else -> KACA_BENING
        }
    }
}

data class NexusGlassConfig(
    val glassTransparency: Float = 0.85f,
    val blurIntensity: Float = 24f,
    val borderOpacity: Float = 0.42f,
    val glowIntensity: Float = 0.65f,
    val animationSpeed: Float = 1.0f,
    val reducedAnimation: Boolean = false,
    val glassRadius: Float = 24f,
    val backgroundStyle: NexusBackgroundStyle = NexusBackgroundStyle.KACA_BENING,
    val dynamicLightEffects: Boolean = true,
    val monitoringRetentionCap: Int = 60,
    val autoRefreshEnabled: Boolean = true,
    val autoRefreshIntervalSec: Int = 20
)

class GlassSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("nexus_liquid_glass_prefs", Context.MODE_PRIVATE)

    fun load(): NexusGlassConfig {
        val schemaVer = prefs.getInt("theme_schema_version", 1)
        if (schemaVer < 3) {
            prefs.edit()
                .putString("background_style", NexusBackgroundStyle.KACA_BENING.key)
                .putFloat("glass_transparency", 0.85f)
                .putFloat("border_opacity", 0.42f)
                .putInt("theme_schema_version", 3)
                .apply()
        }
        return NexusGlassConfig(
            glassTransparency = prefs.getFloat("glass_transparency", 0.85f).coerceIn(0.15f, 0.95f),
            blurIntensity = prefs.getFloat("blur_intensity", 24f).coerceIn(0f, 36f),
            borderOpacity = prefs.getFloat("border_opacity", 0.42f).coerceIn(0.08f, 0.68f),
            glowIntensity = prefs.getFloat("glow_intensity", 0.65f).coerceIn(0f, 1f),
            animationSpeed = prefs.getFloat("animation_speed", 1.0f).coerceIn(0.4f, 2.0f),
            reducedAnimation = prefs.getBoolean("reduced_animation", false),
            glassRadius = prefs.getFloat("glass_radius", 24f).coerceIn(12f, 32f),
            backgroundStyle = NexusBackgroundStyle.fromKey(prefs.getString("background_style", NexusBackgroundStyle.KACA_BENING.key)),
            dynamicLightEffects = prefs.getBoolean("dynamic_light_effects", true),
            monitoringRetentionCap = prefs.getInt("monitoring_retention_cap", 60).coerceIn(15, 60),
            autoRefreshEnabled = prefs.getBoolean("auto_refresh_enabled", true),
            autoRefreshIntervalSec = prefs.getInt("auto_refresh_interval_sec", 20).coerceIn(5, 60)
        )
    }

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
            .putInt("theme_schema_version", 3)
            .putFloat("glass_transparency", config.glassTransparency.coerceIn(0.15f, 0.95f))
            .putFloat("blur_intensity", config.blurIntensity.coerceIn(0f, 36f))
            .putFloat("border_opacity", config.borderOpacity.coerceIn(0.08f, 0.68f))
            .putFloat("glow_intensity", config.glowIntensity.coerceIn(0f, 1f))
            .putFloat("animation_speed", config.animationSpeed.coerceIn(0.4f, 2.0f))
            .putBoolean("reduced_animation", config.reducedAnimation)
            .putFloat("glass_radius", config.glassRadius.coerceIn(12f, 32f))
            .putString("background_style", config.backgroundStyle.key)
            .putBoolean("dynamic_light_effects", config.dynamicLightEffects)
            .putInt("monitoring_retention_cap", config.monitoringRetentionCap)
            .putBoolean("auto_refresh_enabled", config.autoRefreshEnabled)
            .putInt("auto_refresh_interval_sec", config.autoRefreshIntervalSec)
            .apply()
    }
}
