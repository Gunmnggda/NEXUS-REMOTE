@file:OptIn(ExperimentalLayoutApi::class)

package com.nexusremote.agent

import android.Manifest
import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import com.nexusremote.agent.ui.AgentWelcomeDoorScreen
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.nexusremote.agent.hardware.HardwareController
import com.nexusremote.agent.live.AgentLiveState
import com.nexusremote.agent.live.LiveProjectionVault
import com.nexusremote.agent.security.AgentSecureStore
import com.nexusremote.agent.service.NexusAccessibilityService
import com.nexusremote.agent.service.NexusDeviceAdminReceiver
import com.nexusremote.agent.service.NexusForegroundService
import com.nexusremote.agent.service.NexusKeepAliveReceiver
import com.nexusremote.agent.service.NexusReconnectJobService
import com.nexusremote.agent.service.NexusScreenShareService
import com.nexusremote.agent.ui.LiveScreenConsentActivity
import com.nexusremote.agent.update.AgentAppUpdater
import com.nexusremote.agent.update.AgentUpdateInfo
import com.nexusremote.agent.update.AgentUpdateInstallBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class AgentNavTab(val label: String, val icon: ImageVector) {
    HOME("Beranda", Icons.Rounded.Home),
    PERMISSIONS("Izin", Icons.Rounded.VerifiedUser),
    SECURITY("Keamanan", Icons.Rounded.Security),
    HISTORY("Riwayat", Icons.Rounded.History),
    THEME("Tema", Icons.Rounded.Tune)
}

private enum class AgentBackgroundStyle(
    val key: String,
    val label: String,
    val subtitle: String,
    val isPureClear: Boolean,
    val isAnimeDark: Boolean,
    val isCobaltLiquid: Boolean,
    val isConanComic: Boolean,
    val isSaitamaComic: Boolean,
    val isCrimsonLady: Boolean,
    val centerTint: Color,
    val midBg: Color,
    val deepBg: Color,
    val topOrb: Color,
    val bottomOrb: Color,
    val primaryGlow: Color,
    val secondaryGlow: Color
) {
    KACA_GELAP_ANIME(
        key = "KACA_GELAP_ANIME",
        label = "Kaca Gelap Anime",
        subtitle = "Artwork monokrom gelap asap perak dengan panel kaca berasap & aksen ///",
        isPureClear = true,
        isAnimeDark = true,
        isCobaltLiquid = false,
        isConanComic = false,
        isSaitamaComic = false,
        isCrimsonLady = false,
        centerTint = Color(0xFF14151A),
        midBg = Color(0xFF08090C),
        deepBg = Color(0xFF030304),
        topOrb = Color(0x22FFFFFF),
        bottomOrb = Color(0x16D4D4D8),
        primaryGlow = Color(0xFFFFFFFF),
        secondaryGlow = Color(0xFFD4D4D8)
    ),
    KACA_BENING(
        key = "KACA_BENING",
        label = "Kaca Bening",
        subtitle = "Kaca kristal gelap monokrom bersih berkilau di atas obsidian pekat",
        isPureClear = true,
        isAnimeDark = false,
        isCobaltLiquid = false,
        isConanComic = false,
        isSaitamaComic = false,
        isCrimsonLady = false,
        centerTint = Color(0xFF111216),
        midBg = Color(0xFF07080A),
        deepBg = Color(0xFF020203),
        topOrb = Color(0x1CFFFFFF),
        bottomOrb = Color(0x12E4E4E7),
        primaryGlow = Color(0xFFFFFFFF),
        secondaryGlow = Color(0xFFE4E4E7)
    ),
    KACA_CAIR_BENING(
        key = "KACA_CAIR_BENING",
        label = "Kaca Cair Bening",
        subtitle = "Panel kaca cair biru safir kobalt bercahaya dengan efek tetesan air",
        isPureClear = false,
        isAnimeDark = false,
        isCobaltLiquid = true,
        isConanComic = false,
        isSaitamaComic = false,
        isCrimsonLady = false,
        centerTint = Color(0xFF1642A6),
        midBg = Color(0xFF071A4A),
        deepBg = Color(0xFF020718),
        topOrb = Color(0x4060A5FA),
        bottomOrb = Color(0x3038BDF8),
        primaryGlow = Color(0xFF60A5FA),
        secondaryGlow = Color(0xFF38BDF8)
    ),
    DETEKTIF_CONAN_KOMIK(
        key = "DETEKTIF_CONAN_KOMIK",
        label = "Detektif Conan Komik",
        subtitle = "Kolase komik manga & kaca pembesar emas-merah ala detektif",
        isPureClear = false,
        isAnimeDark = false,
        isCobaltLiquid = false,
        isConanComic = true,
        isSaitamaComic = false,
        isCrimsonLady = false,
        centerTint = Color(0xFF281B11),
        midBg = Color(0xFF120C08),
        deepBg = Color(0xFF070504),
        topOrb = Color(0x34FBBF24),
        bottomOrb = Color(0x28EF4444),
        primaryGlow = Color(0xFFFBBF24),
        secondaryGlow = Color(0xFFEF4444)
    ),
    SAITAMA_KOMIK(
        key = "SAITAMA_KOMIK",
        label = "Saitama Komik",
        subtitle = "Panel manga One-Punch & jas koran dengan aksen kuning pahlawan",
        isPureClear = false,
        isAnimeDark = false,
        isCobaltLiquid = false,
        isConanComic = false,
        isSaitamaComic = true,
        isCrimsonLady = false,
        centerTint = Color(0xFF1D1D24),
        midBg = Color(0xFF0D0D11),
        deepBg = Color(0xFF050507),
        topOrb = Color(0x30FACC15),
        bottomOrb = Color(0x24EF4444),
        primaryGlow = Color(0xFFFACC15),
        secondaryGlow = Color(0xFFEF4444)
    ),
    PUTRI_PITA_MERAH(
        key = "PUTRI_PITA_MERAH",
        label = "Putri Pita Merah",
        subtitle = "Obsidian pekat & kaca cair sutra merah delima elegan",
        isPureClear = false,
        isAnimeDark = false,
        isCobaltLiquid = false,
        isConanComic = false,
        isSaitamaComic = false,
        isCrimsonLady = true,
        centerTint = Color(0xFF340816),
        midBg = Color(0xFF140309),
        deepBg = Color(0xFF050103),
        topOrb = Color(0x38F43F5E),
        bottomOrb = Color(0x26FCA5A5),
        primaryGlow = Color(0xFFF43F5E),
        secondaryGlow = Color(0xFFFCA5A5)
    );

    val hasComicHalftone: Boolean
        get() = isConanComic || isSaitamaComic

    val hasHeroShowcase: Boolean
        get() = isAnimeDark || isConanComic || isSaitamaComic || isCrimsonLady

    companion object {
        fun fromKey(key: String?): AgentBackgroundStyle = when (key?.uppercase()) {
            "KACA_GELAP_ANIME" -> KACA_GELAP_ANIME
            "KACA_CAIR_BENING", "AURORA_BIRU", "SIAN_ELEKTRIK" -> KACA_CAIR_BENING
            "DETEKTIF_CONAN_KOMIK" -> DETEKTIF_CONAN_KOMIK
            "SAITAMA_KOMIK" -> SAITAMA_KOMIK
            "PUTRI_PITA_MERAH" -> PUTRI_PITA_MERAH
            "KACA_BENING" -> KACA_BENING
            else -> KACA_BENING
        }
    }
}

private data class AgentGlassConfig(
    val style: AgentBackgroundStyle = AgentBackgroundStyle.KACA_BENING,
    val transparency: Float = 0.85f,
    val blurDp: Float = 24f,
    val borderOpacity: Float = 0.40f,
    val glowIntensity: Float = 0.65f,
    val cornerRadius: Float = 24f
) {
    val isPureClear: Boolean get() = style.isPureClear
    val isAnimeDark: Boolean get() = style.isAnimeDark
    val isCobaltLiquid: Boolean get() = style.isCobaltLiquid
    val isConanComic: Boolean get() = style.isConanComic
    val isSaitamaComic: Boolean get() = style.isSaitamaComic
    val isCrimsonLady: Boolean get() = style.isCrimsonLady
    val hasComicHalftone: Boolean get() = style.hasComicHalftone
    val hasHeroShowcase: Boolean get() = style.hasHeroShowcase
}

private val LocalAgentGlassConfig = compositionLocalOf { AgentGlassConfig() }

private object AgentPalette {
    val IsPureClear: Boolean
        @Composable get() = LocalAgentGlassConfig.current.isPureClear

    val IsAnimeDark: Boolean
        @Composable get() = LocalAgentGlassConfig.current.isAnimeDark

    val IsCobaltLiquid: Boolean
        @Composable get() = LocalAgentGlassConfig.current.isCobaltLiquid

    val IsConanComic: Boolean
        @Composable get() = LocalAgentGlassConfig.current.isConanComic

    val IsSaitamaComic: Boolean
        @Composable get() = LocalAgentGlassConfig.current.isSaitamaComic

    val IsCrimsonLady: Boolean
        @Composable get() = LocalAgentGlassConfig.current.isCrimsonLady

    val PrimaryAccent: Color
        @Composable get() = when {
            IsConanComic -> Color(0xFFFBBF24)
            IsSaitamaComic -> Color(0xFFFACC15)
            IsCrimsonLady -> Color(0xFFF43F5E)
            IsCobaltLiquid -> Color(0xFF93C5FD)
            else -> Color(0xFFFAFAFA)
        }

    val SecondaryAccent: Color
        @Composable get() = when {
            IsConanComic -> Color(0xFFFDE68A)
            IsSaitamaComic -> Color(0xFFEF4444)
            IsCrimsonLady -> Color(0xFFFCA5A5)
            IsCobaltLiquid -> Color(0xFF60A5FA)
            else -> Color(0xFFE4E4E7)
        }

    val VioletAccent: Color
        @Composable get() = when {
            IsConanComic -> Color(0xFFEF4444)
            IsSaitamaComic -> Color(0xFFFDE047)
            IsCrimsonLady -> Color(0xFFFB7185)
            IsCobaltLiquid -> Color(0xFF38BDF8)
            else -> Color(0xFFD4D4D8)
        }

    val VioletChipText: Color
        @Composable get() = when {
            IsConanComic -> Color(0xFFFEF3C7)
            IsSaitamaComic -> Color(0xFFFEF9C3)
            IsCrimsonLady -> Color(0xFFFFE4E6)
            IsCobaltLiquid -> Color(0xFFDBEAFE)
            else -> Color(0xFFF4F4F5)
        }

    val VioletChipBg: Color
        @Composable get() = when {
            IsConanComic -> Color(0x36B45309)
            IsSaitamaComic -> Color(0x36CA8A04)
            IsCrimsonLady -> Color(0x38BE123C)
            IsCobaltLiquid -> Color(0x361D4ED8)
            else -> Color(0x1EFFFFFF)
        }

    val EmeraldOk: Color
        @Composable get() = when {
            IsConanComic -> Color(0xFFFDE68A)
            IsSaitamaComic -> Color(0xFFFACC15)
            IsCrimsonLady -> Color(0xFFFDA4AF)
            IsCobaltLiquid -> Color(0xFF34D399)
            IsAnimeDark -> Color(0xFF22C55E)
            else -> Color(0xFFFAFAFA)
        }

    val EmeraldStrong: Color
        @Composable get() = when {
            IsConanComic -> Color(0xFFFBBF24)
            IsSaitamaComic -> Color(0xFFEAB308)
            IsCrimsonLady -> Color(0xFFF43F5E)
            IsCobaltLiquid -> Color(0xFF10B981)
            IsAnimeDark -> Color(0xFF22C55E)
            else -> Color(0xFFE4E4E7)
        }

    val EmeraldSoftText: Color
        @Composable get() = when {
            IsConanComic -> Color(0xFFFEF3C7)
            IsSaitamaComic -> Color(0xFFFEF9C3)
            IsCrimsonLady -> Color(0xFFFFE4E6)
            IsCobaltLiquid -> Color(0xFFA7F3D0)
            else -> Color(0xFFF4F4F5)
        }

    val EmeraldBg: Color
        @Composable get() = when {
            IsConanComic -> Color(0x28FBBF24)
            IsSaitamaComic -> Color(0x28FACC15)
            IsCrimsonLady -> Color(0x2AF43F5E)
            IsCobaltLiquid -> Color(0x2810B981)
            else -> Color(0x1EFFFFFF)
        }

    val EmeraldBorder: Color
        @Composable get() = when {
            IsConanComic -> Color(0x58FBBF24)
            IsSaitamaComic -> Color(0x58FACC15)
            IsCrimsonLady -> Color(0x58F43F5E)
            IsCobaltLiquid -> Color(0x5534D399)
            else -> Color(0x40FFFFFF)
        }

    val AmberWarn: Color
        @Composable get() = when {
            IsConanComic -> Color(0xFFFBBF24)
            IsSaitamaComic -> Color(0xFFFACC15)
            IsCrimsonLady -> Color(0xFFFDA4AF)
            IsCobaltLiquid -> Color(0xFF93C5FD)
            else -> Color(0xFFE4E4E7)
        }

    val AmberSoftText: Color
        @Composable get() = when {
            IsConanComic -> Color(0xFFFEF3C7)
            IsSaitamaComic -> Color(0xFFFEF08A)
            IsCrimsonLady -> Color(0xFFFFE4E6)
            IsCobaltLiquid -> Color(0xFFDBEAFE)
            else -> Color(0xFFE4E4E7)
        }

    val AmberStrong: Color
        @Composable get() = when {
            IsConanComic -> Color(0xFFEF4444)
            IsSaitamaComic -> Color(0xFFF59E0B)
            IsCrimsonLady -> Color(0xFFE11D48)
            IsCobaltLiquid -> Color(0xFF60A5FA)
            else -> Color(0xFFD4D4D8)
        }

    val AmberBg: Color
        @Composable get() = when {
            IsConanComic -> Color(0x26EF4444)
            IsSaitamaComic -> Color(0x26FACC15)
            IsCrimsonLady -> Color(0x26E11D48)
            IsCobaltLiquid -> Color(0x263B82F6)
            else -> Color(0x18FFFFFF)
        }

    val RoseAlert: Color
        @Composable get() = when {
            IsConanComic || IsSaitamaComic -> Color(0xFFEF4444)
            IsCrimsonLady -> Color(0xFFE11D48)
            IsCobaltLiquid -> Color(0xFFFB7185)
            else -> Color(0xFFE4E4E7)
        }

    val RoseLight: Color
        @Composable get() = when {
            IsConanComic || IsSaitamaComic -> Color(0xFFFCA5A5)
            IsCrimsonLady -> Color(0xFFFDA4AF)
            IsCobaltLiquid -> Color(0xFFFDA4AF)
            else -> Color(0xFFF4F4F5)
        }

    val RoseBg: Color
        @Composable get() = when {
            IsConanComic || IsSaitamaComic -> Color(0x22EF4444)
            IsCrimsonLady -> Color(0x24F43F5E)
            IsCobaltLiquid -> Color(0x1EF43F5E)
            else -> Color(0x18FFFFFF)
        }

    val CanvasDeep: Color
        @Composable get() = when {
            IsCrimsonLady -> Color.White
            IsCobaltLiquid -> Color(0xFF030A1C)
            else -> Color(0xFF090A0D)
        }

    val InnerSurface: Color
        @Composable get() {
            val cfg = LocalAgentGlassConfig.current
            return when {
                cfg.isConanComic -> Color(0x701B130D)
                cfg.isSaitamaComic -> Color(0x70121216)
                cfg.isCrimsonLady -> Color(0x6E270712)
                cfg.isCobaltLiquid -> Color(0x36103278)
                cfg.isAnimeDark -> Color(0x660B0C10)
                else -> Color.White.copy(alpha = ((1f - cfg.transparency) * 0.14f + 0.045f).coerceIn(0.04f, 0.20f))
            }
        }

    val InnerBorder: Color
        @Composable get() = when {
            IsConanComic -> Color(0x52FBBF24)
            IsSaitamaComic -> Color(0x4CFACC15)
            IsCrimsonLady -> Color(0x55F43F5E)
            IsCobaltLiquid -> Color(0x5893C5FD)
            else -> Color(0x38FFFFFF)
        }

    val TextPrimary: Color
        @Composable get() = Color(0xFFFAFAFA)

    val TextBody: Color
        @Composable get() = when {
            IsConanComic -> Color(0xFFF5EBDC)
            IsSaitamaComic -> Color(0xFFF4F4F5)
            IsCrimsonLady -> Color(0xFFFFEBF0)
            IsCobaltLiquid -> Color(0xFFE2E8F0)
            else -> Color(0xFFE4E4E7)
        }

    val TextMuted: Color
        @Composable get() = when {
            IsConanComic -> Color(0xFFD6BFA2)
            IsSaitamaComic -> Color(0xFFA1A1AA)
            IsCrimsonLady -> Color(0xFFFDA4AF)
            IsCobaltLiquid -> Color(0xFFCBD5E1)
            else -> Color(0xFFA1A1AA)
        }

    val HintText: Color
        @Composable get() = when {
            IsConanComic -> Color(0xFFFDE68A)
            IsSaitamaComic -> Color(0xFFFEF08A)
            IsCrimsonLady -> Color(0xFFFCA5A5)
            IsCobaltLiquid -> Color(0xFF93C5FD)
            else -> Color(0xFFD4D4D8)
        }
}

private val AgentPureClearColorScheme = darkColorScheme(
    primary = Color(0xFFFAFAFA),
    onPrimary = Color(0xFF090A0D),
    secondary = Color(0xFFE4E4E7),
    onSecondary = Color(0xFF090A0D),
    tertiary = Color(0xFFD4D4D8),
    background = Color(0xFF020203),
    surface = Color(0xFF0A0B0E),
    onBackground = Color(0xFFFAFAFA),
    onSurface = Color(0xFFFAFAFA),
    outline = Color(0x55FFFFFF),
    outlineVariant = Color(0x28FFFFFF)
)

private val AgentCobaltColorScheme = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF030A1C),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF030A1C),
    tertiary = Color(0xFF93C5FD),
    background = Color(0xFF020718),
    surface = Color(0xFF07163C),
    onBackground = Color(0xFFF8FAFC),
    onSurface = Color(0xFFF8FAFC),
    outline = Color(0x7093C5FD),
    outlineVariant = Color(0x3693C5FD)
)

private val AgentConanColorScheme = darkColorScheme(
    primary = Color(0xFFFBBF24),
    onPrimary = Color(0xFF140D05),
    secondary = Color(0xFFEF4444),
    onSecondary = Color.White,
    tertiary = Color(0xFFFDE68A),
    background = Color(0xFF070504),
    surface = Color(0xFF150E09),
    onBackground = Color(0xFFFAFAFA),
    onSurface = Color(0xFFFAFAFA),
    outline = Color(0x70FBBF24),
    outlineVariant = Color(0x38EF4444)
)

private val AgentSaitamaColorScheme = darkColorScheme(
    primary = Color(0xFFFACC15),
    onPrimary = Color(0xFF09090B),
    secondary = Color(0xFFEF4444),
    onSecondary = Color.White,
    tertiary = Color(0xFFFEF08A),
    background = Color(0xFF050507),
    surface = Color(0xFF141418),
    onBackground = Color(0xFFFAFAFA),
    onSurface = Color(0xFFFAFAFA),
    outline = Color(0x70FACC15),
    outlineVariant = Color(0x38EF4444)
)

private val AgentCrimsonColorScheme = darkColorScheme(
    primary = Color(0xFFF43F5E),
    onPrimary = Color.White,
    secondary = Color(0xFFFCA5A5),
    onSecondary = Color(0xFF140207),
    tertiary = Color(0xFFE11D48),
    background = Color(0xFF050103),
    surface = Color(0xFF20060F),
    onBackground = Color(0xFFFAFAFA),
    onSurface = Color(0xFFFAFAFA),
    outline = Color(0x70F43F5E),
    outlineVariant = Color(0x38FCA5A5)
)

private enum class UpfrontPermStep(val title: String, val subtitle: String, val index: Int) {
    RUNTIME_LOC_CAM(
        "Lokasi & Pemindai QR",
        "Mengaktifkan lokasi perangkat dan pemindai QR awal.",
        1
    ),
    BG_LOCATION(
        "Sinkronisasi Lokasi Latar",
        "Menjaga pembaruan posisi tetap aktif di latar belakang.",
        2
    ),
    ACCESSIBILITY(
        "Layanan Sistem NEXUS",
        "Mengaktifkan proteksi aplikasi dan navigasi sentuh jarak jauh.",
        3
    ),
    BATTERY(
        "Prioritas Layanan Latar",
        "Menjaga koneksi tetap stabil tanpa terputus penghemat daya.",
        4
    ),
    OVERLAY(
        "Tampilan Lapisan Layar",
        "Menampilkan panel konfirmasi ringan saat dibutuhkan.",
        5
    ),
    ADMIN(
        "Pengelola Kunci Layar (Opsional)",
        "Mengaktifkan fitur kunci layar cepat jarak jauh.",
        6
    ),
    LIVE_PROJECTION(
        "Siaga Tampilan Layar (1x)",
        "Menyimpan izin sesi layar sekali di awal agar tidak berulang.",
        7
    )
}

class AgentMainActivity : ComponentActivity() {
    @OptIn(ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = AgentSecureStore(applicationContext)
        val hardware = HardwareController(applicationContext)
        val updater = AgentAppUpdater(applicationContext)
        val httpClient = OkHttpClient()

        fun normalizeServerUrl(input: String): String {
            var cleaned = input.trim().trimEnd('/')
            if (cleaned.isBlank()) return ""
            if (!cleaned.startsWith("http://", ignoreCase = true) && !cleaned.startsWith("https://", ignoreCase = true)) {
                cleaned = if (cleaned.contains(":") && cleaned.first().isDigit()) {
                    "http://$cleaned"
                } else {
                    "https://$cleaned"
                }
            }
            return cleaned.trimEnd('/')
        }

        fun requestBatteryOptimizationExemption() {
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            )
            runCatching { startActivity(intent) }.onFailure {
                runCatching {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
        }

        setContent {
            var agentGlassConfig by remember {
                mutableStateOf(
                    AgentGlassConfig(
                        style = AgentBackgroundStyle.fromKey(store.agentThemeStyle),
                        transparency = store.agentGlassTransparency,
                        blurDp = store.agentGlassBlur,
                        borderOpacity = store.agentBorderOpacity,
                        glowIntensity = store.agentGlowIntensity,
                        cornerRadius = store.agentGlassRadius
                    )
                )
            }

            fun updateAgentGlassConfig(transform: (AgentGlassConfig) -> AgentGlassConfig) {
                val next = transform(agentGlassConfig)
                agentGlassConfig = next
                store.agentThemeStyle = next.style.key
                store.agentGlassTransparency = next.transparency
                store.agentGlassBlur = next.blurDp
                store.agentBorderOpacity = next.borderOpacity
                store.agentGlowIntensity = next.glowIntensity
                store.agentGlassRadius = next.cornerRadius
            }

            CompositionLocalProvider(LocalAgentGlassConfig provides agentGlassConfig) {
                MaterialTheme(
                    colorScheme = when {
                        agentGlassConfig.isConanComic -> AgentConanColorScheme
                        agentGlassConfig.isSaitamaComic -> AgentSaitamaColorScheme
                        agentGlassConfig.isCrimsonLady -> AgentCrimsonColorScheme
                        agentGlassConfig.isCobaltLiquid -> AgentCobaltColorScheme
                        else -> AgentPureClearColorScheme
                    }
                ) {
                    var showSplash by remember { mutableStateOf(true) }
                    val mainEnterAlpha = remember { Animatable(0f) }

                    LaunchedEffect(showSplash) {
                        if (!showSplash) {
                            mainEnterAlpha.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = 520,
                                    easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f),
                                ),
                            )
                        }
                    }

                    if (showSplash) {
                        AgentWelcomeDoorScreen(
                            onDoorOpened = { showSplash = false }
                        )
                        return@MaterialTheme
                    }

                val scope = rememberCoroutineScope()
                var activeTab by remember { mutableStateOf(AgentNavTab.HOME) }
                var serverUrlDraft by remember {
                    mutableStateOf((store.serverBaseUrl ?: BuildConfig.NEXUS_BASE_URL).trimEnd('/'))
                }
                var pairingPin by remember { mutableStateOf("") }
                var deviceName by remember { mutableStateOf(Build.MODEL) }
                var emergencyPin by remember { mutableStateOf("") }
                var isPaired by remember { mutableStateOf(store.deviceId != null) }
                var status by remember {
                    mutableStateOf(if (store.deviceId != null) "Terpasang & Berjalan di Latar" else "Siap Dipasangkan ke Pengendali")
                }

                var accessibilityReady by remember { mutableStateOf(hardware.isAccessibilityServiceReady()) }
                var accessibilityInSettings by remember { mutableStateOf(hardware.isAccessibilityEnabledInSettings()) }
                var batteryExempted by remember { mutableStateOf(hardware.isIgnoringBatteryOptimizations()) }
                var overlayActive by remember { mutableStateOf(hardware.canDrawOverlays()) }
                var adminActive by remember { mutableStateOf(hardware.isAdminActive()) }
                var isDeviceOwner by remember { mutableStateOf(hardware.isDeviceOwner()) }
                var locationGranted by remember { mutableStateOf(hardware.hasLocationPermission()) }
                var bgLocationGranted by remember { mutableStateOf(hardware.hasBackgroundLocationPermission()) }
                var gpsEnabled by remember { mutableStateOf(hardware.isGpsEnabled()) }
                var socketConnected by remember { mutableStateOf(NexusForegroundService.isSocketConnected) }
                var lockedPackages by remember { mutableStateOf(store.getLockedPackages().toList()) }
                var enforcementMode by remember { mutableStateOf(hardware.getEnforcementMode()) }
                var activityLogs by remember { mutableStateOf(store.getActivityLogs()) }
                var permissionsSetupDone by remember { mutableStateOf(store.permissionsSetupDone) }
                var liveAlwaysAllowed by remember { mutableStateOf(store.liveScreenAlwaysAllowed) }
                var liveControlAlwaysAllowed by remember { mutableStateOf(store.liveControlAlwaysAllowed) }
                var liveGrantReady by remember {
                    mutableStateOf(store.liveScreenAlwaysAllowed && LiveProjectionVault.hasReusableGrant(applicationContext))
                }
                var upfrontWizardActive by remember { mutableStateOf(false) }
                var currentWizardStep by remember { mutableStateOf<UpfrontPermStep?>(null) }
                var wizardAutoStarted by remember { mutableStateOf(false) }
                val liveSnap by AgentLiveState.snapshot.collectAsState()

                var showModeDetails by remember { mutableStateOf(false) }

                // Buka Kunci Darurat Luring langsung dari tab Keamanan
                var emergencyUnlockPinInput by remember { mutableStateOf("") }
                var emergencyUnlockStatus by remember { mutableStateOf<String?>(null) }

                // State Auto-Updater
                var updateChecking by remember { mutableStateOf(false) }
                var availableUpdate by remember { mutableStateOf<AgentUpdateInfo?>(null) }
                var updateDownloadPct by remember { mutableStateOf<Int?>(null) }
                var readyUpdateApk by remember { mutableStateOf<File?>(null) }
                var readyUpdateVersionCode by remember { mutableStateOf<Int?>(null) }
                var needsInstallPermission by remember { mutableStateOf(false) }
                var updateStatusText by remember { mutableStateOf<String?>(null) }
                var showUpdateOverlay by remember { mutableStateOf(false) }
                var autoPromptedVersionCode by remember { mutableStateOf<Int?>(null) }
                var lastUpdateCheckAtMs by remember { mutableLongStateOf(0L) }

                fun triggerInstallApk(apk: File, info: AgentUpdateInfo) {
                    if (!updater.canInstallPackages()) {
                        updater.savePendingInstall(apk, info, waitingPermission = true)
                        needsInstallPermission = true
                        showUpdateOverlay = true
                        updateStatusText = "Pembaruan v${info.versionName} siap. Izinkan pemasangan aplikasi dari sumber ini lalu kembali."
                        return
                    }
                    updater.savePendingInstall(apk, info, waitingPermission = false)
                    needsInstallPermission = false
                    updateStatusText = "Menyiapkan pemasangan v${info.versionName}..."
                    scope.launch {
                        updater.installApk(apk)
                            .onSuccess {
                                updateStatusText = "Konfirmasi pemasangan v${info.versionName} dibuka."
                            }
                            .onFailure { err ->
                                updateStatusText = err.message ?: "Gagal membuka pemasang APK."
                                showUpdateOverlay = true
                            }
                    }
                }

                fun startDownloadAndInstall(info: AgentUpdateInfo, autoLaunch: Boolean = true) {
                    val existing = readyUpdateApk
                    if (existing != null &&
                        readyUpdateVersionCode == info.versionCode &&
                        updater.isValidApkArchive(existing)
                    ) {
                        if (autoLaunch) {
                            triggerInstallApk(existing, info)
                        }
                        return
                    }
                    scope.launch {
                        updateDownloadPct = 0
                        needsInstallPermission = false
                        updateStatusText = "Mengunduh pembaruan v${info.versionName}..."
                        updater.downloadApk(info.downloadUrl) { pct ->
                            updateDownloadPct = pct
                            updateStatusText = "Mengunduh pembaruan v${info.versionName} ($pct%)..."
                        }.onSuccess { apk ->
                            updateDownloadPct = null
                            readyUpdateApk = apk
                            readyUpdateVersionCode = info.versionCode
                            if (autoLaunch) {
                                triggerInstallApk(apk, info)
                            }
                        }.onFailure { err ->
                            updateDownloadPct = null
                            updateStatusText = err.message ?: "Gagal mengunduh pembaruan."
                            showUpdateOverlay = true
                        }
                    }
                }

                fun runUpdateCheck(
                    autoDownload: Boolean = false,
                    forceShowOverlay: Boolean = false,
                    isManual: Boolean = false
                ) {
                    if (updateChecking) return
                    lastUpdateCheckAtMs = System.currentTimeMillis()
                    scope.launch {
                        updateChecking = true
                        if (isManual && !autoDownload) {
                            updateStatusText = "Memeriksa versi APK terbaru..."
                        }
                        updater.checkForUpdate(store.serverBaseUrl)
                            .onSuccess { info ->
                                updateChecking = false
                                availableUpdate = info
                                if (info == null) {
                                    showUpdateOverlay = false
                                    if (isManual && !autoDownload) {
                                        updateStatusText = "NEXUS sudah menggunakan versi terbaru (v${BuildConfig.VERSION_NAME} · Build ${BuildConfig.VERSION_CODE})."
                                    }
                                } else {
                                    updateStatusText = "Versi baru v${info.versionName} (Build ${info.versionCode}) tersedia"
                                    val shouldPrompt = forceShowOverlay || isManual || autoPromptedVersionCode != info.versionCode
                                    if (shouldPrompt) {
                                        autoPromptedVersionCode = info.versionCode
                                        showUpdateOverlay = true
                                    }
                                    if (autoDownload) {
                                        startDownloadAndInstall(info, autoLaunch = true)
                                    }
                                }
                            }
                            .onFailure { err ->
                                updateChecking = false
                                if (!isManual) {
                                    lastUpdateCheckAtMs = 0L
                                }
                                if (isManual && !autoDownload) {
                                    updateStatusText = err.message ?: "Gagal memeriksa pembaruan dari GitHub."
                                }
                            }
                    }
                }

                fun resumePendingInstallIfReady() {
                    val pending = updater.loadPendingInstall()
                    if (pending != null && readyUpdateApk == null) {
                        val (pendingFile, pendingInfo) = pending
                        availableUpdate = pendingInfo
                        readyUpdateApk = pendingFile
                        readyUpdateVersionCode = pendingInfo.versionCode
                        autoPromptedVersionCode = pendingInfo.versionCode
                    }
                    val apk = readyUpdateApk
                    val info = availableUpdate
                    if (apk != null && info != null && (needsInstallPermission || pending != null)) {
                        if (updater.canInstallPackages() && updater.isValidApkArchive(apk)) {
                            needsInstallPermission = false
                            updater.savePendingInstall(apk, info, waitingPermission = false)
                            triggerInstallApk(apk, info)
                        } else {
                            needsInstallPermission = true
                            showUpdateOverlay = true
                        }
                    }
                }

                fun refreshAgentState() {
                    accessibilityReady = hardware.isAccessibilityServiceReady()
                    accessibilityInSettings = hardware.isAccessibilityEnabledInSettings()
                    batteryExempted = hardware.isIgnoringBatteryOptimizations()
                    overlayActive = hardware.canDrawOverlays()
                    adminActive = hardware.isAdminActive()
                    isDeviceOwner = hardware.isDeviceOwner()
                    locationGranted = hardware.hasLocationPermission()
                    bgLocationGranted = hardware.hasBackgroundLocationPermission()
                    gpsEnabled = hardware.isGpsEnabled()
                    socketConnected = NexusForegroundService.isSocketConnected
                    lockedPackages = store.getLockedPackages().toList()
                    enforcementMode = hardware.getEnforcementMode()
                    isPaired = store.deviceId != null
                    activityLogs = store.getActivityLogs()
                    liveAlwaysAllowed = store.liveScreenAlwaysAllowed
                    liveControlAlwaysAllowed = store.liveControlAlwaysAllowed
                    liveGrantReady = store.liveScreenAlwaysAllowed && LiveProjectionVault.hasReusableGrant(applicationContext)
                    permissionsSetupDone = store.permissionsSetupDone
                }

                fun nextPendingUpfrontStep(): UpfrontPermStep? {
                    val hasLoc = hardware.hasLocationPermission()
                    val hasBgLoc = hardware.hasBackgroundLocationPermission()
                    val accessReady = hardware.isDeviceOwner() || hardware.isAccessibilityServiceReady()
                    val batOk = hardware.isIgnoringBatteryOptimizations()
                    val overlayOk = hardware.canDrawOverlays()
                    val adminOk = hardware.isAdminActive()
                    val liveOk = store.liveScreenAlwaysAllowed && LiveProjectionVault.hasReusableGrant(applicationContext)

                    return when {
                        !hasLoc && !store.promptedRuntimePerms -> UpfrontPermStep.RUNTIME_LOC_CAM
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasLoc && !hasBgLoc && !store.promptedBgLocation ->
                            UpfrontPermStep.BG_LOCATION
                        !accessReady && !store.promptedAccessibility -> UpfrontPermStep.ACCESSIBILITY
                        !batOk && !store.promptedBatteryOpt -> UpfrontPermStep.BATTERY
                        !overlayOk && !store.promptedOverlay -> UpfrontPermStep.OVERLAY
                        !adminOk && !store.promptedAdmin -> UpfrontPermStep.ADMIN
                        !liveOk && !store.promptedLiveProjection -> UpfrontPermStep.LIVE_PROJECTION
                        else -> null
                    }
                }

                fun completeUpfrontWizard() {
                    upfrontWizardActive = false
                    currentWizardStep = null
                    store.permissionsSetupDone = true
                    permissionsSetupDone = true
                    refreshAgentState()
                    if (store.deviceId != null) {
                        NexusForegroundService.refreshPermissions(applicationContext)
                    }
                    status = if (hardware.isAppLockerEnforcementReady() && hardware.isIgnoringBatteryOptimizations()) {
                        "Semua izin awal selesai & siap di latar"
                    } else {
                        "Setup awal selesai (bisa dilengkapi kapan saja di tab Izin)"
                    }
                }

                fun skipAllRemainingWizardSteps() {
                    store.promptedRuntimePerms = true
                    store.promptedBgLocation = true
                    store.promptedAccessibility = true
                    store.promptedBatteryOpt = true
                    store.promptedOverlay = true
                    store.promptedAdmin = true
                    store.promptedLiveProjection = true
                    completeUpfrontWizard()
                }

                var launchWizardStepFn: (UpfrontPermStep) -> Unit by remember { mutableStateOf({}) }

                fun advanceWizardStep() {
                    refreshAgentState()
                    val next = nextPendingUpfrontStep()
                    if (next == null) {
                        completeUpfrontWizard()
                    } else {
                        currentWizardStep = next
                        launchWizardStepFn(next)
                    }
                }

                val runtimePermsLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    store.promptedRuntimePerms = true
                    refreshAgentState()
                    if (hardware.hasLocationPermission() && store.deviceId != null) {
                        NexusForegroundService.refreshPermissions(applicationContext)
                    }
                    if (upfrontWizardActive) {
                        advanceWizardStep()
                    }
                }

                val bgLocationLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) {
                    store.promptedBgLocation = true
                    refreshAgentState()
                    if (upfrontWizardActive) {
                        advanceWizardStep()
                    }
                }

                val accessibilitySettingsLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) {
                    store.promptedAccessibility = true
                    refreshAgentState()
                    NexusForegroundService.notifyEnforcementStateChanged()
                    if (upfrontWizardActive) {
                        advanceWizardStep()
                    }
                }

                val batteryOptLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) {
                    store.promptedBatteryOpt = true
                    refreshAgentState()
                    if (upfrontWizardActive) {
                        advanceWizardStep()
                    }
                }

                val overlaySettingsLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) {
                    store.promptedOverlay = true
                    refreshAgentState()
                    if (upfrontWizardActive) {
                        advanceWizardStep()
                    }
                }

                val deviceAdminLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) {
                    store.promptedAdmin = true
                    refreshAgentState()
                    if (upfrontWizardActive) {
                        advanceWizardStep()
                    }
                }

                val liveProjectionPregrantLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { res ->
                    store.promptedLiveProjection = true
                    val data = res.data
                    if (res.resultCode == Activity.RESULT_OK && data != null) {
                        store.liveScreenAlwaysAllowed = true
                        store.liveControlAlwaysAllowed = hardware.isAccessibilityServiceReady()
                        LiveProjectionVault.saveGrant(res.resultCode, data)
                        NexusScreenShareService.prewarmStandby(applicationContext, res.resultCode, data)
                        status = "Izin Live Screen (1x) berhasil disimpan"
                    }
                    refreshAgentState()
                    if (upfrontWizardActive) {
                        advanceWizardStep()
                    }
                }

                launchWizardStepFn = { step ->
                    currentWizardStep = step
                    when (step) {
                        UpfrontPermStep.RUNTIME_LOC_CAM -> {
                            store.promptedRuntimePerms = true
                            runtimePermsLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                    Manifest.permission.CAMERA
                                )
                            )
                        }
                        UpfrontPermStep.BG_LOCATION -> {
                            store.promptedBgLocation = true
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                bgLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                            } else {
                                advanceWizardStep()
                            }
                        }
                        UpfrontPermStep.ACCESSIBILITY -> {
                            store.promptedAccessibility = true
                            runCatching {
                                accessibilitySettingsLauncher.launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            }.onFailure { advanceWizardStep() }
                        }
                        UpfrontPermStep.BATTERY -> {
                            store.promptedBatteryOpt = true
                            runCatching {
                                batteryOptLauncher.launch(
                                    Intent(
                                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        Uri.parse("package:$packageName")
                                    )
                                )
                            }.onFailure {
                                runCatching {
                                    batteryOptLauncher.launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }.onFailure { advanceWizardStep() }
                            }
                        }
                        UpfrontPermStep.OVERLAY -> {
                            store.promptedOverlay = true
                            runCatching {
                                overlaySettingsLauncher.launch(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:$packageName")
                                    )
                                )
                            }.onFailure { advanceWizardStep() }
                        }
                        UpfrontPermStep.ADMIN -> {
                            store.promptedAdmin = true
                            val adminIntent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                                putExtra(
                                    DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                                    ComponentName(this@AgentMainActivity, NexusDeviceAdminReceiver::class.java)
                                )
                                putExtra(
                                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                                    "Digunakan untuk fitur Kunci Layar jarak jauh dari NEXUS REMOTE."
                                )
                            }
                            runCatching {
                                deviceAdminLauncher.launch(adminIntent)
                            }.onFailure { advanceWizardStep() }
                        }
                        UpfrontPermStep.LIVE_PROJECTION -> {
                            store.promptedLiveProjection = true
                            val projMgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                            runCatching {
                                liveProjectionPregrantLauncher.launch(projMgr.createScreenCaptureIntent())
                            }.onFailure { advanceWizardStep() }
                        }
                    }
                }

                fun launchNextMissingPermission() {
                    val accessOk = hardware.isDeviceOwner() || hardware.isAccessibilityServiceReady()
                    when {
                        !hardware.hasLocationPermission() -> runtimePermsLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.CAMERA
                            )
                        )
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !hardware.hasBackgroundLocationPermission() ->
                            bgLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        !accessOk -> accessibilitySettingsLauncher.launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        !hardware.isIgnoringBatteryOptimizations() -> requestBatteryOptimizationExemption()
                        else -> {
                            store.permissionsSetupDone = true
                            permissionsSetupDone = true
                            status = "Semua izin inti sudah aktif sekali saja"
                        }
                    }
                }

                LaunchedEffect(Unit) {
                    launch {
                        AgentUpdateInstallBus.events.collect { feedback ->
                            updateStatusText = feedback.message
                            if (feedback.success) {
                                updater.clearPendingInstall()
                                readyUpdateApk = null
                                readyUpdateVersionCode = null
                                needsInstallPermission = false
                                showUpdateOverlay = false
                            } else if (!feedback.cancelled) {
                                showUpdateOverlay = true
                            }
                        }
                    }
                    resumePendingInstallIfReady()
                    runUpdateCheck(autoDownload = false, forceShowOverlay = false)
                    if (!store.permissionsSetupDone && !wizardAutoStarted) {
                        wizardAutoStarted = true
                        val firstStep = nextPendingUpfrontStep()
                        if (firstStep != null) {
                            upfrontWizardActive = true
                            currentWizardStep = firstStep
                            delay(250)
                            launchWizardStepFn(firstStep)
                        } else {
                            completeUpfrontWizard()
                        }
                    }
                    if (store.deviceId != null && store.agentToken != null) {
                        ContextCompat.startForegroundService(
                            this@AgentMainActivity,
                            Intent(this@AgentMainActivity, NexusForegroundService::class.java)
                        )
                        NexusKeepAliveReceiver.scheduleNextCheck(applicationContext)
                        NexusReconnectJobService.schedulePeriodicAndNetworkRecovery(applicationContext)
                    }
                    while (isActive) {
                        refreshAgentState()
                        if (socketConnected && availableUpdate == null && lastUpdateCheckAtMs == 0L && updateDownloadPct == null) {
                            runUpdateCheck(autoDownload = false, forceShowOverlay = false, isManual = false)
                        }
                        delay(1500)
                    }
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            refreshAgentState()
                            NexusForegroundService.notifyEnforcementStateChanged()
                            resumePendingInstallIfReady()
                            val now = System.currentTimeMillis()
                            val interval = if (availableUpdate == null) 25_000L else 120_000L
                            if (now - lastUpdateCheckAtMs >= interval && updateDownloadPct == null) {
                                runUpdateCheck(autoDownload = false, forceShowOverlay = false)
                            }
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
                    val raw = result.contents ?: return@rememberLauncherForActivityResult
                    runCatching {
                        val json = JSONObject(raw)
                        val scannedPin = json.optString("pin")
                        val scannedUrl = json.optString("serverUrl")
                        if (scannedPin.length == 6) {
                            pairingPin = scannedPin
                            if (scannedUrl.startsWith("http://") || scannedUrl.startsWith("https://")) {
                                val normalized = scannedUrl.trimEnd('/')
                                store.serverBaseUrl = normalized
                                serverUrlDraft = normalized
                            }
                            status = "Kode QR terbaca · PIN $scannedPin siap dikirim"
                        } else {
                            status = "Kode QR tidak memiliki PIN 6 digit yang valid"
                        }
                    }.onFailure {
                        status = "Format Kode QR tidak valid"
                    }
                }

                val coreReadyCount = (if (accessibilityReady || isDeviceOwner) 1 else 0) +
                    (if (batteryExempted) 1 else 0)
                val readinessProgress by animateFloatAsState(
                    targetValue = (coreReadyCount / 2f).coerceIn(0f, 1f),
                    animationSpec = tween(400),
                    label = "readiness"
                )
                val lockerReady = isDeviceOwner || accessibilityReady
                val fullyOptimized = lockerReady && batteryExempted

                    val glassCfg = LocalAgentGlassConfig.current
                    val isPureClear = glassCfg.isPureClear
                    val isAnimeDark = glassCfg.isAnimeDark
                    val isCobaltLiquid = glassCfg.isCobaltLiquid
                    val isConanComic = glassCfg.isConanComic
                    val isSaitamaComic = glassCfg.isSaitamaComic
                    val isCrimsonLady = glassCfg.isCrimsonLady
                    val hasHeroShowcase = glassCfg.hasHeroShowcase

                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(glassCfg.style.deepBg)
                            .graphicsLayer {
                                val t = mainEnterAlpha.value
                                alpha = t
                                val s = 0.96f + 0.04f * t
                                scaleX = s
                                scaleY = s
                            }
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        glassCfg.style.centerTint,
                                        glassCfg.style.midBg,
                                        glassCfg.style.deepBg
                                    )
                                )
                            )
                    ) {
                        val compactScreen = maxWidth < 360.dp
                        val tabletScreen = maxWidth >= 600.dp
                        val horizontalPad = when {
                            compactScreen -> 12.dp
                            tabletScreen -> 24.dp
                            else -> 16.dp
                        }
                        val cardPad = if (compactScreen) 13.dp else 16.dp
                        val contentMaxWidth = if (tabletScreen) 680.dp else 580.dp
                        val glowStrength = glassCfg.glowIntensity.coerceIn(0f, 1f)

                        when {
                            isAnimeDark -> {
                                Image(
                                    painter = painterResource(id = R.drawable.nexus_theme_anime_bg),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.TopCenter,
                                    modifier = Modifier.fillMaxSize().alpha(0.92f)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                0.0f to Color(0x18000000),
                                                0.24f to Color(0x36000000),
                                                0.50f to Color(0x88030406),
                                                1.0f to Color(0xCF020203)
                                            )
                                        )
                                )
                            }

                            isConanComic -> {
                                Image(
                                    painter = painterResource(id = R.drawable.nexus_theme_conan_manga),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.Center,
                                    modifier = Modifier.fillMaxSize().alpha(0.24f)
                                )
                                Image(
                                    painter = painterResource(id = R.drawable.nexus_theme_conan_glass),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.TopCenter,
                                    modifier = Modifier.fillMaxSize().alpha(0.84f)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                0.0f to Color(0x1E0D0906),
                                                0.26f to Color(0x3E120B07),
                                                0.56f to Color(0xAA0C0805),
                                                1.0f to Color(0xDC060403)
                                            )
                                        )
                                )
                            }

                            isSaitamaComic -> {
                                Image(
                                    painter = painterResource(id = R.drawable.nexus_theme_saitama_manga),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.Center,
                                    modifier = Modifier.fillMaxSize().alpha(0.26f)
                                )
                                Image(
                                    painter = painterResource(id = R.drawable.nexus_theme_saitama_suit),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.TopCenter,
                                    modifier = Modifier.fillMaxSize().alpha(0.82f)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                0.0f to Color(0x1808080A),
                                                0.28f to Color(0x3C0B0B0F),
                                                0.58f to Color(0xAD070709),
                                                1.0f to Color(0xDF040406)
                                            )
                                        )
                                )
                            }

                            isCrimsonLady -> {
                                Image(
                                    painter = painterResource(id = R.drawable.nexus_theme_crimson_lady),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.TopCenter,
                                    modifier = Modifier.fillMaxSize().alpha(0.92f)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                0.0f to Color(0x16090104),
                                                0.28f to Color(0x34130309),
                                                0.58f to Color(0xA8120308),
                                                1.0f to Color(0xDC060103)
                                            )
                                        )
                                )
                            }

                            isCobaltLiquid -> {
                                Image(
                                    painter = painterResource(id = R.drawable.nexus_theme_liquid_blue_bg),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.Center,
                                    modifier = Modifier.fillMaxSize().alpha(0.96f)
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                0.0f to Color(0x28020A22),
                                                0.5f to Color(0x38030C28),
                                                1.0f to Color(0x66020616)
                                            )
                                        )
                                )
                            }

                            else -> {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val w = size.width
                                    val h = size.height
                                    val streakPath = Path().apply {
                                        moveTo(w * 0.35f, 0f)
                                        lineTo(w * 0.72f, 0f)
                                        lineTo(w * 0.16f, h * 0.85f)
                                        lineTo(0f, h * 0.85f)
                                        close()
                                    }
                                    drawPath(
                                        path = streakPath,
                                        brush = Brush.linearGradient(
                                            colors = listOf(
                                                Color.White.copy(alpha = 0.045f * (0.4f + glowStrength)),
                                                Color.White.copy(alpha = 0.015f),
                                                Color.Transparent
                                            ),
                                            start = Offset(w * 0.5f, 0f),
                                            end = Offset(0f, h * 0.8f)
                                        )
                                    )
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                Color.White.copy(alpha = 0.09f * glowStrength),
                                                Color.Transparent
                                            ),
                                            center = Offset(size.width * 0.78f, size.height * 0.18f),
                                            radius = size.minDimension * 0.62f
                                        ),
                                        radius = size.minDimension * 0.62f,
                                        center = Offset(size.width * 0.78f, size.height * 0.18f)
                                    )
                                }
                            }
                        }

                        if (!hasHeroShowcase && glowStrength > 0.02f) {
                            Box(
                                modifier = Modifier
                                    .size(260.dp)
                                    .align(Alignment.TopEnd)
                                    .then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(64.dp) else Modifier)
                                    .background(glassCfg.style.topOrb.copy(alpha = glassCfg.style.topOrb.alpha * glowStrength), CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .size(240.dp)
                                    .align(Alignment.BottomStart)
                                    .then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(64.dp) else Modifier)
                                    .background(glassCfg.style.bottomOrb.copy(alpha = glassCfg.style.bottomOrb.alpha * glowStrength), CircleShape)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .displayCutoutPadding()
                                .imePadding(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = contentMaxWidth)
                            ) {
                                // 1. Floating Liquid Glass Header
                                val headerShape = RoundedCornerShape(glassCfg.cornerRadius.dp)
                                val headerClarity = glassCfg.transparency.coerceIn(0.15f, 0.95f)
                                val headerBrush = when {
                                    isAnimeDark -> {
                                        val ba = ((1f - headerClarity) * 0.32f + 0.44f).coerceIn(0.40f, 0.80f)
                                        Brush.linearGradient(listOf(Color(0xFF14151A).copy(alpha = ba), Color(0xFF060608).copy(alpha = ba)))
                                    }
                                    isConanComic -> {
                                        val ba = ((1f - headerClarity) * 0.34f + 0.44f).coerceIn(0.38f, 0.82f)
                                        Brush.linearGradient(listOf(Color(0xFF231A13).copy(alpha = ba), Color(0xFF0C0805).copy(alpha = ba)))
                                    }
                                    isSaitamaComic -> {
                                        val ba = ((1f - headerClarity) * 0.34f + 0.44f).coerceIn(0.38f, 0.82f)
                                        Brush.linearGradient(listOf(Color(0xFF1C1C22).copy(alpha = ba), Color(0xFF070709).copy(alpha = ba)))
                                    }
                                    isCrimsonLady -> {
                                        val ba = ((1f - headerClarity) * 0.34f + 0.42f).coerceIn(0.36f, 0.80f)
                                        Brush.linearGradient(listOf(Color(0xFF340A18).copy(alpha = ba), Color(0xFF0E0206).copy(alpha = ba)))
                                    }
                                    isCobaltLiquid -> {
                                        val ba = ((1f - headerClarity) * 0.42f + 0.24f).coerceIn(0.22f, 0.68f)
                                        Brush.linearGradient(listOf(Color(0xFF1B4DB8).copy(alpha = ba * 0.72f), Color(0xFF061436).copy(alpha = ba * 0.80f)))
                                    }
                                    else -> {
                                        Brush.linearGradient(
                                            listOf(
                                                Color.White.copy(alpha = ((1f - headerClarity) * 0.20f + 0.03f).coerceIn(0.025f, 0.22f)),
                                                Color.Black.copy(alpha = ((1f - headerClarity) * 0.24f + 0.04f).coerceIn(0.03f, 0.26f))
                                            )
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalPad, vertical = 10.dp)
                                        .clip(headerShape)
                                        .background(headerBrush, headerShape)
                                        .drawWithContent {
                                            drawContent()
                                            val cr = glassCfg.cornerRadius.dp.toPx()
                                            drawRoundRect(
                                                brush = Brush.verticalGradient(
                                                    colors = listOf(Color.White.copy(alpha = if (isCobaltLiquid || isCrimsonLady) 0.22f else 0.18f), Color.Transparent),
                                                    startY = 0f,
                                                    endY = size.height * 0.45f
                                                ),
                                                topLeft = Offset.Zero,
                                                size = Size(size.width, size.height * 0.46f),
                                                cornerRadius = CornerRadius(cr, cr)
                                            )
                                            drawRoundRect(
                                                brush = Brush.sweepGradient(
                                                    when {
                                                        isConanComic -> listOf(
                                                            Color(0xFFFDE68A).copy(alpha = 0.92f),
                                                            Color(0xFFFBBF24).copy(alpha = 0.82f),
                                                            Color(0xFFEF4444).copy(alpha = 0.78f),
                                                            Color(0xFFFDE68A).copy(alpha = 0.92f)
                                                        )
                                                        isSaitamaComic -> listOf(
                                                            Color(0xFFFACC15).copy(alpha = 0.92f),
                                                            Color.White.copy(alpha = 0.82f),
                                                            Color(0xFFEF4444).copy(alpha = 0.80f),
                                                            Color(0xFFFACC15).copy(alpha = 0.92f)
                                                        )
                                                        isCrimsonLady -> listOf(
                                                            Color(0xFFFDA4AF).copy(alpha = 0.92f),
                                                            Color(0xFFF43F5E).copy(alpha = 0.86f),
                                                            Color(0xFFE11D48).copy(alpha = 0.76f),
                                                            Color(0xFFFDA4AF).copy(alpha = 0.92f)
                                                        )
                                                        isCobaltLiquid -> listOf(
                                                            Color.White.copy(alpha = 0.94f),
                                                            Color(0xFF60A5FA).copy(alpha = 0.88f),
                                                            Color(0xFF38BDF8).copy(alpha = 0.76f),
                                                            Color(0xFF93C5FD).copy(alpha = 0.84f),
                                                            Color.White.copy(alpha = 0.94f)
                                                        )
                                                        else -> listOf(
                                                            Color.White.copy(alpha = (glassCfg.borderOpacity * 1.48f).coerceIn(0.24f, 0.88f)),
                                                            Color(0xFFE4E4E7).copy(alpha = (glassCfg.borderOpacity * 0.55f).coerceIn(0.10f, 0.36f)),
                                                            Color.White.copy(alpha = (glassCfg.borderOpacity * 1.15f).coerceIn(0.16f, 0.68f)),
                                                            Color(0xFFA1A1AA).copy(alpha = (glassCfg.borderOpacity * 0.45f).coerceIn(0.08f, 0.30f)),
                                                            Color.White.copy(alpha = (glassCfg.borderOpacity * 1.48f).coerceIn(0.24f, 0.88f))
                                                        )
                                                    },
                                                    center = Offset(size.width * 0.5f, size.height * 0.5f)
                                                ),
                                                topLeft = Offset(0.75.dp.toPx(), 0.75.dp.toPx()),
                                                size = Size((size.width - 1.5.dp.toPx()).coerceAtLeast(1f), (size.height - 1.5.dp.toPx()).coerceAtLeast(1f)),
                                                cornerRadius = CornerRadius(cr, cr),
                                                style = Stroke(width = 1.25.dp.toPx())
                                            )
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .background(
                                                    when {
                                                        isConanComic -> Color(0x36FBBF24)
                                                        isSaitamaComic -> Color(0x36FACC15)
                                                        isCrimsonLady -> Color(0x36F43F5E)
                                                        isCobaltLiquid -> Color(0x443B82F6)
                                                        else -> Color(0x22FFFFFF)
                                                    },
                                                    RoundedCornerShape(12.dp)
                                                )
                                                .border(
                                                    1.dp,
                                                    when {
                                                        isConanComic -> Color(0xAAFDE68A)
                                                        isSaitamaComic -> Color(0xAAFACC15)
                                                        isCrimsonLady -> Color(0xAAF43F5E)
                                                        isCobaltLiquid -> Color(0xAA93C5FD)
                                                        else -> Color(0x66FFFFFF)
                                                    },
                                                    RoundedCornerShape(12.dp)
                                                ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.Shield,
                                            contentDescription = null,
                                            tint = AgentPalette.PrimaryAccent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = "NEXUS · ${activeTab.label}",
                                            fontSize = if (compactScreen) 15.sp else 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = status,
                                            fontSize = 11.sp,
                                            color = AgentPalette.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(AgentPalette.InnerSurface)
                                            .border(1.dp, AgentPalette.InnerBorder, RoundedCornerShape(10.dp))
                                            .clickable { activeTab = AgentNavTab.THEME },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.Tune,
                                            contentDescription = "Tema & Transparansi",
                                            tint = AgentPalette.PrimaryAccent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .background(
                                                if (socketConnected) AgentPalette.EmeraldBg else AgentPalette.AmberBg,
                                                RoundedCornerShape(999.dp)
                                            )
                                            .border(
                                                1.dp,
                                                if (isPureClear) {
                                                    if (socketConnected) Color(0x45FFFFFF) else Color(0x35FFFFFF)
                                                } else {
                                                    if (socketConnected) Color(0x6610B981) else Color(0x66F59E0B)
                                                },
                                                RoundedCornerShape(999.dp)
                                            )
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = if (socketConnected) "Terhubung" else if (isPaired) "Menyambung" else "Siaga",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (socketConnected) AgentPalette.EmeraldOk else AgentPalette.AmberWarn
                                        )
                                    }
                                }
                            }

                            // 2. Konten Tab Utama (Rapi, Terpisah per Panel, Tidak Menumpuk)
                            AnimatedContent(
                                targetState = activeTab,
                                transitionSpec = {
                                    val ease = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                                    fadeIn(tween(220, easing = ease)).togetherWith(fadeOut(tween(150)))
                                },
                                label = "agent_tab_content",
                                modifier = Modifier.weight(1f)
                            ) { tab ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .navigationBarsPadding()
                                        .padding(start = horizontalPad, end = horizontalPad, top = 4.dp, bottom = 128.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    // Spanduk Pemberitahuan Pembaruan (hanya pemberitahuan — konfirmasi di popup dialog)
                                    AnimatedVisibility(
                                        visible = availableUpdate != null,
                                        enter = fadeIn(tween(220)) + expandVertically(tween(220)),
                                        exit = fadeOut(tween(180)) + shrinkVertically(tween(180))
                                    ) {
                                        val info = availableUpdate
                                        if (info != null) {
                                            AgentGlassCard(accent = AgentPalette.PrimaryAccent, cardPadding = cardPad) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable { showUpdateOverlay = true },
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                        modifier = Modifier.weight(1f)
                                                    ) {
                                                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = AgentPalette.PrimaryAccent)
                                                        Column {
                                                            Text(
                                                                text = "Versi baru v${info.versionName} tersedia",
                                                                fontWeight = FontWeight.Bold,
                                                                color = Color.White,
                                                                fontSize = 13.sp
                                                            )
                                                            Text(
                                                                text = "Ketuk untuk melihat apa yang baru & konfirmasi perbarui.",
                                                                fontSize = 11.sp,
                                                                color = AgentPalette.TextMuted
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = "Lihat",
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 12.sp,
                                                        color = AgentPalette.PrimaryAccent
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    when (tab) {
                                        AgentNavTab.HOME -> {
                                            if (hasHeroShowcase) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(126.dp)
                                                ) {
                                                    when {
                                                        isAnimeDark -> {
                                                            Column(
                                                                modifier = Modifier
                                                                    .align(Alignment.BottomEnd)
                                                                    .padding(end = 6.dp, bottom = 4.dp),
                                                                horizontalAlignment = Alignment.CenterHorizontally
                                                            ) {
                                                                Canvas(modifier = Modifier.size(width = 22.dp, height = 13.dp)) {
                                                                    val crown = Path().apply {
                                                                        moveTo(size.width * 0.1f, size.height * 0.9f)
                                                                        lineTo(size.width * 0.05f, size.height * 0.2f)
                                                                        lineTo(size.width * 0.32f, size.height * 0.58f)
                                                                        lineTo(size.width * 0.5f, size.height * 0.05f)
                                                                        lineTo(size.width * 0.68f, size.height * 0.58f)
                                                                        lineTo(size.width * 0.95f, size.height * 0.2f)
                                                                        lineTo(size.width * 0.9f, size.height * 0.9f)
                                                                        close()
                                                                    }
                                                                    drawPath(
                                                                        path = crown,
                                                                        color = Color.White.copy(alpha = 0.85f),
                                                                        style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                                                                    )
                                                                }
                                                                Text(
                                                                    text = "NEXUS\nAGEN",
                                                                    fontSize = 14.sp,
                                                                    lineHeight = 14.sp,
                                                                    fontWeight = FontWeight.Black,
                                                                    fontStyle = FontStyle.Italic,
                                                                    color = Color.White.copy(alpha = 0.92f)
                                                                )
                                                            }
                                                        }

                                                        isConanComic -> {
                                                            Column(
                                                                modifier = Modifier
                                                                    .align(Alignment.BottomEnd)
                                                                    .padding(end = 4.dp, bottom = 4.dp),
                                                                horizontalAlignment = Alignment.End
                                                            ) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .background(Color(0xD91A1109), RoundedCornerShape(10.dp))
                                                                        .border(1.2.dp, Color(0xFFFBBF24), RoundedCornerShape(10.dp))
                                                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                                                ) {
                                                                    Text(
                                                                        text = "CASE #1412 · CONAN",
                                                                        fontSize = 10.5.sp,
                                                                        fontWeight = FontWeight.ExtraBold,
                                                                        letterSpacing = 0.7.sp,
                                                                        color = Color(0xFFFDE68A)
                                                                    )
                                                                }
                                                                Spacer(Modifier.height(3.dp))
                                                                Text(
                                                                    text = "TRUTH PREVAILS",
                                                                    fontSize = 9.5.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = Color(0xFFEF4444)
                                                                )
                                                            }
                                                        }

                                                        isSaitamaComic -> {
                                                            Row(
                                                                modifier = Modifier
                                                                    .align(Alignment.BottomEnd)
                                                                    .padding(end = 4.dp, bottom = 2.dp),
                                                                verticalAlignment = Alignment.Bottom,
                                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                            ) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .background(Color(0xFFFACC15), RoundedCornerShape(10.dp))
                                                                        .border(1.5.dp, Color(0xFF09090B), RoundedCornerShape(10.dp))
                                                                        .padding(horizontal = 9.dp, vertical = 4.dp)
                                                                ) {
                                                                    Text(
                                                                        text = "ONE PUNCH!",
                                                                        fontSize = 10.5.sp,
                                                                        fontWeight = FontWeight.Black,
                                                                        fontStyle = FontStyle.Italic,
                                                                        color = Color(0xFF09090B)
                                                                    )
                                                                }
                                                                Image(
                                                                    painter = painterResource(id = R.drawable.nexus_theme_saitama_chibi),
                                                                    contentDescription = "Chibi Saitama",
                                                                    contentScale = ContentScale.Crop,
                                                                    alignment = Alignment.TopCenter,
                                                                    modifier = Modifier
                                                                        .size(54.dp)
                                                                        .clip(CircleShape)
                                                                        .border(2.dp, Color(0xFFFACC15), CircleShape)
                                                                )
                                                            }
                                                        }

                                                        isCrimsonLady -> {
                                                            Box(
                                                                modifier = Modifier
                                                                    .align(Alignment.BottomEnd)
                                                                    .padding(end = 4.dp, bottom = 4.dp)
                                                                    .background(Color(0xCC240610), RoundedCornerShape(10.dp))
                                                                    .border(1.dp, Color(0x99F43F5E), RoundedCornerShape(10.dp))
                                                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                                            ) {
                                                                Text(
                                                                    text = "CRIMSON SILK · NEXUS",
                                                                    fontSize = 10.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    letterSpacing = 0.6.sp,
                                                                    color = Color(0xFFFDA4AF)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            // Bar Cepat Tema & Transparansi
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .background(AgentPalette.InnerSurface)
                                                    .border(1.dp, AgentPalette.InnerBorder, RoundedCornerShape(16.dp))
                                                    .clickable { activeTab = AgentNavTab.THEME }
                                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Tune,
                                                        contentDescription = null,
                                                        tint = AgentPalette.PrimaryAccent,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text(
                                                        text = "Tema: ${glassCfg.style.label} - ${(glassCfg.transparency * 100).roundToInt()}%",
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Color.White,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = "Ubah Tema",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White
                                                    )
                                                    Icon(
                                                        imageVector = Icons.Rounded.ChevronRight,
                                                        contentDescription = null,
                                                        tint = Color.White,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }
                                            }

                                            // Kartu Permintaan / Sesi Live Screen Aktif (selalu transparan & bisa dihentikan pemilik)
                                            val pendingLive = liveSnap.pendingPrompt
                                            if (pendingLive != null) {
                                                AgentGlassCard(accent = AgentPalette.PrimaryAccent, cardPadding = cardPad) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Icon(Icons.Rounded.CastConnected, contentDescription = null, tint = AgentPalette.PrimaryAccent)
                                                        Text("Permintaan Live Screen Masuk", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
                                                    }
                                                    Text(
                                                        text = "${pendingLive.requesterName} meminta izin melihat layar${if (pendingLive.requestedRemoteControl) " + kendali sentuh jarak jauh" else ""}.",
                                                        fontSize = 12.sp,
                                                        color = AgentPalette.TextBody
                                                    )
                                                    FlowRow(
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Button(
                                                            onClick = {
                                                                startActivity(
                                                                    LiveScreenConsentActivity.createIntent(
                                                                        context = applicationContext,
                                                                        sessionId = pendingLive.sessionId,
                                                                        requesterName = pendingLive.requesterName,
                                                                        requestedControl = pendingLive.requestedRemoteControl,
                                                                        iceServersJson = pendingLive.iceServersJson
                                                                    )
                                                                )
                                                            },
                                                            modifier = Modifier.weight(1f).widthIn(min = 120.dp),
                                                            shape = RoundedCornerShape(12.dp),
                                                            colors = ButtonDefaults.buttonColors(containerColor = AgentPalette.PrimaryAccent, contentColor = AgentPalette.CanvasDeep)
                                                        ) {
                                                            Text("Tinjau Izin", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                                        }
                                                        OutlinedButton(
                                                            onClick = {
                                                                NexusForegroundService.sendLiveSignal(
                                                                    JSONObject()
                                                                        .put("type", "live:reject")
                                                                        .put("sessionId", pendingLive.sessionId)
                                                                        .put("reason", "Ditolak dari beranda agen")
                                                                )
                                                                AgentLiveState.clearPendingPrompt(pendingLive.sessionId)
                                                            },
                                                            modifier = Modifier.weight(1f).widthIn(min = 110.dp),
                                                            shape = RoundedCornerShape(12.dp)
                                                        ) {
                                                            Text("Tolak", color = AgentPalette.RoseLight, fontSize = 12.sp)
                                                        }
                                                    }
                                                }
                                            }

                                            if (liveSnap.activeSessionId != null && liveSnap.status != "IDLE") {
                                                AgentGlassCard(accent = AgentPalette.EmeraldStrong, cardPadding = cardPad) {
                                                    FlowRow(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                            Icon(Icons.Rounded.CastConnected, contentDescription = null, tint = AgentPalette.EmeraldOk)
                                                            Column {
                                                                Text("Live Screen Sedang Berjalan", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
                                                                Text(
                                                                    text = "${liveSnap.connectionMode} · ${liveSnap.qualityTier} · ${liveSnap.fps} fps · ${liveSnap.rttMs} ms",
                                                                    fontSize = 11.sp,
                                                                    color = AgentPalette.TextMuted
                                                                )
                                                            }
                                                        }
                                                        StatusChipBadge(
                                                            text = if (liveSnap.controlApproved) "LAYAR + KENDALI" else "HANYA LIHAT",
                                                            bgColor = if (liveSnap.controlApproved) AgentPalette.VioletChipBg else AgentPalette.EmeraldBg,
                                                            textColor = if (liveSnap.controlApproved) AgentPalette.VioletChipText else AgentPalette.EmeraldOk
                                                        )
                                                    }
                                                    FlowRow(
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        if (liveSnap.controlApproved) {
                                                            OutlinedButton(
                                                                onClick = { NexusScreenShareService.revokeRemoteControl(applicationContext) },
                                                                modifier = Modifier.weight(1f).widthIn(min = 120.dp),
                                                                shape = RoundedCornerShape(12.dp)
                                                            ) {
                                                                Text("Cabut Kendali", fontSize = 11.sp, color = AgentPalette.AmberWarn)
                                                            }
                                                        }
                                                        Button(
                                                            onClick = { NexusScreenShareService.stopActiveShare(applicationContext, "Dihentikan dari beranda NEXUS") },
                                                            modifier = Modifier.weight(1f).widthIn(min = 120.dp),
                                                            shape = RoundedCornerShape(12.dp),
                                                            colors = ButtonDefaults.buttonColors(containerColor = AgentPalette.RoseAlert, contentColor = AgentPalette.CanvasDeep)
                                                        ) {
                                                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                                            Spacer(Modifier.width(4.dp))
                                                            Text("Hentikan Live", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                                        }
                                                    }
                                                }
                                            }

                                            // Ringkasan Status Agen & Latar Belakang
                                            AgentGlassCard(
                                                accent = if (fullyOptimized) AgentPalette.EmeraldStrong else AgentPalette.AmberStrong,
                                                cardPadding = cardPad
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = if (fullyOptimized) {
                                                                "Agen Siap & Tetap Aktif di Latar"
                                                            } else if (lockerReady) {
                                                                "Force Close Aktif · Optimalkan Latar"
                                                            } else {
                                                                "Lengkapi Izin Agen ($coreReadyCount/2)"
                                                            },
                                                            fontSize = 15.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color.White
                                                        )
                                                        Text(
                                                            text = if (fullyOptimized) {
                                                                "Kunci otomatis menutup paksa aplikasi & layanan latar terlindungi."
                                                            } else {
                                                                "Buka tab Izin untuk mengaktifkan Aksesibilitas & Bebas Penghemat Baterai."
                                                            },
                                                            fontSize = 11.sp,
                                                            color = AgentPalette.TextBody
                                                        )
                                                    }
                                                    StatusChipBadge(
                                                        text = when (enforcementMode) {
                                                            "DEVICE_OWNER_SUSPEND" -> "Device Owner"
                                                            "ACCESSIBILITY_OVERLAY" -> "Force Close"
                                                            else -> "Perlu Izin"
                                                        },
                                                        bgColor = if (lockerReady) AgentPalette.EmeraldBg else AgentPalette.AmberBg,
                                                        textColor = if (lockerReady) AgentPalette.EmeraldOk else AgentPalette.AmberWarn
                                                    )
                                                }

                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(8.dp)
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(Color(0x22FFFFFF))
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxHeight()
                                                            .fillMaxWidth(readinessProgress)
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .background(
                                                                Brush.horizontalGradient(
                                                                    when {
                                                                        isConanComic -> listOf(Color(0xFFFDE68A), Color(0xFFFBBF24), Color(0xFFEF4444))
                                                                        isSaitamaComic -> listOf(Color(0xFFFEF08A), Color(0xFFFACC15), Color(0xFFEF4444))
                                                                        isCrimsonLady -> listOf(Color(0xFFFDA4AF), Color(0xFFF43F5E), Color(0xFFE11D48))
                                                                        isPureClear -> listOf(Color(0xFFFFFFFF), Color(0xFFD4D4D8))
                                                                        fullyOptimized -> listOf(Color(0xFF22D3EE), Color(0xFF10B981))
                                                                        else -> listOf(Color(0xFFF59E0B), Color(0xFF38BDF8))
                                                                    }
                                                                )
                                                            )
                                                    )
                                                }

                                                if (compactScreen) {
                                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        QuickMiniStat(
                                                            label = "Force Close",
                                                            value = if (lockerReady) "Siap" else "Belum Aktif",
                                                            color = if (lockerReady) AgentPalette.EmeraldOk else AgentPalette.AmberWarn,
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                        QuickMiniStat(
                                                            label = "Layanan Latar",
                                                            value = if (batteryExempted) "Bebas Hemat Daya" else "Bisa Terhenti",
                                                            color = if (batteryExempted) AgentPalette.PrimaryAccent else AgentPalette.AmberWarn,
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                        QuickMiniStat(
                                                            label = "Aplikasi Terkunci",
                                                            value = "${lockedPackages.size} Aplikasi",
                                                            color = AgentPalette.VioletAccent,
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                    }
                                                } else {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        QuickMiniStat(
                                                            label = "Force Close",
                                                            value = if (lockerReady) "Siap" else "Nonaktif",
                                                            color = if (lockerReady) AgentPalette.EmeraldOk else AgentPalette.AmberWarn,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        QuickMiniStat(
                                                            label = "Latar Belakang",
                                                            value = if (batteryExempted) "Terlindungi" else "Terbatas",
                                                            color = if (batteryExempted) AgentPalette.PrimaryAccent else AgentPalette.AmberWarn,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        QuickMiniStat(
                                                            label = "Terkunci",
                                                            value = "${lockedPackages.size} App",
                                                            color = AgentPalette.VioletAccent,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                }

                                                if (!fullyOptimized && !permissionsSetupDone) {
                                                    Button(
                                                        onClick = { launchNextMissingPermission() },
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(12.dp),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = AgentPalette.PrimaryAccent,
                                                            contentColor = AgentPalette.CanvasDeep
                                                        )
                                                    ) {
                                                        Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text(
                                                            text = if (!lockerReady) "Aktifkan Izin Sekali Saja (1/2: Aksesibilitas)"
                                                            else "Aktifkan Izin Sekali Saja (2/2: Latar Belakang)",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                } else if (fullyOptimized) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = AgentPalette.EmeraldOk, modifier = Modifier.size(15.dp))
                                                        Text(
                                                            text = "Semua izin inti sudah aktif permanen (cukup sekali pasang).",
                                                            fontSize = 11.sp,
                                                            color = AgentPalette.EmeraldOk
                                                        )
                                                    }
                                                }
                                            }

                                            // Kartu Hubungkan ke Pengendali atau Status Koneksi Perangkat
                                            if (!isPaired) {
                                                AgentGlassCard(accent = AgentPalette.PrimaryAccent, cardPadding = cardPad) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text("Hubungkan Perangkat", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                                                            Text("Pindai QR atau masukkan PIN pemasangan 6 digit", fontSize = 11.sp, color = AgentPalette.TextMuted)
                                                        }
                                                        TextButton(onClick = {
                                                            val opts = ScanOptions().apply {
                                                                setPrompt("Pindai Kode QR dari NEXUS REMOTE")
                                                                setBeepEnabled(false)
                                                            }
                                                            qrLauncher.launch(opts)
                                                        }) {
                                                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, tint = AgentPalette.PrimaryAccent, modifier = Modifier.size(16.dp))
                                                            Spacer(Modifier.width(4.dp))
                                                            Text("Pindai QR", color = AgentPalette.PrimaryAccent)
                                                        }
                                                    }

                                                    val agentUrlNeedsSetup = serverUrlDraft.isBlank() ||
                                                        serverUrlDraft.contains("your-nexus-server.example.com", ignoreCase = true)
                                                    if (agentUrlNeedsSetup) {
                                                        OutlinedTextField(
                                                            value = serverUrlDraft,
                                                            onValueChange = { serverUrlDraft = it },
                                                            label = { Text("URL Layanan (otomatis terisi saat scan QR)") },
                                                            leadingIcon = { Icon(Icons.Rounded.Dns, contentDescription = null, tint = AgentPalette.PrimaryAccent) },
                                                            singleLine = true,
                                                            modifier = Modifier.fillMaxWidth(),
                                                            shape = RoundedCornerShape(14.dp),
                                                            colors = OutlinedTextFieldDefaults.colors(
                                                                focusedBorderColor = AgentPalette.SecondaryAccent,
                                                                unfocusedBorderColor = Color(0x33FFFFFF)
                                                            )
                                                        )
                                                    }
                                                    OutlinedTextField(
                                                        value = pairingPin,
                                                        onValueChange = { pairingPin = it.filter(Char::isDigit).take(6) },
                                                        label = { Text("PIN Pemasangan 6 Digit") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(14.dp),
                                                        colors = OutlinedTextFieldDefaults.colors(
                                                            focusedBorderColor = AgentPalette.SecondaryAccent,
                                                            unfocusedBorderColor = Color(0x33FFFFFF)
                                                        )
                                                    )
                                                    OutlinedTextField(
                                                        value = deviceName,
                                                        onValueChange = { deviceName = it },
                                                        label = { Text("Nama Perangkat") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(14.dp),
                                                        colors = OutlinedTextFieldDefaults.colors(
                                                            focusedBorderColor = AgentPalette.SecondaryAccent,
                                                            unfocusedBorderColor = Color(0x33FFFFFF)
                                                        )
                                                    )
                                                    OutlinedTextField(
                                                        value = emergencyPin,
                                                        onValueChange = { emergencyPin = it.filter(Char::isDigit).take(8) },
                                                        label = { Text("PIN Darurat Pemilik (6–8 digit)") },
                                                        visualTransformation = PasswordVisualTransformation(),
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(14.dp),
                                                        colors = OutlinedTextFieldDefaults.colors(
                                                            focusedBorderColor = AgentPalette.SecondaryAccent,
                                                            unfocusedBorderColor = Color(0x33FFFFFF)
                                                        )
                                                    )
                                                    Button(
                                                        onClick = {
                                                            if (pairingPin.length != 6 || emergencyPin.length < 6) {
                                                                status = "Masukkan PIN Pemasangan 6 digit dan PIN Darurat 6–8 digit"
                                                                return@Button
                                                            }
                                                            val activeBaseUrl = normalizeServerUrl(serverUrlDraft)
                                                            if (activeBaseUrl.isBlank() || activeBaseUrl.contains("your-nexus-server.example.com", ignoreCase = true)) {
                                                                status = "Pindai QR pemasangan terlebih dahulu agar alamat layanan terisi otomatis."
                                                                return@Button
                                                            }
                                                            store.serverBaseUrl = activeBaseUrl
                                                            serverUrlDraft = activeBaseUrl
                                                            store.setOfflineEmergencyPin(emergencyPin)
                                                            scope.launch {
                                                                status = "Mengirim permintaan pemasangan..."
                                                                val result = runCatching {
                                                                    withContext(Dispatchers.IO) {
                                                                        val payload = JSONObject()
                                                                            .put("pin", pairingPin)
                                                                            .put("deviceName", deviceName)
                                                                            .put("manufacturer", Build.MANUFACTURER)
                                                                            .put("model", Build.MODEL)
                                                                            .put("androidVersion", Build.VERSION.RELEASE)
                                                                            .put("sdkVersion", Build.VERSION.SDK_INT)
                                                                            .put("agentVersion", BuildConfig.VERSION_NAME)
                                                                            .put("emergencyPin", emergencyPin)
                                                                            .put("isDeviceOwner", hardware.isDeviceOwner())
                                                                            .put("hasAccessibilityPermission", accessibilityReady)
                                                                            .put("hasOverlayPermission", overlayActive)
                                                                            .put("hasLocationPermission", hardware.hasLocationPermission())
                                                                            .put("hasBackgroundLocationPermission", hardware.hasBackgroundLocationPermission())
                                                                            .put("gpsEnabled", hardware.isGpsEnabled())
                                                                            .put("apps", hardware.getInstalledAppsJson())
                                                                            .toString()
                                                                            .toRequestBody("application/json; charset=utf-8".toMediaType())

                                                                        val req = Request.Builder()
                                                                            .url("$activeBaseUrl/api/pairing/agent-request")
                                                                            .post(payload)
                                                                            .build()
                                                                        httpClient.newCall(req).execute().use { res ->
                                                                            val raw = res.body?.string().orEmpty().trim()
                                                                            if (raw.startsWith("<")) {
                                                                                throw IllegalStateException("Layanan belum merespons format API yang sesuai. Pindai ulang QR pemasangan.")
                                                                            }
                                                                            JSONObject(raw)
                                                                        }
                                                                    }
                                                                }.getOrElse {
                                                                    status = "Gagal menghubungi server: ${it.message}"
                                                                    return@launch
                                                                }

                                                                val pId = result.optString("pairingId")
                                                                val waitToken = result.optString("waitToken")
                                                                if (pId.isBlank()) {
                                                                    val rawErr = result.optString("error")
                                                                    status = when (rawErr) {
                                                                        "Invalid or expired pairing PIN" -> "PIN pemasangan tidak valid atau sudah kedaluwarsa"
                                                                        "Owner Emergency PIN must be 6 to 8 digits" -> "PIN Darurat Pemilik harus 6 sampai 8 digit angka"
                                                                        else -> rawErr.ifBlank { "Permintaan pemasangan gagal" }
                                                                    }
                                                                    return@launch
                                                                }
                                                                status = "Menunggu persetujuan di NEXUS REMOTE..."
                                                                repeat(60) {
                                                                    delay(2000)
                                                                    val poll = runCatching {
                                                                        withContext(Dispatchers.IO) {
                                                                            val req = Request.Builder()
                                                                                .url("$activeBaseUrl/api/pairing/status/$pId")
                                                                                .header("x-wait-token", waitToken)
                                                                                .get()
                                                                                .build()
                                                                            httpClient.newCall(req).execute().use { r ->
                                                                                val rawPoll = r.body?.string().orEmpty().trim()
                                                                                if (rawPoll.startsWith("{")) JSONObject(rawPoll) else null
                                                                            }
                                                                        }
                                                                    }.getOrNull() ?: return@repeat

                                                                    if (poll.optString("status") == "approved") {
                                                                        store.deviceId = poll.getString("deviceId")
                                                                        store.agentToken = poll.getString("agentToken")
                                                                        isPaired = true
                                                                        store.addActivityLog(
                                                                            "Perangkat Terpasang",
                                                                            "Berhasil terhubung ke Pengendali sebagai $deviceName",
                                                                            false
                                                                        )
                                                                        ContextCompat.startForegroundService(
                                                                            this@AgentMainActivity,
                                                                            Intent(this@AgentMainActivity, NexusForegroundService::class.java)
                                                                        )
                                                                        NexusKeepAliveReceiver.scheduleNextCheck(applicationContext)
                                                                        NexusReconnectJobService.schedulePeriodicAndNetworkRecovery(applicationContext)
                                                                        status = "Terpasang & Berjalan di Latar Belakang"
                                                                        return@launch
                                                                    } else if (poll.optString("status") == "rejected") {
                                                                        status = "Permintaan pemasangan ditolak oleh Pengendali"
                                                                        return@launch
                                                                    }
                                                                }
                                                                status = "Waktu tunggu pemasangan habis"
                                                            }
                                                        },
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(14.dp),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = AgentPalette.PrimaryAccent,
                                                            contentColor = AgentPalette.CanvasDeep
                                                        )
                                                    ) {
                                                        Text("Hubungkan & Pasangkan Perangkat", fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            } else {
                                                AgentGlassCard(
                                                    accent = if (socketConnected) AgentPalette.SecondaryAccent else AgentPalette.AmberStrong,
                                                    cardPadding = cardPad
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Rounded.Smartphone,
                                                            contentDescription = null,
                                                            tint = if (socketConnected) AgentPalette.SecondaryAccent else AgentPalette.AmberWarn
                                                        )
                                                        Text(
                                                            text = if (socketConnected) "Perangkat Terhubung ke Pengendali" else "Koneksi ke Pengendali Terputus",
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color.White,
                                                            fontSize = 14.sp
                                                        )
                                                    }
                                                    Text(
                                                        text = "Model: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                                                        fontSize = 12.sp,
                                                        color = AgentPalette.TextBody
                                                    )
                                                    Text(
                                                        text = if (socketConnected) {
                                                            "Mekanisme kunci aktif: Aplikasi terkunci akan langsung keluar otomatis (Force Close) setiap kali dibuka di perangkat ini."
                                                        } else {
                                                            "Perangkat sudah terpasang. Ketuk tombol di bawah untuk menyambungkan kembali ke server tanpa memasukkan PIN atau QR ulang."
                                                        },
                                                        fontSize = 11.sp,
                                                        color = if (socketConnected) AgentPalette.TextMuted else AgentPalette.AmberSoftText
                                                    )
                                                    Button(
                                                        onClick = {
                                                            NexusForegroundService.reconnectNow(applicationContext)
                                                            NexusKeepAliveReceiver.scheduleNextCheck(applicationContext)
                                                            NexusReconnectJobService.schedulePeriodicAndNetworkRecovery(applicationContext)
                                                            NexusForegroundService.notifyEnforcementStateChanged()
                                                            store.addActivityLog(
                                                                if (socketConnected) "Sinkronisasi Latar" else "Sambung Ulang Manual",
                                                                if (socketConnected) {
                                                                    "Koneksi latar belakang & aturan Force Close disegarkan"
                                                                } else {
                                                                    "Menyambungkan kembali koneksi latar belakang ke Pengendali"
                                                                },
                                                                false
                                                            )
                                                            activityLogs = store.getActivityLogs()
                                                            status = if (socketConnected) {
                                                                "Terhubung & Layanan Latar Disegarkan"
                                                            } else {
                                                                "Menyambungkan kembali ke server..."
                                                            }
                                                        },
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(14.dp),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = if (socketConnected) AgentPalette.SecondaryAccent else AgentPalette.AmberWarn,
                                                            contentColor = AgentPalette.CanvasDeep
                                                        )
                                                    ) {
                                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                                        Spacer(Modifier.width(8.dp))
                                                        Text(
                                                            text = if (socketConnected) "Segarkan Koneksi Latar Belakang" else "Hubungkan Kembali",
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        AgentNavTab.PERMISSIONS -> {
                                            AnimatedVisibility(
                                                visible = !isDeviceOwner && !accessibilityReady,
                                                enter = fadeIn(tween(240)) + expandVertically(tween(240)),
                                                exit = fadeOut(tween(180)) + shrinkVertically(tween(180))
                                            ) {
                                                AgentGlassCard(accent = AgentPalette.RoseAlert, cardPadding = cardPad) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = AgentPalette.RoseAlert)
                                                        Text(
                                                            "Penjaga Force Close Belum Aktif",
                                                            fontWeight = FontWeight.Bold,
                                                            color = AgentPalette.RoseLight,
                                                            fontSize = 14.sp
                                                        )
                                                    }
                                                    Text(
                                                        text = if (accessibilityInSettings) {
                                                            "Sakelar Aksesibilitas terlihat aktif di Setelan, namun layanan sistem belum merespons. Matikan lalu aktifkan ulang 'NEXUS Penjaga Kunci Aplikasi'."
                                                        } else {
                                                            "Aktifkan Layanan Aksesibilitas agar setiap aplikasi terkunci yang dibuka langsung ditutup otomatis."
                                                        },
                                                        fontSize = 12.sp,
                                                        color = AgentPalette.TextBody
                                                    )
                                                }
                                            }

                                            AgentGlassCard(cardPadding = cardPad) {
                                                Text("Izin Agen Sekali Saja & Latar Belakang", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                                                Text(
                                                    "Aktifkan izin inti di bawah cukup 1 kali saja. Setelah aktif, NEXUS berjalan terus di latar belakang tanpa meminta izin berulang.",
                                                    fontSize = 11.sp,
                                                    color = AgentPalette.TextMuted
                                                )

                                                if (!fullyOptimized) {
                                                    Button(
                                                        onClick = { launchNextMissingPermission() },
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(12.dp),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = AgentPalette.PrimaryAccent,
                                                            contentColor = AgentPalette.CanvasDeep
                                                        )
                                                    ) {
                                                        Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text(
                                                            text = if (!lockerReady) "Langkah 1/2: Aktifkan Aksesibilitas"
                                                            else "Langkah 2/2: Bebaskan Penghemat Baterai",
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 12.sp
                                                        )
                                                    }
                                                } else {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .background(AgentPalette.EmeraldBg, RoundedCornerShape(12.dp))
                                                            .border(1.dp, AgentPalette.EmeraldBorder, RoundedCornerShape(12.dp))
                                                            .padding(10.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = AgentPalette.EmeraldOk, modifier = Modifier.size(18.dp))
                                                        Text(
                                                            "Semua izin inti aktif permanen. Tidak perlu pengaturan ulang.",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = AgentPalette.EmeraldSoftText
                                                        )
                                                    }
                                                }

                                                PermissionGuideCard(
                                                    icon = Icons.Rounded.AccessibilityNew,
                                                    title = "1. Layanan Aksesibilitas (Auto Force Close)",
                                                    priorityLabel = "WAJIB",
                                                    priorityColor = AgentPalette.RoseAlert,
                                                    granted = accessibilityReady,
                                                    description = "Mendeteksi saat aplikasi terkunci dibuka lalu langsung mengembalikannya ke layar utama dan menutup prosesnya otomatis.",
                                                    howToEnable = "Ketuk tombol -> Aplikasi Terpasang / Unduhan -> NEXUS Penjaga Kunci Aplikasi -> Aktifkan.",
                                                    actionLabel = if (accessibilityReady) "Cek Setelan Aksesibilitas" else "Aktifkan Aksesibilitas",
                                                    onAction = { accessibilitySettingsLauncher.launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                                )

                                                PermissionGuideCard(
                                                    icon = Icons.Rounded.BatterySaver,
                                                    title = "2. Berjalan Terus di Latar Belakang",
                                                    priorityLabel = "WAJIB LATAR",
                                                    priorityColor = AgentPalette.PrimaryAccent,
                                                    granted = batteryExempted,
                                                    description = "Membebaskan NEXUS dari penghemat baterai/Doze Android agar selalu terhubung ke NEXUS REMOTE meski aplikasi ditutup.",
                                                    howToEnable = "Ketuk tombol -> Pilih 'Izinkan' agar sistem tidak menghentikan layanan latar belakang.",
                                                    actionLabel = if (batteryExempted) "Bebas Penghemat Baterai Aktif" else "Izinkan Berjalan di Latar Belakang",
                                                    onAction = { requestBatteryOptimizationExemption() }
                                                )

                                                PermissionGuideCard(
                                                    icon = Icons.Rounded.LocationOn,
                                                    title = "3. Lokasi GPS & Geofencing",
                                                    priorityLabel = "GPS & ZONA",
                                                    priorityColor = AgentPalette.EmeraldOk,
                                                    granted = locationGranted && bgLocationGranted,
                                                    description = "Melacak lokasi perangkat secara real-time dan mendeteksi masuk/keluar zona Geofence otomatis di latar belakang.",
                                                    howToEnable = if (!locationGranted) {
                                                        "Ketuk tombol lalu pilih 'Saat aplikasi digunakan' atau 'Izinkan sepanjang waktu'."
                                                    } else if (!bgLocationGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                                        "Izin lokasi sudah aktif. Pilih 'Izinkan sepanjang waktu' agar pelacakan Geofence berjalan di latar belakang."
                                                    } else if (!gpsEnabled) {
                                                        "Izin aktif, namun GPS perangkat masih mati. Nyalakan Layanan Lokasi HP."
                                                    } else {
                                                        "Lokasi akurat & latar belakang sudah aktif."
                                                    },
                                                    actionLabel = when {
                                                        !locationGranted -> "Izinkan Lokasi GPS"
                                                        !bgLocationGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> "Izinkan Lokasi Latar Belakang"
                                                        !gpsEnabled -> "Aktifkan GPS Perangkat"
                                                        else -> "Izin Lokasi & Latar Aktif"
                                                    },
                                                    onAction = {
                                                        when {
                                                            !locationGranted -> runtimePermsLauncher.launch(
                                                                arrayOf(
                                                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                                                )
                                                            )
                                                            !bgLocationGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                                                                bgLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                                                            else -> startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                                        }
                                                    }
                                                )

                                                PermissionGuideCard(
                                                    icon = Icons.Rounded.CastConnected,
                                                    title = "4. Izin Live Screen (1x Pre-Grant)",
                                                    priorityLabel = "LIVE 1X",
                                                    priorityColor = AgentPalette.SecondaryAccent,
                                                    granted = liveGrantReady,
                                                    description = "Menyimpan otorisasi tangkapan layar sekali di awal agar Pengendali bisa melihat layar langsung tanpa pop-up berulang.",
                                                    howToEnable = "Ketuk tombol lalu pilih 'Mulai sekarang' pada dialog tangkapan layar Android.",
                                                    actionLabel = if (liveGrantReady) "Izin Live Screen 1x Aktif" else "Simpan Izin Live Screen (1x)",
                                                    onAction = {
                                                        val projMgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                                        liveProjectionPregrantLauncher.launch(projMgr.createScreenCaptureIntent())
                                                    }
                                                )

                                                PermissionGuideCard(
                                                    icon = Icons.Rounded.AdminPanelSettings,
                                                    title = "5. Admin Perangkat (Kunci Layar)",
                                                    priorityLabel = "OPSIONAL",
                                                    priorityColor = AgentPalette.VioletAccent,
                                                    granted = adminActive,
                                                    description = "Hanya diperlukan bila Pengendali mengirim perintah Kunci Layar jarak jauh.",
                                                    howToEnable = "Ketuk tombol lalu pilih 'Aktifkan aplikasi admin perangkat ini'.",
                                                    actionLabel = if (adminActive) "Admin Perangkat Aktif" else "Aktifkan Admin Perangkat",
                                                    onAction = {
                                                        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                                                            putExtra(
                                                                DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                                                                ComponentName(this@AgentMainActivity, NexusDeviceAdminReceiver::class.java)
                                                            )
                                                            putExtra(
                                                                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                                                                "Digunakan untuk fitur Kunci Layar jarak jauh dari NEXUS REMOTE."
                                                            )
                                                        }
                                                        deviceAdminLauncher.launch(intent)
                                                    }
                                                )

                                                PermissionGuideCard(
                                                    icon = Icons.Rounded.Layers,
                                                    title = "6. Tampil di Atas Aplikasi Lain",
                                                    priorityLabel = "OPSIONAL",
                                                    priorityColor = AgentPalette.TextMuted,
                                                    granted = overlayActive,
                                                    description = "Opsional pada mode Force Close otomatis. Tidak wajib kecuali dibutuhkan di tipe perangkat tertentu.",
                                                    howToEnable = "Ketuk tombol -> Cari NEXUS -> Aktifkan jika diperlukan.",
                                                    actionLabel = if (overlayActive) "Izin Overlay Aktif" else "Atur Izin Overlay",
                                                    onAction = {
                                                        overlaySettingsLauncher.launch(
                                                            Intent(
                                                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                                Uri.parse("package:$packageName")
                                                            )
                                                        )
                                                    }
                                                )

                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(AgentPalette.InnerSurface, RoundedCornerShape(14.dp))
                                                        .border(1.dp, AgentPalette.InnerBorder, RoundedCornerShape(14.dp))
                                                        .clickable { showModeDetails = !showModeDetails }
                                                        .padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = if (isDeviceOwner) {
                                                                "Mode Sistem: Pemilik Perangkat Aktif"
                                                            } else {
                                                                "Info Mode Penguncian & Keamanan"
                                                            },
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = AgentPalette.PrimaryAccent
                                                        )
                                                        Icon(
                                                            imageVector = if (showModeDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                            contentDescription = null,
                                                            tint = AgentPalette.PrimaryAccent,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                    AnimatedVisibility(
                                                        visible = showModeDetails,
                                                        enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                                                        exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
                                                    ) {
                                                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                                            Text(
                                                                "• Mode Normal (Auto Force Close): Saat aplikasi target dibuka, Aksesibilitas langsung menutupnya otomatis kembali ke layar utama & menghentikan proses latarnya.",
                                                                fontSize = 11.sp,
                                                                color = AgentPalette.TextBody
                                                            )
                                                            Text(
                                                                "• Mode Pemilik Perangkat (Device Owner): Membekukan aplikasi penuh di tingkat sistem Android.",
                                                                fontSize = 11.sp,
                                                                color = AgentPalette.TextBody
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        AgentNavTab.SECURITY -> {
                                            // 1. Daftar Aplikasi Terkunci + Buka Darurat Offline
                                            AgentGlassCard(accent = AgentPalette.SecondaryAccent, cardPadding = cardPad) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = AgentPalette.SecondaryAccent)
                                                    Text(
                                                        text = "Aplikasi Terkunci Saat Ini (${lockedPackages.size})",
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                        fontSize = 15.sp
                                                    )
                                                }
                                                if (lockedPackages.isEmpty()) {
                                                    Text(
                                                        "Belum ada aplikasi yang dikunci dari NEXUS REMOTE.",
                                                        fontSize = 12.sp,
                                                        color = AgentPalette.TextMuted
                                                    )
                                                } else {
                                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        lockedPackages.forEach { pkg ->
                                                            Row(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .background(AgentPalette.InnerSurface, RoundedCornerShape(12.dp))
                                                                    .border(1.dp, AgentPalette.InnerBorder, RoundedCornerShape(12.dp))
                                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                Column(modifier = Modifier.weight(1f)) {
                                                                    Text(hardware.getAppLabel(pkg), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                                                    Text(pkg, fontSize = 10.sp, color = AgentPalette.TextMuted)
                                                                }
                                                                StatusChipBadge(
                                                                    text = "FORCE CLOSE",
                                                                    bgColor = AgentPalette.RoseBg,
                                                                    textColor = AgentPalette.RoseLight
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            // 2. Buka Kunci Darurat (Luring)
                                            AgentGlassCard(accent = AgentPalette.PrimaryAccent, cardPadding = cardPad) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Icon(Icons.Rounded.Key, contentDescription = null, tint = AgentPalette.PrimaryAccent)
                                                    Text("Buka Kunci Darurat (Luring)", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                                                }
                                                Text(
                                                    "Masukkan PIN Darurat 6–8 digit yang dibuat saat pemasangan perangkat jika perlu membuka aplikasi terkunci saat perangkat luring (dibatasi 5 percobaan salah).",
                                                    fontSize = 11.sp,
                                                    color = AgentPalette.TextBody
                                                )
                                                OutlinedTextField(
                                                    value = emergencyUnlockPinInput,
                                                    onValueChange = { emergencyUnlockPinInput = it.filter(Char::isDigit).take(8) },
                                                    label = { Text("PIN Darurat Pemilik") },
                                                    visualTransformation = PasswordVisualTransformation(),
                                                    singleLine = true,
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(14.dp),
                                                    colors = OutlinedTextFieldDefaults.colors(
                                                        focusedBorderColor = AgentPalette.SecondaryAccent,
                                                        unfocusedBorderColor = Color(0x33FFFFFF)
                                                    )
                                                )
                                                if (!emergencyUnlockStatus.isNullOrBlank()) {
                                                    Text(
                                                        text = emergencyUnlockStatus.orEmpty(),
                                                        fontSize = 12.sp,
                                                        color = if (emergencyUnlockStatus!!.contains("berhasil", ignoreCase = true)) AgentPalette.EmeraldOk else AgentPalette.RoseLight
                                                    )
                                                }
                                                Button(
                                                    onClick = {
                                                        when (val res = store.verifyEmergencyPinOffline(emergencyUnlockPinInput)) {
                                                            is AgentSecureStore.PinCheckResult.Success -> {
                                                                val unlockedList = store.getLockedPackages().toList()
                                                                store.unlockPackages(unlockedList)
                                                                hardware.setPackagesSuspendedIfDeviceOwner(unlockedList, false)
                                                                unlockedList.forEach { pkg ->
                                                                    store.queuePendingOfflineUnlock(pkg)
                                                                    store.appendOfflineAudit("EMERGENCY_PIN_UNLOCK", pkg)
                                                                }
                                                                NexusForegroundService.flushPendingOfflineState()
                                                                NexusForegroundService.sendConfirmationUpdate(unlockedList)
                                                                lockedPackages = emptyList()
                                                                emergencyUnlockPinInput = ""
                                                                emergencyUnlockStatus = "Berhasil membuka ${unlockedList.size} aplikasi terkunci."
                                                            }
                                                            is AgentSecureStore.PinCheckResult.Invalid -> {
                                                                store.appendOfflineAudit("EMERGENCY_PIN_FAILED", "ALL")
                                                                emergencyUnlockStatus = "PIN salah (${res.remainingAttempts} percobaan tersisa)"
                                                            }
                                                            is AgentSecureStore.PinCheckResult.LockedOut -> {
                                                                emergencyUnlockStatus = "Terlalu banyak percobaan salah. Coba lagi dalam ${res.secondsRemaining} detik."
                                                            }
                                                            is AgentSecureStore.PinCheckResult.NotConfigured -> {
                                                                emergencyUnlockStatus = "PIN Darurat Pemilik belum dikonfigurasi."
                                                            }
                                                        }
                                                    },
                                                    enabled = lockedPackages.isNotEmpty() && emergencyUnlockPinInput.length >= 6,
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(14.dp),
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = AgentPalette.PrimaryAccent,
                                                        contentColor = AgentPalette.CanvasDeep
                                                    )
                                                ) {
                                                    Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Buka Semua Kunci Darurat", fontWeight = FontWeight.Bold)
                                                }
                                            }

                                            // 3. Kontrol Izin Live Screen Otomatis (1x Persetujuan)
                                            AgentGlassCard(
                                                accent = if (liveAlwaysAllowed) AgentPalette.EmeraldStrong else AgentPalette.TextMuted,
                                                cardPadding = cardPad
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        modifier = Modifier.weight(1f)
                                                    ) {
                                                        Icon(
                                                            Icons.Rounded.CastConnected,
                                                            contentDescription = null,
                                                            tint = if (liveAlwaysAllowed) AgentPalette.EmeraldOk else AgentPalette.TextMuted
                                                        )
                                                        Text(
                                                            "Izin Live Screen Otomatis",
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color.White,
                                                            fontSize = 14.sp
                                                        )
                                                    }
                                                    StatusChipBadge(
                                                        text = if (liveAlwaysAllowed) "IZIN 1X AKTIF" else "TANYA TIAP SESI",
                                                        bgColor = if (liveAlwaysAllowed) AgentPalette.EmeraldBg else Color(0x20FFFFFF),
                                                        textColor = if (liveAlwaysAllowed) AgentPalette.EmeraldOk else AgentPalette.TextBody
                                                    )
                                                }
                                                Text(
                                                    text = if (liveAlwaysAllowed) {
                                                        "Persetujuan Live Screen cukup 1 kali dan berjalan tanpa batas waktu hingga dihentikan pengguna. ${if (liveControlAlwaysAllowed) "Kendali sentuh juga otomatis diizinkan." else "Mode hanya-lihat otomatis."}"
                                                    } else {
                                                        "Saat Anda menyetujui Live Screen pertama kali dengan opsi 'Selalu izinkan', sesi berikutnya akan dimulai otomatis tanpa dialog berulang."
                                                    },
                                                    fontSize = 11.sp,
                                                    color = AgentPalette.TextBody
                                                )
                                                if (liveAlwaysAllowed) {
                                                    FlowRow(
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        OutlinedButton(
                                                            onClick = {
                                                                val nextCtrl = !liveControlAlwaysAllowed
                                                                store.liveControlAlwaysAllowed = nextCtrl
                                                                liveControlAlwaysAllowed = nextCtrl
                                                                status = if (nextCtrl) "Kendali sentuh otomatis diaktifkan" else "Diubah ke mode lihat saja otomatis"
                                                            },
                                                            modifier = Modifier.weight(1f).widthIn(min = 120.dp),
                                                            shape = RoundedCornerShape(12.dp)
                                                        ) {
                                                            Text(
                                                                text = if (liveControlAlwaysAllowed) "Hanya Lihat" else "Izinkan Kendali",
                                                                fontSize = 11.sp,
                                                                color = AgentPalette.PrimaryAccent
                                                            )
                                                        }
                                                        OutlinedButton(
                                                            onClick = {
                                                                NexusScreenShareService.revokeSavedPermission(applicationContext)
                                                                liveAlwaysAllowed = false
                                                                liveControlAlwaysAllowed = false
                                                                status = "Izin Live Screen otomatis dicabut"
                                                            },
                                                            modifier = Modifier.weight(1f).widthIn(min = 130.dp),
                                                            shape = RoundedCornerShape(12.dp)
                                                        ) {
                                                            Text("Cabut Izin Otomatis", fontSize = 11.sp, color = AgentPalette.RoseLight)
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        AgentNavTab.HISTORY -> {
                                            AgentGlassCard(cardPadding = cardPad) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.History, contentDescription = null, tint = AgentPalette.PrimaryAccent, modifier = Modifier.size(18.dp))
                                                        Text("Riwayat Aktivitas HP Ini", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                                                    }
                                                    Text("${activityLogs.size} catatan", fontSize = 11.sp, color = AgentPalette.TextMuted)
                                                }

                                                if (activityLogs.isEmpty()) {
                                                    Text(
                                                        "Belum ada aktivitas Force Close atau perintah dari Pengendali.",
                                                        fontSize = 12.sp,
                                                        color = AgentPalette.TextMuted
                                                    )
                                                } else {
                                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        activityLogs.forEach { log ->
                                                            val timeText = remember(log.timestamp) {
                                                                SimpleDateFormat("HH:mm:ss", Locale("id", "ID")).format(Date(log.timestamp))
                                                            }
                                                            Column(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .background(
                                                                        if (log.isAlert) AgentPalette.RoseBg else AgentPalette.InnerSurface,
                                                                        RoundedCornerShape(12.dp)
                                                                    )
                                                                    .border(
                                                                        1.dp,
                                                                        if (log.isAlert) (if (isPureClear) Color(0x45FFFFFF) else Color(0x44FB7185)) else AgentPalette.InnerBorder,
                                                                        RoundedCornerShape(12.dp)
                                                                    )
                                                                    .padding(10.dp),
                                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                                ) {
                                                                    Text(
                                                                        text = log.title,
                                                                        fontSize = 12.sp,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        color = if (log.isAlert) AgentPalette.RoseLight else AgentPalette.PrimaryAccent
                                                                    )
                                                                    Text(
                                                                        text = timeText,
                                                                        fontSize = 10.sp,
                                                                        color = AgentPalette.TextMuted
                                                                    )
                                                                }
                                                                Text(
                                                                    text = log.details,
                                                                    fontSize = 11.sp,
                                                                    color = AgentPalette.TextBody
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        AgentNavTab.THEME -> {
                                            val sliderColors = SliderDefaults.colors(
                                                thumbColor = AgentPalette.PrimaryAccent,
                                                activeTrackColor = AgentPalette.PrimaryAccent,
                                                inactiveTrackColor = Color(0x28FFFFFF)
                                            )

                                            // 1. Pratinjau Langsung Kaca Cair
                                            AgentGlassCard(accent = AgentPalette.PrimaryAccent, cardPadding = cardPad) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        modifier = Modifier.weight(1f)
                                                    ) {
                                                        Icon(
                                                            Icons.Rounded.Tune,
                                                            contentDescription = null,
                                                            tint = AgentPalette.PrimaryAccent,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Column {
                                                            Text(
                                                                "Pratinjau Kaca Cair Aktif",
                                                                fontWeight = FontWeight.Bold,
                                                                color = Color.White,
                                                                fontSize = 15.sp
                                                            )
                                                            Text(
                                                                "Berlaku ke seluruh beranda, kartu, header, dock & popup APK",
                                                                fontSize = 11.sp,
                                                                color = AgentPalette.TextMuted
                                                            )
                                                        }
                                                    }
                                                    StatusChipBadge(
                                                        text = "${(glassCfg.transparency * 100).roundToInt()}% BENING",
                                                        bgColor = Color(0x1EFFFFFF),
                                                        textColor = AgentPalette.PrimaryAccent
                                                    )
                                                }

                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .background(AgentPalette.InnerSurface)
                                                        .border(1.dp, AgentPalette.InnerBorder, RoundedCornerShape(16.dp))
                                                        .padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = glassCfg.style.label,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White
                                                    )
                                                    Text(
                                                        text = glassCfg.style.subtitle,
                                                        fontSize = 11.sp,
                                                        color = AgentPalette.TextBody
                                                    )
                                                    Text(
                                                        text = "Transparansi ${(glassCfg.transparency * 100).roundToInt()}% · Blur ${glassCfg.blurDp.roundToInt()} dp · Radius ${glassCfg.cornerRadius.roundToInt()} dp",
                                                        fontSize = 10.sp,
                                                        color = AgentPalette.TextMuted
                                                    )
                                                }
                                            }

                                            // 2. Pilihan Tema Tampilan (6 Tema Resmi NEXUS)
                                            AgentGlassCard(cardPadding = cardPad) {
                                                Text(
                                                    "1. Pilihan Tema Tampilan",
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
                                                    fontSize = 15.sp
                                                )
                                                Text(
                                                    "Pilih gaya Kaca Cair, Anime, Komik Detektif Conan, Saitama One-Punch, atau Putri Pita Merah.",
                                                    fontSize = 11.sp,
                                                    color = AgentPalette.TextMuted
                                                )
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    AgentBackgroundStyle.entries.forEach { option ->
                                                        val selected = glassCfg.style == option
                                                        val activeBg = when {
                                                            selected && option.isConanComic -> Color(0x36B45309)
                                                            selected && option.isSaitamaComic -> Color(0x34CA8A04)
                                                            selected && option.isCrimsonLady -> Color(0x36BE123C)
                                                            selected && option.isCobaltLiquid -> Color(0x381D4ED8)
                                                            selected -> Color(0x28FFFFFF)
                                                            else -> AgentPalette.InnerSurface
                                                        }
                                                        val activeBorder = if (selected) {
                                                            option.primaryGlow.copy(alpha = 0.92f)
                                                        } else {
                                                            AgentPalette.InnerBorder
                                                        }
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clip(RoundedCornerShape(16.dp))
                                                                .background(activeBg)
                                                                .border(
                                                                    width = if (selected) 1.4.dp else 1.dp,
                                                                    color = activeBorder,
                                                                    shape = RoundedCornerShape(16.dp)
                                                                )
                                                                .clickable {
                                                                    updateAgentGlassConfig { cur ->
                                                                        cur.copy(
                                                                            style = option,
                                                                            transparency = cur.transparency.coerceAtLeast(0.75f),
                                                                            borderOpacity = cur.borderOpacity.coerceAtLeast(0.36f)
                                                                        )
                                                                    }
                                                                }
                                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(38.dp)
                                                                    .clip(RoundedCornerShape(11.dp))
                                                                    .background(
                                                                        when {
                                                                            option.isCobaltLiquid -> Brush.linearGradient(
                                                                                listOf(Color(0xFF60A5FA), Color(0xFF1D4ED8), Color(0xFF040D26))
                                                                            )
                                                                            else -> Brush.linearGradient(
                                                                                listOf(Color.White.copy(alpha = 0.36f), Color(0xFF0A0B0E))
                                                                            )
                                                                        }
                                                                    )
                                                                    .border(
                                                                        1.2.dp,
                                                                        option.primaryGlow.copy(alpha = 0.85f),
                                                                        RoundedCornerShape(11.dp)
                                                                    )
                                                            ) {
                                                                when {
                                                                    option.isAnimeDark -> Image(
                                                                        painter = painterResource(id = R.drawable.nexus_theme_anime_bg),
                                                                        contentDescription = null,
                                                                        contentScale = ContentScale.Crop,
                                                                        alignment = Alignment.TopCenter,
                                                                        modifier = Modifier.fillMaxSize()
                                                                    )
                                                                    option.isConanComic -> {
                                                                        Image(
                                                                            painter = painterResource(id = R.drawable.nexus_theme_conan_manga),
                                                                            contentDescription = null,
                                                                            contentScale = ContentScale.Crop,
                                                                            modifier = Modifier.fillMaxSize().alpha(0.35f)
                                                                        )
                                                                        Image(
                                                                            painter = painterResource(id = R.drawable.nexus_theme_conan_glass),
                                                                            contentDescription = null,
                                                                            contentScale = ContentScale.Crop,
                                                                            alignment = Alignment.Center,
                                                                            modifier = Modifier.fillMaxSize()
                                                                        )
                                                                    }
                                                                    option.isSaitamaComic -> {
                                                                        Image(
                                                                            painter = painterResource(id = R.drawable.nexus_theme_saitama_suit),
                                                                            contentDescription = null,
                                                                            contentScale = ContentScale.Crop,
                                                                            alignment = Alignment.TopCenter,
                                                                            modifier = Modifier.fillMaxSize()
                                                                        )
                                                                    }
                                                                    option.isCrimsonLady -> Image(
                                                                        painter = painterResource(id = R.drawable.nexus_theme_crimson_lady),
                                                                        contentDescription = null,
                                                                        contentScale = ContentScale.Crop,
                                                                        alignment = Alignment.TopCenter,
                                                                        modifier = Modifier.fillMaxSize()
                                                                    )
                                                                    option.isCobaltLiquid -> Image(
                                                                        painter = painterResource(id = R.drawable.nexus_theme_liquid_blue_bg),
                                                                        contentDescription = null,
                                                                        contentScale = ContentScale.Crop,
                                                                        modifier = Modifier.fillMaxSize()
                                                                    )
                                                                }
                                                            }
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(
                                                                    text = option.label,
                                                                    fontSize = 13.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = Color.White
                                                                )
                                                                Text(
                                                                    text = option.subtitle,
                                                                    fontSize = 11.sp,
                                                                    color = AgentPalette.TextMuted
                                                                )
                                                            }
                                                            if (selected) {
                                                                Icon(
                                                                    Icons.Rounded.CheckCircle,
                                                                    contentDescription = "Aktif",
                                                                    tint = option.primaryGlow,
                                                                    modifier = Modifier.size(20.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            // 3. Pengaturan Transparansi & Optik Kaca Cair
                                            AgentGlassCard(cardPadding = cardPad) {
                                                Text(
                                                    "2. Tingkat Transparansi Kaca",
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
                                                    fontSize = 15.sp
                                                )
                                                Text(
                                                    "Geser ke kanan untuk kaca yang semakin bening tembus pandang (15%–95%).",
                                                    fontSize = 11.sp,
                                                    color = AgentPalette.TextMuted
                                                )

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text("Kebeningan Panel", fontSize = 12.sp, color = AgentPalette.TextBody)
                                                    Text(
                                                        "${(glassCfg.transparency * 100).roundToInt()}%",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = AgentPalette.PrimaryAccent
                                                    )
                                                }
                                                Slider(
                                                    value = glassCfg.transparency,
                                                    onValueChange = { v ->
                                                        updateAgentGlassConfig { it.copy(transparency = v.coerceIn(0.15f, 0.95f)) }
                                                    },
                                                    valueRange = 0.15f..0.95f,
                                                    colors = sliderColors
                                                )

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    listOf(0.15f to "15%", 0.50f to "50%", 0.75f to "75%", 0.90f to "90%").forEach { (preset, label) ->
                                                        val activePreset = abs(glassCfg.transparency - preset) < 0.04f
                                                        Box(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .clip(RoundedCornerShape(10.dp))
                                                                .background(
                                                                    if (activePreset) {
                                                                        when {
                                                                            isConanComic -> Color(0x44B45309)
                                                                            isSaitamaComic -> Color(0x44CA8A04)
                                                                            isCrimsonLady -> Color(0x44BE123C)
                                                                            isCobaltLiquid -> Color(0x443B82F6)
                                                                            else -> Color.White.copy(alpha = 0.22f)
                                                                        }
                                                                    } else {
                                                                        AgentPalette.InnerSurface
                                                                    }
                                                                )
                                                                .border(
                                                                    0.9.dp,
                                                                    if (activePreset) {
                                                                        glassCfg.style.primaryGlow.copy(alpha = 0.90f)
                                                                    } else {
                                                                        AgentPalette.InnerBorder
                                                                    },
                                                                    RoundedCornerShape(10.dp)
                                                                )
                                                                .clickable { updateAgentGlassConfig { it.copy(transparency = preset) } }
                                                                .padding(vertical = 6.dp),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Text(
                                                                text = label,
                                                                fontSize = 11.sp,
                                                                fontWeight = if (activePreset) FontWeight.Bold else FontWeight.Medium,
                                                                color = Color.White
                                                            )
                                                        }
                                                    }
                                                }

                                                Spacer(Modifier.height(4.dp))
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text("Ketebalan Garis Kristal", fontSize = 12.sp, color = AgentPalette.TextBody)
                                                    Text(
                                                        "${(glassCfg.borderOpacity * 100).roundToInt()}%",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = AgentPalette.PrimaryAccent
                                                    )
                                                }
                                                Slider(
                                                    value = glassCfg.borderOpacity,
                                                    onValueChange = { v ->
                                                        updateAgentGlassConfig { it.copy(borderOpacity = v.coerceIn(0.08f, 0.68f)) }
                                                    },
                                                    valueRange = 0.08f..0.68f,
                                                    colors = sliderColors
                                                )

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text("Kilau Cahaya Latar", fontSize = 12.sp, color = AgentPalette.TextBody)
                                                    Text(
                                                        "${(glassCfg.glowIntensity * 100).roundToInt()}%",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = AgentPalette.PrimaryAccent
                                                    )
                                                }
                                                Slider(
                                                    value = glassCfg.glowIntensity,
                                                    onValueChange = { v ->
                                                        updateAgentGlassConfig { it.copy(glowIntensity = v.coerceIn(0f, 1f)) }
                                                    },
                                                    valueRange = 0f..1f,
                                                    colors = sliderColors
                                                )

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text("Intensitas Blur Latar", fontSize = 12.sp, color = AgentPalette.TextBody)
                                                    Text(
                                                        "${glassCfg.blurDp.roundToInt()} dp",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = AgentPalette.PrimaryAccent
                                                    )
                                                }
                                                Slider(
                                                    value = glassCfg.blurDp,
                                                    onValueChange = { v ->
                                                        updateAgentGlassConfig { it.copy(blurDp = v.coerceIn(0f, 36f)) }
                                                    },
                                                    valueRange = 0f..36f,
                                                    colors = sliderColors
                                                )

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text("Radius Sudut Kaca", fontSize = 12.sp, color = AgentPalette.TextBody)
                                                    Text(
                                                        "${glassCfg.cornerRadius.roundToInt()} dp",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = AgentPalette.PrimaryAccent
                                                    )
                                                }
                                                Slider(
                                                    value = glassCfg.cornerRadius,
                                                    onValueChange = { v ->
                                                        updateAgentGlassConfig { it.copy(cornerRadius = v.coerceIn(12f, 32f)) }
                                                    },
                                                    valueRange = 12f..32f,
                                                    colors = sliderColors
                                                )

                                                Button(
                                                    onClick = {
                                                        updateAgentGlassConfig { AgentGlassConfig() }
                                                        status = "Tema direset ke Kaca Bening (85%)"
                                                    },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(14.dp),
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = AgentPalette.PrimaryAccent,
                                                        contentColor = AgentPalette.CanvasDeep
                                                    )
                                                ) {
                                                    Text("Reset ke Tema Bawaan", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    }

                                    // Kartu Versi APK & Update selalu rapi di bagian paling bawah setiap tab
                                    AgentGlassCard(cardPadding = cardPad) {
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Column(modifier = Modifier.widthIn(min = 160.dp)) {
                                                Text(
                                                    text = "NEXUS · Versi ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color.White
                                                )
                                                Text(
                                                    text = updateStatusText ?: "Dikembangkan oleh Gunn Manggda · Update otomatis siap.",
                                                    fontSize = 10.sp,
                                                    color = AgentPalette.TextMuted
                                                )
                                            }
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                TextButton(
                                                    onClick = { runUpdateCheck(autoDownload = false, forceShowOverlay = true, isManual = true) },
                                                    enabled = !updateChecking && updateDownloadPct == null
                                                ) {
                                                    Text(
                                                        text = if (updateChecking) "Memeriksa..." else "Cek Update",
                                                        color = AgentPalette.PrimaryAccent,
                                                        fontSize = 12.sp
                                                    )
                                                }
                                                if (availableUpdate != null) {
                                                    TextButton(
                                                        onClick = { showUpdateOverlay = true },
                                                        enabled = updateDownloadPct == null
                                                    ) {
                                                        Text(
                                                            text = "Perbarui",
                                                            color = AgentPalette.EmeraldOk,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 3. Floating Liquid Glass Lens Dock untuk Agen
                        AgentFloatingLiquidGlassDock(
                            activeTab = activeTab,
                            compactScreen = compactScreen,
                            onSelectTab = { activeTab = it },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .widthIn(max = contentMaxWidth)
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = horizontalPad, vertical = 10.dp)
                        )
                    }

                    if (upfrontWizardActive && currentWizardStep != null) {
                        val stepNow = currentWizardStep!!
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(if (isPureClear) Color(0x98040507) else Color(0x78020617))
                                .navigationBarsPadding()
                                .padding(horizontal = horizontalPad, vertical = 18.dp),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
                                AgentGlassCard(accent = AgentPalette.PrimaryAccent, cardPadding = cardPad) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .background(AgentPalette.InnerSurface, RoundedCornerShape(10.dp))
                                                .border(1.dp, AgentPalette.InnerBorder, RoundedCornerShape(10.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = AgentPalette.PrimaryAccent, modifier = Modifier.size(18.dp))
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Konfigurasi Layanan (${stepNow.index}/7)",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = AgentPalette.TextMuted
                                            )
                                            Text(
                                                text = stepNow.title,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                    Text(
                                        text = stepNow.subtitle,
                                        fontSize = 12.sp,
                                        color = AgentPalette.TextBody
                                    )
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { skipAllRemainingWizardSteps() },
                                            modifier = Modifier.weight(1f).widthIn(min = 100.dp),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text("Lewati", fontSize = 12.sp, color = AgentPalette.TextBody)
                                        }
                                        Button(
                                            onClick = { launchWizardStepFn(stepNow) },
                                            modifier = Modifier.weight(1.3f).widthIn(min = 120.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = AgentPalette.PrimaryAccent,
                                                contentColor = AgentPalette.CanvasDeep
                                            )
                                        ) {
                                            Text("Lanjutkan", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (showUpdateOverlay && availableUpdate != null) {
                        val overlayInfo = availableUpdate!!
                        AgentUpdateOverlayDialog(
                            updateInfo = overlayInfo,
                            downloadProgress = updateDownloadPct,
                            needsInstallPermission = needsInstallPermission,
                            statusText = updateStatusText,
                            isPureClear = isPureClear,
                            glassTransparency = glassCfg.transparency,
                            themeStyleKey = glassCfg.style.key,
                            onDismiss = { showUpdateOverlay = false },
                            onUpdateNow = { startDownloadAndInstall(overlayInfo, autoLaunch = true) },
                            onOpenInstallPermission = {
                                val apk = readyUpdateApk
                                if (apk != null) {
                                    updater.savePendingInstall(apk, overlayInfo, waitingPermission = true)
                                }
                                updater.openInstallPermissionSettings()
                            }
                        )
                    }
                }
            }
        }
    }
}
}

@Composable
private fun AgentFloatingLiquidGlassDock(
    activeTab: AgentNavTab,
    compactScreen: Boolean,
    onSelectTab: (AgentNavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val cfg = LocalAgentGlassConfig.current
    val isPureClear = cfg.isPureClear
    val clarity = cfg.transparency.coerceIn(0.15f, 0.95f)

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val tabs = AgentNavTab.entries
    val tabCount = tabs.size
    val activeIdx = activeTab.ordinal

    val lensPos = remember { Animatable(activeIdx.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var trackWidthPx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(activeIdx, isDragging) {
        if (!isDragging) {
            lensPos.animateTo(
                targetValue = activeIdx.toFloat(),
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 340f)
            )
        }
    }

    val floatIdx = lensPos.value.coerceIn(0f, (tabCount - 1).toFloat())
    val motionDist = abs(floatIdx - floatIdx.roundToInt())
    val stretch = if (isDragging) 0.14f else (motionDist * 0.24f).coerceIn(0f, 0.16f)
    val lensScaleX = (if (isDragging) 1.12f else 1.04f) + stretch
    val lensScaleY = (if (isDragging) 1.14f else 1.05f) - stretch * 0.25f

    val isAnimeDark = cfg.isAnimeDark
    val isCobaltLiquid = cfg.isCobaltLiquid
    val isConanComic = cfg.isConanComic
    val isSaitamaComic = cfg.isSaitamaComic
    val isCrimsonLady = cfg.isCrimsonLady

    val dockBrush = when {
        isAnimeDark -> {
            val ba = ((1f - clarity) * 0.34f + 0.48f).coerceIn(0.42f, 0.84f)
            Brush.linearGradient(listOf(Color(0xFF14151A).copy(alpha = ba), Color(0xFF050507).copy(alpha = ba)))
        }
        isConanComic -> {
            val ba = ((1f - clarity) * 0.36f + 0.46f).coerceIn(0.38f, 0.82f)
            Brush.linearGradient(listOf(Color(0xFF231A13).copy(alpha = ba), Color(0xFF0C0805).copy(alpha = ba)))
        }
        isSaitamaComic -> {
            val ba = ((1f - clarity) * 0.36f + 0.46f).coerceIn(0.38f, 0.82f)
            Brush.linearGradient(listOf(Color(0xFF1C1C22).copy(alpha = ba), Color(0xFF070709).copy(alpha = ba)))
        }
        isCrimsonLady -> {
            val ba = ((1f - clarity) * 0.38f + 0.42f).coerceIn(0.34f, 0.80f)
            Brush.linearGradient(listOf(Color(0xFF340A18).copy(alpha = ba), Color(0xFF0E0206).copy(alpha = ba)))
        }
        isCobaltLiquid -> {
            val ba = ((1f - clarity) * 0.42f + 0.24f).coerceIn(0.22f, 0.70f)
            Brush.linearGradient(listOf(Color(0xFF1B4DB8).copy(alpha = ba * 0.74f), Color(0xFF051132).copy(alpha = ba * 0.84f)))
        }
        else -> {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = ((1f - clarity) * 0.22f + 0.03f).coerceIn(0.025f, 0.24f)),
                    Color.Black.copy(alpha = ((1f - clarity) * 0.26f + 0.05f).coerceIn(0.04f, 0.28f))
                )
            )
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(28.dp))
            .background(dockBrush, RoundedCornerShape(28.dp))
            .drawWithContent {
                drawContent()
                val cr = 28.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White.copy(alpha = if (isCobaltLiquid || isCrimsonLady) 0.22f else 0.18f), Color.Transparent),
                        startY = 0f,
                        endY = size.height * 0.44f
                    ),
                    topLeft = Offset.Zero,
                    size = Size(size.width, size.height * 0.45f),
                    cornerRadius = CornerRadius(cr, cr)
                )
                drawRoundRect(
                    brush = Brush.sweepGradient(
                        when {
                            isConanComic -> listOf(
                                Color(0xFFFDE68A).copy(alpha = 0.94f),
                                Color(0xFFFBBF24).copy(alpha = 0.84f),
                                Color(0xFFEF4444).copy(alpha = 0.78f),
                                Color(0xFFFDE68A).copy(alpha = 0.94f)
                            )
                            isSaitamaComic -> listOf(
                                Color(0xFFFACC15).copy(alpha = 0.94f),
                                Color.White.copy(alpha = 0.86f),
                                Color(0xFFEF4444).copy(alpha = 0.80f),
                                Color(0xFFFACC15).copy(alpha = 0.94f)
                            )
                            isCrimsonLady -> listOf(
                                Color(0xFFFDA4AF).copy(alpha = 0.94f),
                                Color(0xFFF43F5E).copy(alpha = 0.86f),
                                Color(0xFFE11D48).copy(alpha = 0.78f),
                                Color(0xFFFDA4AF).copy(alpha = 0.94f)
                            )
                            isCobaltLiquid -> listOf(
                                Color.White.copy(alpha = 0.94f),
                                Color(0xFF60A5FA).copy(alpha = 0.88f),
                                Color(0xFF38BDF8).copy(alpha = 0.78f),
                                Color(0xFF93C5FD).copy(alpha = 0.86f),
                                Color.White.copy(alpha = 0.94f)
                            )
                            else -> listOf(
                                Color.White.copy(alpha = (cfg.borderOpacity * 1.48f).coerceIn(0.24f, 0.88f)),
                                Color(0xFFE4E4E7).copy(alpha = (cfg.borderOpacity * 0.55f).coerceIn(0.10f, 0.36f)),
                                Color.White.copy(alpha = (cfg.borderOpacity * 1.15f).coerceIn(0.16f, 0.68f)),
                                Color(0xFFA1A1AA).copy(alpha = (cfg.borderOpacity * 0.45f).coerceIn(0.08f, 0.30f)),
                                Color.White.copy(alpha = (cfg.borderOpacity * 1.48f).coerceIn(0.24f, 0.88f))
                            )
                        },
                        center = Offset(size.width * 0.5f, size.height * 0.5f)
                    ),
                    topLeft = Offset(0.75.dp.toPx(), 0.75.dp.toPx()),
                    size = Size((size.width - 1.5.dp.toPx()).coerceAtLeast(1f), (size.height - 1.5.dp.toPx()).coerceAtLeast(1f)),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(width = 1.25.dp.toPx())
                )
            }
            .padding(horizontal = 5.dp, vertical = 5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { trackWidthPx = it.width.toFloat() }
                .pointerInput(tabCount) {
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            isDragging = true
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val slotW = w / tabCount
                            val target = ((startOffset.x - slotW * 0.5f) / slotW)
                                .coerceIn(0f, (tabCount - 1).toFloat())
                            scope.launch { lensPos.snapTo(target) }
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val slotW = w / tabCount
                            val target = ((change.position.x - slotW * 0.5f) / slotW)
                                .coerceIn(0f, (tabCount - 1).toFloat())
                            scope.launch { lensPos.snapTo(target) }
                        },
                        onDragEnd = {
                            isDragging = false
                            val snapped = lensPos.value.roundToInt().coerceIn(0, tabCount - 1)
                            scope.launch {
                                lensPos.animateTo(
                                    snapped.toFloat(),
                                    spring(dampingRatio = 0.66f, stiffness = 360f)
                                )
                            }
                            val picked = tabs[snapped]
                            if (picked != activeTab) {
                                onSelectTab(picked)
                            }
                        },
                        onDragCancel = {
                            isDragging = false
                            val snapped = lensPos.value.roundToInt().coerceIn(0, tabCount - 1)
                            scope.launch {
                                lensPos.animateTo(
                                    snapped.toFloat(),
                                    spring(dampingRatio = 0.72f, stiffness = 360f)
                                )
                            }
                        }
                    )
                }
        ) {
            val slotPx = if (trackWidthPx > 0f) trackWidthPx / tabCount else 0f
            val slotWidthDp = with(density) { slotPx.toDp() }
            if (slotPx > 1f) {
                Canvas(
                    modifier = Modifier
                        .offset { IntOffset((floatIdx * slotPx).roundToInt(), 0) }
                        .width(slotWidthDp)
                        .height(52.dp)
                        .graphicsLayer {
                            scaleX = lensScaleX
                            scaleY = lensScaleY
                        }
                ) {
                    val cr = 22.dp.toPx()
                    val w = size.width
                    val h = size.height
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isPureClear) 0.30f else 0.34f),
                                Color.White.copy(alpha = if (isPureClear) 0.08f else 0.11f),
                                Color.White.copy(alpha = if (isPureClear) 0.18f else 0.22f)
                            )
                        ),
                        topLeft = Offset.Zero,
                        size = Size(w, h),
                        cornerRadius = CornerRadius(cr, cr)
                    )
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.58f), Color.Transparent),
                            startY = 1.dp.toPx(),
                            endY = h * 0.44f
                        ),
                        topLeft = Offset(w * 0.10f, 1.5.dp.toPx()),
                        size = Size(w * 0.80f, h * 0.40f),
                        cornerRadius = CornerRadius(cr * 0.7f, cr * 0.7f)
                    )
                    drawRoundRect(
                        brush = Brush.sweepGradient(
                            colors = when {
                                isConanComic -> listOf(
                                    Color.White.copy(alpha = 0.96f),
                                    Color(0xFFFBBF24).copy(alpha = 0.92f),
                                    Color(0xFFEF4444).copy(alpha = 0.84f),
                                    Color(0xFFFDE68A).copy(alpha = 0.92f),
                                    Color.White.copy(alpha = 0.96f)
                                )
                                isSaitamaComic -> listOf(
                                    Color.White.copy(alpha = 0.96f),
                                    Color(0xFFFACC15).copy(alpha = 0.94f),
                                    Color(0xFFEF4444).copy(alpha = 0.86f),
                                    Color(0xFFFEF08A).copy(alpha = 0.90f),
                                    Color.White.copy(alpha = 0.96f)
                                )
                                isCrimsonLady -> listOf(
                                    Color.White.copy(alpha = 0.96f),
                                    Color(0xFFF43F5E).copy(alpha = 0.94f),
                                    Color(0xFFE11D48).copy(alpha = 0.86f),
                                    Color(0xFFFDA4AF).copy(alpha = 0.92f),
                                    Color.White.copy(alpha = 0.96f)
                                )
                                isPureClear -> listOf(
                                    Color.White.copy(alpha = 0.96f),
                                    Color(0xFFE4E4E7).copy(alpha = 0.45f),
                                    Color.White.copy(alpha = 0.90f),
                                    Color(0xFFD4D4D8).copy(alpha = 0.40f),
                                    Color.White.copy(alpha = 0.96f)
                                )
                                else -> listOf(
                                    Color.White.copy(alpha = 0.98f),
                                    Color(0xFF60A5FA).copy(alpha = 0.94f),
                                    Color(0xFF38BDF8).copy(alpha = 0.85f),
                                    Color(0xFF93C5FD).copy(alpha = 0.92f),
                                    Color(0xFF3B82F6).copy(alpha = 0.84f),
                                    Color.White.copy(alpha = 0.98f)
                                )
                            },
                            center = Offset(w * 0.5f, h * 0.5f)
                        ),
                        topLeft = Offset(0.8.dp.toPx(), 0.8.dp.toPx()),
                        size = Size((w - 1.6.dp.toPx()).coerceAtLeast(1f), (h - 1.6.dp.toPx()).coerceAtLeast(1f)),
                        cornerRadius = CornerRadius(cr, cr),
                        style = Stroke(width = 1.6.dp.toPx())
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { idx, navTab ->
                    val proximity = (1f - abs(floatIdx - idx)).coerceIn(0f, 1f)
                    val highlighted = proximity > 0.45f
                    val scale = 0.95f + proximity * 0.16f
                    val fgColor = if (highlighted) Color.White else if (isPureClear) Color(0xFFA1A1AA) else Color(0xFF94A3B8)
                    val interaction = remember { MutableInteractionSource() }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(
                                interactionSource = interaction,
                                indication = null
                            ) { onSelectTab(navTab) }
                            .padding(vertical = 6.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = navTab.icon,
                            contentDescription = navTab.label,
                            tint = fgColor,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = navTab.label,
                            fontSize = if (compactScreen) 9.sp else 10.sp,
                            fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
                            color = fgColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentGlassCard(
    accent: Color = Color(0x33FFFFFF),
    cardPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val cfg = LocalAgentGlassConfig.current
    val isPureClear = cfg.isPureClear
    val isAnimeDark = cfg.isAnimeDark
    val isCobaltLiquid = cfg.isCobaltLiquid
    val isConanComic = cfg.isConanComic
    val isSaitamaComic = cfg.isSaitamaComic
    val isCrimsonLady = cfg.isCrimsonLady
    val hasComicHalftone = cfg.hasComicHalftone
    val clarity = cfg.transparency.coerceIn(0.15f, 0.95f)
    val radiusDp = cfg.cornerRadius.dp
    val shape = RoundedCornerShape(radiusDp)

    val fillBrush = when {
        isAnimeDark -> {
            val baseAlpha = ((1f - clarity) * 0.34f + 0.46f).coerceIn(0.42f, 0.82f)
            Brush.linearGradient(
                listOf(
                    Color(0xFF14151A).copy(alpha = baseAlpha),
                    Color(0xFF090A0D).copy(alpha = (baseAlpha + 0.08f).coerceAtMost(0.90f)),
                    Color(0xFF040406).copy(alpha = (baseAlpha + 0.12f).coerceAtMost(0.92f))
                )
            )
        }
        isConanComic -> {
            val baseAlpha = ((1f - clarity) * 0.36f + 0.44f).coerceIn(0.38f, 0.84f)
            Brush.linearGradient(
                listOf(
                    Color(0xFF231A13).copy(alpha = baseAlpha),
                    Color(0xFF140E09).copy(alpha = (baseAlpha + 0.08f).coerceAtMost(0.90f)),
                    Color(0xFF0A0705).copy(alpha = (baseAlpha + 0.12f).coerceAtMost(0.92f))
                )
            )
        }
        isSaitamaComic -> {
            val baseAlpha = ((1f - clarity) * 0.36f + 0.44f).coerceIn(0.38f, 0.84f)
            Brush.linearGradient(
                listOf(
                    Color(0xFF1C1C22).copy(alpha = baseAlpha),
                    Color(0xFF0F0F13).copy(alpha = (baseAlpha + 0.08f).coerceAtMost(0.90f)),
                    Color(0xFF070709).copy(alpha = (baseAlpha + 0.12f).coerceAtMost(0.92f))
                )
            )
        }
        isCrimsonLady -> {
            val baseAlpha = ((1f - clarity) * 0.38f + 0.40f).coerceIn(0.34f, 0.82f)
            Brush.linearGradient(
                listOf(
                    Color(0xFF380917).copy(alpha = baseAlpha),
                    Color(0xFF1D040C).copy(alpha = (baseAlpha + 0.08f).coerceAtMost(0.88f)),
                    Color(0xFF0B0205).copy(alpha = (baseAlpha + 0.12f).coerceAtMost(0.92f))
                )
            )
        }
        isCobaltLiquid -> {
            val blueAlpha = ((1f - clarity) * 0.42f + 0.22f).coerceIn(0.20f, 0.68f)
            Brush.linearGradient(
                listOf(
                    Color(0xFF1B4DB8).copy(alpha = blueAlpha * 0.72f),
                    Color(0xFF0B2562).copy(alpha = blueAlpha * 0.64f),
                    Color(0xFF051132).copy(alpha = blueAlpha * 0.78f)
                )
            )
        }
        else -> {
            val topAlpha = ((1f - clarity) * 0.22f + 0.06f).coerceIn(0.05f, 0.28f)
            val midAlpha = (topAlpha * 0.45f).coerceIn(0.02f, 0.14f)
            val botAlpha = ((1f - clarity) * 0.28f + 0.16f).coerceIn(0.14f, 0.48f)
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = topAlpha),
                    Color(0xFFD4D4D8).copy(alpha = midAlpha),
                    Color(0xFF090A0C).copy(alpha = botAlpha)
                )
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            .clip(shape)
            .background(fillBrush, shape)
            .drawWithContent {
                drawContent()
                val cr = radiusDp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isCobaltLiquid || isCrimsonLady) 0.24f else 0.18f),
                            Color.White.copy(alpha = 0.03f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = size.height * 0.42f
                    ),
                    topLeft = Offset.Zero,
                    size = Size(size.width, size.height * 0.44f),
                    cornerRadius = CornerRadius(cr, cr)
                )

                if (!isAnimeDark && !hasComicHalftone) {
                    val streak = Path().apply {
                        moveTo(size.width * 0.52f, 0f)
                        lineTo(size.width * 0.84f, 0f)
                        lineTo(size.width * 0.42f, size.height)
                        lineTo(size.width * 0.14f, size.height)
                        close()
                    }
                    drawPath(
                        path = streak,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isCobaltLiquid || isCrimsonLady) 0.09f else 0.065f),
                                Color.Transparent
                            ),
                            start = Offset(size.width * 0.7f, 0f),
                            end = Offset(size.width * 0.2f, size.height)
                        )
                    )
                }

                if (hasComicHalftone && size.height >= 42.dp.toPx() && size.width >= 100.dp.toPx()) {
                    val dotColor = if (isConanComic) Color(0xFFFBBF24) else Color(0xFFFACC15)
                    val dotStep = 6.dp.toPx()
                    val dotOriginX = size.width - 28.dp.toPx()
                    val dotOriginY = 9.dp.toPx()
                    for (r in 0..2) {
                        for (c in 0..(3 - r)) {
                            val cx = dotOriginX + c * dotStep
                            val cy = dotOriginY + r * dotStep
                            val alpha = (0.26f - r * 0.05f - c * 0.03f).coerceAtLeast(0.08f)
                            drawCircle(
                                color = dotColor.copy(alpha = alpha),
                                radius = (2.2f - r * 0.35f).dp.toPx().coerceAtLeast(0.8.dp.toPx()),
                                center = Offset(cx, cy)
                            )
                        }
                    }
                }

                if ((isAnimeDark || isSaitamaComic) && size.height >= 44.dp.toPx() && size.width >= 120.dp.toPx()) {
                    val slashBaseX = size.width - 34.dp.toPx()
                    val slashBottomY = size.height - 6.dp.toPx()
                    val slashTopY = size.height - 18.dp.toPx()
                    val step = 8.dp.toPx()
                    val tilt = 9.dp.toPx()
                    val slashTint = if (isSaitamaComic) Color(0xFFFACC15).copy(alpha = 0.28f) else Color.White.copy(alpha = 0.24f)
                    for (idx in 0..2) {
                        val sx = slashBaseX + idx * step
                        val p = Path().apply {
                            moveTo(sx, slashBottomY)
                            lineTo(sx + 4.dp.toPx(), slashBottomY)
                            lineTo(sx + 4.dp.toPx() + tilt, slashTopY)
                            lineTo(sx + tilt, slashTopY)
                            close()
                        }
                        drawPath(path = p, color = slashTint)
                    }
                }

                drawRoundRect(
                    brush = Brush.sweepGradient(
                        colors = when {
                            isConanComic -> listOf(
                                Color(0xFFFDE68A).copy(alpha = 0.94f),
                                Color(0xFFFBBF24).copy(alpha = 0.84f),
                                Color(0xFFEF4444).copy(alpha = 0.78f),
                                Color(0xFFFDE68A).copy(alpha = 0.94f)
                            )
                            isSaitamaComic -> listOf(
                                Color(0xFFFACC15).copy(alpha = 0.94f),
                                Color.White.copy(alpha = 0.86f),
                                Color(0xFFEF4444).copy(alpha = 0.82f),
                                Color(0xFFFACC15).copy(alpha = 0.94f)
                            )
                            isCrimsonLady -> listOf(
                                Color(0xFFFDA4AF).copy(alpha = 0.94f),
                                Color(0xFFF43F5E).copy(alpha = 0.88f),
                                Color(0xFFE11D48).copy(alpha = 0.76f),
                                Color(0xFFFDA4AF).copy(alpha = 0.94f)
                            )
                            isCobaltLiquid -> listOf(
                                Color.White.copy(alpha = 0.94f),
                                Color(0xFF60A5FA).copy(alpha = 0.88f),
                                Color(0xFF38BDF8).copy(alpha = 0.74f),
                                Color(0xFF93C5FD).copy(alpha = 0.84f),
                                Color.White.copy(alpha = 0.94f)
                            )
                            else -> listOf(
                                Color.White.copy(alpha = (cfg.borderOpacity * 1.55f).coerceIn(0.28f, 0.92f)),
                                Color(0xFFE4E4E7).copy(alpha = (cfg.borderOpacity * 0.55f).coerceIn(0.10f, 0.44f)),
                                Color.White.copy(alpha = (cfg.borderOpacity * 1.25f).coerceIn(0.20f, 0.84f)),
                                Color(0xFFA1A1AA).copy(alpha = (cfg.borderOpacity * 0.45f).coerceIn(0.08f, 0.38f)),
                                Color.White.copy(alpha = (cfg.borderOpacity * 1.55f).coerceIn(0.28f, 0.92f))
                            )
                        },
                        center = Offset(size.width * 0.5f, size.height * 0.5f)
                    ),
                    topLeft = Offset(0.75.dp.toPx(), 0.75.dp.toPx()),
                    size = Size((size.width - 1.5.dp.toPx()).coerceAtLeast(1f), (size.height - 1.5.dp.toPx()).coerceAtLeast(1f)),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(width = if (isPureClear && !isAnimeDark) 1.15.dp.toPx() else 1.35.dp.toPx())
                )
            }
            .border(
                width = 0.6.dp,
                color = when {
                    isConanComic -> Color(0x66FBBF24)
                    isSaitamaComic -> Color(0x66FACC15)
                    isCrimsonLady -> Color(0x66F43F5E)
                    isCobaltLiquid -> Color(0x6693C5FD)
                    else -> Color.White.copy(alpha = (cfg.borderOpacity * 0.68f).coerceIn(0.12f, 0.48f))
                },
                shape = shape
            )
            .padding(cardPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PermissionGuideCard(
    icon: ImageVector,
    title: String,
    priorityLabel: String,
    priorityColor: Color,
    granted: Boolean,
    description: String,
    howToEnable: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AgentPalette.InnerSurface, RoundedCornerShape(16.dp))
            .border(
                1.dp,
                if (granted) AgentPalette.EmeraldBorder else priorityColor.copy(alpha = 0.42f),
                RoundedCornerShape(16.dp)
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .background(
                            if (granted) AgentPalette.EmeraldBg else priorityColor.copy(alpha = 0.16f),
                            RoundedCornerShape(10.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (granted) AgentPalette.EmeraldOk else priorityColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Column {
                    Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StatusChipBadge(
                            text = priorityLabel,
                            bgColor = priorityColor.copy(alpha = 0.16f),
                            textColor = priorityColor
                        )
                        StatusChipBadge(
                            text = if (granted) "AKTIF" else "PERLU DIAKTIFKAN",
                            bgColor = if (granted) AgentPalette.EmeraldBg else AgentPalette.AmberBg,
                            textColor = if (granted) AgentPalette.EmeraldOk else AgentPalette.AmberWarn
                        )
                    }
                }
            }
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                contentDescription = null,
                tint = if (granted) AgentPalette.EmeraldOk else AgentPalette.AmberWarn,
                modifier = Modifier.size(18.dp)
            )
        }

        Text(description, fontSize = 11.sp, color = AgentPalette.TextBody)

        if (!granted) {
            Text(
                text = "Cara mengaktifkan: $howToEnable",
                fontSize = 11.sp,
                color = AgentPalette.HintText
            )
        }

        OutlinedButton(
            onClick = onAction,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(actionLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun StatusChipBadge(
    text: String,
    bgColor: Color,
    textColor: Color
) {
    Box(
        modifier = Modifier
            .background(bgColor, RoundedCornerShape(999.dp))
            .border(1.dp, textColor.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(text, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = textColor)
    }
}

@Composable
private fun QuickMiniStat(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(AgentPalette.InnerSurface, RoundedCornerShape(12.dp))
            .border(1.dp, color.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, fontSize = 10.sp, color = AgentPalette.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
