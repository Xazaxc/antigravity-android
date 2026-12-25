package com.agy.compose.ui

import android.content.Context
import android.view.View
import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.agy.BuildConfig
import com.agy.adb.AdbPairingManager
import com.agy.backup.BackupManager
import com.agy.compose.components.GlassButtonStyle
import com.agy.compose.components.LiquidGlassBrandIcon
import com.agy.compose.components.LiquidGlassCard
import com.agy.compose.components.LiquidGlassPillButton
import com.agy.compose.components.LiquidGlassSectionHeader
import com.agy.compose.components.LiquidGlassSegmentedControl
import com.agy.compose.components.LiquidGlassStatusDot
import com.agy.compose.components.LiquidGlassToggleRow
import com.agy.compose.network.OkHttpHostClient
import com.agy.compose.theme.LiquidGlassTheme
import com.agy.compose.theme.LocalGlassPalette
import com.agy.core.CoreRuntimeState
import com.agy.core.CoreServerService
import com.agy.core.PowerPrefs
import com.agy.host.HostModePrefs
import com.agy.host.HostRpcClient
import com.agy.i18n.AppLanguageManager
import com.agy.runtime.DeviceProfileCollector
import com.agy.theme.ThemeColors
import com.agy.theme.ThemeManager
import com.agy.update.AppUpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class AgyScreenTab { WORKBENCH, HOST_DASHBOARD, DEVICE_INSPECTOR, SETTINGS }

class AgyUiStateHolder(
    initialThemeMode: Int,
    initialLanguageMode: String,
    initialHostMode: Boolean
) {
    var themeMode by mutableIntStateOf(initialThemeMode)
    var languageMode by mutableStateOf(initialLanguageMode)
    var micGranted by mutableStateOf(false)
    var activeTab by mutableStateOf(if (initialHostMode) AgyScreenTab.HOST_DASHBOARD else AgyScreenTab.WORKBENCH)
    var splashVisible by mutableStateOf(!initialHostMode)
    var transientMessage by mutableStateOf<String?>(null)
    var fatalError by mutableStateOf<String?>(null)
    var webView by mutableStateOf<WebView?>(null)
    var chromeCollapsed by mutableStateOf(false)
}

interface AgyNativeCallbacks {
    fun onRetryCore()
    fun onExitHostMode()
    fun onEnterHostMode(hostname: String)
    fun onStopEngine()
    fun onThemeModeChanged(mode: Int)
    fun onLanguageModeChanged(mode: String)
    fun onRequestMicPermission()
    fun onOpenAppSystemSettings()
    fun onExportBackup()
    fun onRestoreBackup()
    fun onOpenOfficialApp()
}

object AgyComposeHost {
    @JvmStatic
    fun createRootView(
        context: Context,
        state: AgyUiStateHolder,
        themeManager: ThemeManager,
        callbacks: AgyNativeCallbacks
    ): ComposeView {
        return ComposeView(context).apply {
            setContent {
                LiquidGlassTheme(themeMode = state.themeMode) {
                    AgyRootScreen(
                        state = state,
                        themeManager = themeManager,
                        callbacks = callbacks
                    )
                }
            }
        }
    }
}

private fun isIndonesian(ctx: Context, mode: String): Boolean {
    return if (mode == "id") true
    else if (mode == "en") false
    else AppLanguageManager.resolveLanguage(ctx) == "id"
}

private fun tr(id: Boolean, idText: String, enText: String): String = if (id) idText else enText

@Composable
fun AgyRootScreen(
    state: AgyUiStateHolder,
    themeManager: ThemeManager,
    callbacks: AgyNativeCallbacks
) {
    val ctx = LocalContext.current
    val glass = LocalGlassPalette.current
    val isId = remember(state.languageMode) { isIndonesian(ctx, state.languageMode) }

    var coreReady by remember { mutableStateOf(CoreRuntimeState.serverUrl != null) }
    var adbConnected by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            coreReady = CoreRuntimeState.serverUrl != null
            val stJson = withContext(Dispatchers.IO) {
                runCatching { JSONObject(AdbPairingManager.getInstance(ctx).statusJson) }.getOrNull()
            }
            adbConnected = !stJson?.optString("connectedDevice", "").isNullOrBlank()
            delay(2500)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(glass.canvas)
            .windowInsetsPadding(WindowInsets.displayCutout)
    ) {
        val isWide = maxWidth >= 600.dp
        val isTabletLandscape = maxWidth >= 840.dp
        val wv = state.webView
        val isWorkbench = wv != null && state.activeTab == AgyScreenTab.WORKBENCH
        val showChrome = !isWorkbench || !state.chromeCollapsed

        val selectTab: (AgyScreenTab) -> Unit = { tab ->
            if (tab == AgyScreenTab.WORKBENCH && wv == null) {
                callbacks.onExitHostMode()
            } else {
                state.activeTab = tab
                if (tab != AgyScreenTab.WORKBENCH) {
                    state.chromeCollapsed = false
                }
            }
        }

        val viewportContent: @Composable (Modifier) -> Unit = { mod ->
            Box(modifier = mod) {
                // Keep WebView mounted underneath so active chat streams & live voice never disconnect.
                // Mark INVISIBLE when viewing native tabs so hidden WebView cannot intercept taps or steal focus.
                if (wv != null) {
                    AndroidView(
                        factory = {
                            (wv.parent as? android.view.ViewGroup)?.removeView(wv)
                            wv
                        },
                        update = { view ->
                            val targetVis = if (isWorkbench) View.VISIBLE else View.INVISIBLE
                            if (view.visibility != targetVis) {
                                view.visibility = targetVis
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Collapsed Focus-Mode micro handle: parked at TopCenter (phone) or CenterStart (wide)
                // so it NEVER overlaps Workbench left menu or right action/3-dots buttons.
                if (isWorkbench && state.chromeCollapsed) {
                    if (isWide) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 4.dp)
                                .clip(RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp, topStart = 6.dp, bottomStart = 6.dp))
                                .background(glass.glassSurfaceElevated)
                                .border(0.75.dp, glass.glassBorder, RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp, topStart = 6.dp, bottomStart = 6.dp))
                                .clickable { state.chromeCollapsed = false }
                                .padding(vertical = 12.dp, horizontal = 3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = tr(isId, "Tampilkan bilah navigasi", "Show navigation rail"),
                                tint = glass.accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 2.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(glass.glassSurfaceElevated)
                                .border(0.75.dp, glass.glassBorder, RoundedCornerShape(999.dp))
                                .clickable { state.chromeCollapsed = false }
                                .padding(horizontal = 12.dp, vertical = 2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                LiquidGlassStatusDot(
                                    color = when {
                                        adbConnected -> glass.success
                                        coreReady -> glass.accent
                                        else -> glass.warning
                                    },
                                    size = 6.dp
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = tr(isId, "Tampilkan bilah atas", "Show top bar"),
                                    tint = glass.secondaryText,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                // Native 100% Jetpack Compose Screens with click shield
                if (!isWorkbench) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(glass.canvas)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                    ) {
                        NativeScreenContent(
                            activeTab = state.activeTab,
                            twoColumn = isTabletLandscape,
                            isId = isId,
                            state = state,
                            themeManager = themeManager,
                            callbacks = callbacks
                        )
                    }
                }

                // Native Liquid Glass Splash & Fatal Error Overlay
                AnimatedVisibility(
                    visible = state.activeTab == AgyScreenTab.WORKBENCH &&
                        (state.splashVisible || state.fatalError != null || state.transientMessage != null),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    LiquidGlassSplashOverlay(
                        isId = isId,
                        transientMessage = state.transientMessage,
                        fatalError = state.fatalError,
                        onRetry = callbacks::onRetryCore,
                        onOpenControlCenter = { selectTab(AgyScreenTab.SETTINGS) }
                    )
                }
            }
        }

        if (isWide) {
            // Phone Landscape & Tablet Landscape: Adaptive Left Liquid Glass Rail + Main Viewport
            Row(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(
                    visible = showChrome,
                    enter = expandHorizontally() + fadeIn(),
                    exit = shrinkHorizontally() + fadeOut()
                ) {
                    NativeNavigationRail(
                        activeTab = state.activeTab,
                        hasWorkbench = wv != null,
                        coreReady = coreReady,
                        adbConnected = adbConnected,
                        canCollapse = isWorkbench,
                        isId = isId,
                        onSelect = selectTab,
                        onCollapse = { state.chromeCollapsed = true }
                    )
                }
                viewportContent(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            // Phone Portrait: Zero-Overlap Slim Apple HIG Liquid Glass Top Bar + Main Viewport
            Column(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(
                    visible = showChrome,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    NativeTopGlassBar(
                        activeTab = state.activeTab,
                        hasWorkbench = wv != null,
                        coreReady = coreReady,
                        adbConnected = adbConnected,
                        canCollapse = isWorkbench,
                        isId = isId,
                        onSelect = selectTab,
                        onCollapse = { state.chromeCollapsed = true }
                    )
                }
                viewportContent(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun NativeTopGlassBar(
    activeTab: AgyScreenTab,
    hasWorkbench: Boolean,
    coreReady: Boolean,
    adbConnected: Boolean,
    canCollapse: Boolean,
    isId: Boolean,
    onSelect: (AgyScreenTab) -> Unit,
    onCollapse: () -> Unit
) {
    val glass = LocalGlassPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(glass.glassSurfaceElevated)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidGlassBrandIcon(size = 26.dp)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "Antigravity",
                        style = MaterialTheme.typography.titleMedium,
                        color = glass.primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    LiquidGlassStatusDot(
                        color = when {
                            adbConnected -> glass.success
                            coreReady -> glass.accent
                            else -> glass.warning
                        },
                        pulsing = !coreReady,
                        size = 7.dp
                    )
                }
            }

            // Crisp circular Apple HIG Liquid Glass Tab Switcher (zero overlap)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (glass.isDark) Color(0xFF141418) else Color(0x12000000))
                    .border(0.75.dp, glass.glassBorder, RoundedCornerShape(999.dp))
                    .padding(horizontal = 3.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                TopBarTabIcon(
                    icon = Icons.Rounded.Code,
                    contentDescription = if (hasWorkbench) "Chat" else "Full UI",
                    selected = activeTab == AgyScreenTab.WORKBENCH,
                    onClick = { onSelect(AgyScreenTab.WORKBENCH) }
                )
                TopBarTabIcon(
                    icon = Icons.Rounded.Router,
                    contentDescription = "Host",
                    selected = activeTab == AgyScreenTab.HOST_DASHBOARD,
                    onClick = { onSelect(AgyScreenTab.HOST_DASHBOARD) }
                )
                TopBarTabIcon(
                    icon = Icons.Rounded.Memory,
                    contentDescription = tr(isId, "Perangkat", "Device"),
                    selected = activeTab == AgyScreenTab.DEVICE_INSPECTOR,
                    onClick = { onSelect(AgyScreenTab.DEVICE_INSPECTOR) }
                )
                TopBarTabIcon(
                    icon = Icons.Rounded.Settings,
                    contentDescription = tr(isId, "Pengaturan", "Settings"),
                    selected = activeTab == AgyScreenTab.SETTINGS,
                    onClick = { onSelect(AgyScreenTab.SETTINGS) }
                )
            }

            if (canCollapse) {
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (glass.isDark) Color(0x1FFFFFFF) else Color(0x10000000))
                        .clickable(onClick = onCollapse),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = tr(isId, "Mode layar penuh", "Focus mode"),
                        tint = glass.secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = glass.divider)
    }
}

@Composable
private fun TopBarTabIcon(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val glass = LocalGlassPalette.current
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(if (selected) glass.accent.copy(alpha = 0.20f) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (selected) glass.accent else glass.secondaryText,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun NativeScreenContent(
    activeTab: AgyScreenTab,
    twoColumn: Boolean,
    isId: Boolean,
    state: AgyUiStateHolder,
    themeManager: ThemeManager,
    callbacks: AgyNativeCallbacks
) {
    when (activeTab) {
        AgyScreenTab.HOST_DASHBOARD -> HostDashboardComposeScreen(
            twoColumn = twoColumn,
            isId = isId,
            callbacks = callbacks
        )
        AgyScreenTab.DEVICE_INSPECTOR -> DeviceInspectorComposeScreen(
            twoColumn = twoColumn,
            isId = isId
        )
        AgyScreenTab.SETTINGS, AgyScreenTab.WORKBENCH -> SettingsControlCenterScreen(
            twoColumn = twoColumn,
            isId = isId,
            state = state,
            themeManager = themeManager,
            callbacks = callbacks
        )
    }
}

@Composable
private fun NativeNavigationRail(
    activeTab: AgyScreenTab,
    hasWorkbench: Boolean,
    coreReady: Boolean,
    adbConnected: Boolean,
    canCollapse: Boolean,
    isId: Boolean,
    onSelect: (AgyScreenTab) -> Unit,
    onCollapse: () -> Unit
) {
    val glass = LocalGlassPalette.current
    Column(
        modifier = Modifier
            .width(82.dp)
            .fillMaxHeight()
            .padding(vertical = 10.dp, horizontal = 8.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(glass.glassSurface)
            .border(0.75.dp, glass.glassBorder, RoundedCornerShape(24.dp))
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LiquidGlassBrandIcon(size = 36.dp)
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidGlassStatusDot(if (coreReady) glass.accent else glass.warning, pulsing = !coreReady, size = 6.dp)
            LiquidGlassStatusDot(if (adbConnected) glass.success else glass.divider, size = 6.dp)
        }
        Spacer(Modifier.height(4.dp))
        NavRailItem(Icons.Rounded.Code, if (hasWorkbench) "Chat" else "Full UI", activeTab == AgyScreenTab.WORKBENCH) {
            onSelect(AgyScreenTab.WORKBENCH)
        }
        NavRailItem(Icons.Rounded.Router, "Host", activeTab == AgyScreenTab.HOST_DASHBOARD) {
            onSelect(AgyScreenTab.HOST_DASHBOARD)
        }
        NavRailItem(Icons.Rounded.Memory, tr(isId, "Device", "Device"), activeTab == AgyScreenTab.DEVICE_INSPECTOR) {
            onSelect(AgyScreenTab.DEVICE_INSPECTOR)
        }
        NavRailItem(Icons.Rounded.Settings, tr(isId, "Kontrol", "Control"), activeTab == AgyScreenTab.SETTINGS) {
            onSelect(AgyScreenTab.SETTINGS)
        }
        if (canCollapse) {
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (glass.isDark) Color(0x1FFFFFFF) else Color(0x10000000))
                    .clickable(onClick = onCollapse),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = tr(isId, "Sembunyikan bilah", "Hide rail"),
                    tint = glass.secondaryText,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun NavRailItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val glass = LocalGlassPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 5.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) glass.accent.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = if (selected) glass.accent else glass.secondaryText, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) glass.accent else glass.secondaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LiquidGlassSplashOverlay(
    isId: Boolean,
    transientMessage: String?,
    fatalError: String?,
    onRetry: () -> Unit,
    onOpenControlCenter: () -> Unit
) {
    val glass = LocalGlassPalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(glass.canvas)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            ),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassCard(
            modifier = Modifier
                .padding(24.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp)),
            elevated = true,
            contentPadding = PaddingValues(24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiquidGlassBrandIcon(size = 48.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Antigravity", style = MaterialTheme.typography.titleLarge, color = glass.primaryText)
                    Text("v${BuildConfig.CORE_VERSION} · Full Native Compose", style = MaterialTheme.typography.labelMedium, color = glass.secondaryText)
                }
            }
            Spacer(Modifier.height(20.dp))
            when {
                fatalError != null -> {
                    Text(tr(isId, "Core gagal dimulai", "Core failed to start"), style = MaterialTheme.typography.titleMedium, color = glass.danger)
                    Spacer(Modifier.height(6.dp))
                    Text(fatalError, style = MaterialTheme.typography.bodyMedium, color = glass.secondaryText)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LiquidGlassPillButton(tr(isId, "Coba Lagi", "Retry"), onRetry, icon = Icons.Rounded.Refresh, style = GlassButtonStyle.Primary)
                        LiquidGlassPillButton(tr(isId, "Kontrol", "Control Center"), onOpenControlCenter, icon = Icons.Rounded.Settings)
                    }
                }
                transientMessage != null -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LiquidGlassStatusDot(glass.warning, pulsing = true)
                        Spacer(Modifier.width(10.dp))
                        Text(transientMessage, style = MaterialTheme.typography.bodyMedium, color = glass.primaryText)
                    }
                }
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LiquidGlassStatusDot(glass.accent, pulsing = true)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            tr(isId, "Menyiapkan core engine & antarmuka…", "Preparing core engine & interface…"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = glass.secondaryText
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)),
                        color = glass.accent,
                        trackColor = glass.divider
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HostDashboardComposeScreen(
    twoColumn: Boolean,
    isId: Boolean,
    callbacks: AgyNativeCallbacks
) {
    val ctx = LocalContext.current
    val glass = LocalGlassPalette.current
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf<HostRpcClient.HostSnapshot?>(null) }
    var pairing by remember { mutableStateOf<HostRpcClient.PairingSnapshot?>(null) }
    var hostnameInput by remember { mutableStateOf(HostModePrefs.getRemoteControlHostname(ctx)) }
    var rpcReachable by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            snapshot = OkHttpHostClient.queryHostSnapshot(ctx)
            rpcReachable = OkHttpHostClient.pingCoreRpc()
            delay(2500)
        }
    }

    val statusCard: @Composable () -> Unit = {
        val snap = snapshot
        val ready = snap?.coreReady == true
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiquidGlassStatusDot(
                    color = when {
                        snap?.coreError != null -> glass.danger
                        ready && snap?.webRtcActive == true -> glass.success
                        ready -> glass.accent
                        else -> glass.warning
                    },
                    pulsing = !ready || snap?.webRtcActive == true
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Companion Host Mode", style = MaterialTheme.typography.titleMedium, color = glass.primaryText)
                    Text(
                        text = when {
                            snap == null -> tr(isId, "Memeriksa status engine…", "Checking engine status…")
                            snap.webRtcActive -> tr(isId, "WebRTC Direct Aktif · RAM ${snap.engineRssMb} MB", "WebRTC Direct Active · RAM ${snap.engineRssMb} MB")
                            snap.tunnelConnected -> tr(isId, "Tunnel Terhubung · RAM ${snap.engineRssMb} MB", "Tunnel Connected · RAM ${snap.engineRssMb} MB")
                            ready -> tr(isId, "Core Siap (OkHttp RPC ${if (rpcReachable) "OK" else "…"}) · RAM ${snap.engineRssMb} MB", "Core Ready (OkHttp RPC ${if (rpcReachable) "OK" else "…"}) · RAM ${snap.engineRssMb} MB")
                            else -> tr(isId, "Menyalakan language_server…", "Starting language_server…")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = glass.secondaryText
                    )
                }
            }
            if (!snap?.accountEmail.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = glass.divider)
                Spacer(Modifier.height(10.dp))
                Text(
                    "${tr(isId, "Akun", "Account")}: ${snap?.accountEmail} (${snap?.accountPlan?.ifBlank { "Standard" }})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.primaryText
                )
            }
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidGlassPillButton(tr(isId, "Buka Full UI", "Open Full UI"), callbacks::onExitHostMode, icon = Icons.Rounded.Code, style = GlassButtonStyle.Primary)
                LiquidGlassPillButton("Stop Core", callbacks::onStopEngine, icon = Icons.Rounded.PowerSettingsNew, style = GlassButtonStyle.Destructive)
            }
        }
    }

    val pairingCard: @Composable () -> Unit = {
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(tr(isId, "Pairing & Remote Host", "Pairing & Remote Host"), style = MaterialTheme.typography.titleMedium, color = glass.primaryText)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = hostnameInput,
                onValueChange = { hostnameInput = it },
                label = { Text(tr(isId, "Nama Host", "Host Name")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidGlassPillButton(
                    text = tr(isId, "Aktifkan Host", "Enable Host"),
                    onClick = { callbacks.onEnterHostMode(hostnameInput.trim()) },
                    icon = Icons.Rounded.Router,
                    style = GlassButtonStyle.Primary
                )
                LiquidGlassPillButton(
                    text = tr(isId, "Kode Pairing", "Pairing Code"),
                    onClick = {
                        scope.launch {
                            pairing = OkHttpHostClient.generatePairingCode()
                        }
                    },
                    icon = Icons.Rounded.PhonelinkSetup
                )
            }
            val p = pairing
            if (p != null) {
                Spacer(Modifier.height(12.dp))
                val msg = when {
                    p.pairingCode.isNotBlank() -> "${tr(isId, "Kode Pairing", "Pairing Code")}: ${p.pairingCode}"
                    p.error.isNotBlank() -> "${tr(isId, "Gagal", "Failed")}: ${p.error}"
                    else -> tr(isId, "Host siap tanpa kode pairing.", "Host ready without pairing code.")
                }
                Text(msg, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, color = glass.accent)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Companion Host", style = MaterialTheme.typography.headlineSmall, color = glass.primaryText)
        if (twoColumn) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.weight(1f)) { statusCard() }
                Box(Modifier.weight(1f)) { pairingCard() }
            }
        } else {
            statusCard()
            pairingCard()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviceInspectorComposeScreen(twoColumn: Boolean, isId: Boolean) {
    val ctx = LocalContext.current
    val glass = LocalGlassPalette.current
    var profile by remember { mutableStateOf(DeviceProfileCollector.collect(ctx)) }

    val device = profile.optJSONObject("device") ?: JSONObject()
    val os = profile.optJSONObject("os") ?: JSONObject()
    val cpu = profile.optJSONObject("cpu") ?: JSONObject()
    val mem = profile.optJSONObject("memory") ?: JSONObject()
    val storage = profile.optJSONObject("storage") ?: JSONObject()
    val display = profile.optJSONObject("display") ?: JSONObject()
    val power = profile.optJSONObject("power") ?: JSONObject()
    val net = profile.optJSONObject("network") ?: JSONObject()
    val env = profile.optJSONObject("environment") ?: JSONObject()
    val tools = env.optJSONObject("tools") ?: JSONObject()

    val hwCard: @Composable () -> Unit = {
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            LiquidGlassSectionHeader(tr(isId, "Hardware & Kernel", "Hardware & Kernel"))
            Spacer(Modifier.height(6.dp))
            SpecRow(tr(isId, "Perangkat", "Device"), "${device.optString("brand")} ${device.optString("model")} (${device.optString("device")})")
            SpecRow("SoC / Board", "${device.optString("socModel").ifBlank { device.optString("platform") }} · ${device.optString("hardware")}")
            SpecRow("OS / ROM", "Android ${os.optString("androidRelease")} (SDK ${os.optInt("sdkInt")}) · ${os.optString("romHint")}")
            SpecRow("Kernel", os.optString("kernelRelease"))
            SpecRow("Page / SELinux", "${os.optLong("pageSizeBytes", 4096) / 1024} KB · ${os.optString("selinux")}")
            SpecRow("CPU", "${cpu.optInt("cores")} cores · ${cpu.optString("arch")} · LSE=${cpu.optBoolean("hasLseAtomics")} · ${cpu.optInt("maxFreqMhz")} MHz")
            SpecRow(tr(isId, "Layar", "Display"), "${display.optInt("widthPx")}×${display.optInt("heightPx")} · ${display.optInt("densityDpi")} dpi · ${display.optDouble("refreshRateHz")} Hz")
        }
    }

    val memNetCard: @Composable () -> Unit = {
        val totalRam = mem.optLong("totalMb", 1).coerceAtLeast(1)
        val availRam = mem.optLong("availMb", 0)
        val usedRamFrac = ((totalRam - availRam).toFloat() / totalRam.toFloat()).coerceIn(0f, 1f)
        val totalDisk = storage.optLong("dataTotalMb", 1).coerceAtLeast(1)
        val freeDisk = storage.optLong("dataFreeMb", 0)
        val usedDiskFrac = ((totalDisk - freeDisk).toFloat() / totalDisk.toFloat()).coerceIn(0f, 1f)

        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            LiquidGlassSectionHeader(tr(isId, "Memori, Storage & Daya", "Memory, Storage & Power"))
            Spacer(Modifier.height(8.dp))
            Text("RAM: ${totalRam - availRam} / $totalRam MB (GOMEMLIMIT ${mem.optString("recommendedGoMemLimit")})", style = MaterialTheme.typography.bodyMedium, color = glass.primaryText)
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(progress = { usedRamFrac }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)), color = glass.accent, trackColor = glass.divider)
            Spacer(Modifier.height(10.dp))
            Text("Storage: ${freeDisk / 1024} GB ${tr(isId, "bebas", "free")} / ${totalDisk / 1024} GB", style = MaterialTheme.typography.bodyMedium, color = glass.primaryText)
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(progress = { usedDiskFrac }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)), color = glass.success, trackColor = glass.divider)
            Spacer(Modifier.height(10.dp))
            SpecRow(tr(isId, "Baterai", "Battery"), "${power.optInt("batteryPct")}% · ${power.optDouble("batteryTempC")}°C · DozeExempt=${power.optBoolean("ignoringBatteryOptimizations")}")
            SpecRow(tr(isId, "Jaringan", "Network"), "${net.optString("transport")} · Connected=${net.optBoolean("connected")}")
            SpecRow("Built-in ADB", if (env.optBoolean("adbConnected")) "${tr(isId, "Terhubung", "Connected")} (${env.optString("adbTarget")})" else tr(isId, "Belum terhubung", "Not connected"))
        }
    }

    val toolsCard: @Composable () -> Unit = {
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            LiquidGlassSectionHeader(tr(isId, "Toolchain & CLI Terdeteksi", "Detected Toolchain & CLIs"))
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val keys = tools.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val ok = tools.optBoolean(k, false)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (ok) glass.success.copy(alpha = 0.16f) else glass.divider)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = if (ok) "✓ $k" else "× $k",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (ok) glass.success else glass.secondaryText
                        )
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Device Inspector", style = MaterialTheme.typography.headlineSmall, color = glass.primaryText, modifier = Modifier.weight(1f))
            LiquidGlassPillButton(
                text = "Refresh",
                icon = Icons.Rounded.Refresh,
                onClick = {
                    DeviceProfileCollector.writeSnapshotAsync(ctx)
                    profile = DeviceProfileCollector.collect(ctx)
                }
            )
        }
        if (twoColumn) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) { hwCard() }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    memNetCard()
                    toolsCard()
                }
            }
        } else {
            hwCard()
            memNetCard()
            toolsCard()
        }
    }
}

@Composable
private fun SpecRow(label: String, value: String) {
    val glass = LocalGlassPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = glass.secondaryText)
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = glass.primaryText)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsControlCenterScreen(
    twoColumn: Boolean,
    isId: Boolean,
    state: AgyUiStateHolder,
    themeManager: ThemeManager,
    callbacks: AgyNativeCallbacks
) {
    val ctx = LocalContext.current
    val glass = LocalGlassPalette.current
    val scope = rememberCoroutineScope()

    var keepAwake by remember { mutableStateOf(PowerPrefs.isKeepAwakeAlways(ctx)) }
    var stopOnSwipe by remember { mutableStateOf(PowerPrefs.isStopOnSwipe(ctx)) }
    var adbStatus by remember { mutableStateOf(JSONObject(AdbPairingManager.getInstance(ctx).statusJson)) }
    var backupState by remember { mutableStateOf(JSONObject(BackupManager.getInstance(ctx).stateJson)) }
    var pairingCodeInput by remember { mutableStateOf("") }
    var adbTestOutput by remember { mutableStateOf<String?>(null) }
    var latestRelease by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            adbStatus = withContext(Dispatchers.IO) {
                runCatching { JSONObject(AdbPairingManager.getInstance(ctx).statusJson) }.getOrDefault(JSONObject())
            }
            backupState = runCatching { JSONObject(BackupManager.getInstance(ctx).stateJson) }.getOrDefault(JSONObject())
            delay(2000)
        }
    }

    val appearanceCard: @Composable () -> Unit = {
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            LiquidGlassSectionHeader(tr(isId, "Tampilan Apple HIG / Liquid Glass", "Apple HIG / Liquid Glass Appearance"))
            Spacer(Modifier.height(10.dp))
            val selectedIdx = when (state.themeMode) {
                ThemeColors.MODE_LIGHT -> 1
                ThemeColors.MODE_DARK -> 2
                else -> 0
            }
            LiquidGlassSegmentedControl(
                options = listOf(
                    tr(isId, "Sistem", "System"),
                    tr(isId, "Terang", "Light"),
                    tr(isId, "OLED Gelap", "OLED Dark")
                ),
                selectedIndex = selectedIdx,
                onSelect = { idx ->
                    val mode = when (idx) {
                        1 -> ThemeColors.MODE_LIGHT
                        2 -> ThemeColors.MODE_DARK
                        else -> ThemeColors.MODE_SYSTEM
                    }
                    state.themeMode = mode
                    val str = when (mode) {
                        ThemeColors.MODE_LIGHT -> "light"
                        ThemeColors.MODE_DARK -> "dark"
                        else -> "system"
                    }
                    themeManager.setThemeByUser(str)
                    callbacks.onThemeModeChanged(mode)
                }
            )
            Spacer(Modifier.height(14.dp))
            LiquidGlassSectionHeader(tr(isId, "Bahasa Aplikasi", "App Language"))
            Spacer(Modifier.height(8.dp))
            val langIdx = when (state.languageMode) {
                "id" -> 1
                "en" -> 2
                else -> 0
            }
            LiquidGlassSegmentedControl(
                options = listOf(tr(isId, "Otomatis", "Auto"), "Indonesia", "English"),
                selectedIndex = langIdx,
                onSelect = { idx ->
                    val code = when (idx) {
                        1 -> "id"
                        2 -> "en"
                        else -> "auto"
                    }
                    state.languageMode = code
                    callbacks.onLanguageModeChanged(code)
                }
            )
        }
    }

    val voiceCard: @Composable () -> Unit = {
        val micOk = state.micGranted
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            LiquidGlassSectionHeader(tr(isId, "Voice Recognition & Mikrofon", "Voice Recognition & Microphone"))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (micOk) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                    contentDescription = null,
                    tint = if (micOk) glass.success else glass.warning,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (micOk) {
                            tr(isId, "Izin Mikrofon Aktif (Voice Mode & Dikte Siap)", "Microphone Granted (Voice Mode & Dictation Ready)")
                        } else {
                            tr(isId, "Izin Mikrofon Belum Aktif", "Microphone Permission Needed")
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = glass.primaryText
                    )
                    Text(
                        text = tr(
                            isId,
                            "WebView desktopMic, audio_processor, dan Live Voice Relay aktif otomatis di kolom chat.",
                            "WebView desktopMic, audio_processor, and Live Voice Relay are wired directly in chat."
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = glass.secondaryText
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!micOk) {
                    LiquidGlassPillButton(
                        text = tr(isId, "Izinkan Mikrofon", "Grant Microphone"),
                        icon = Icons.Rounded.Mic,
                        style = GlassButtonStyle.Primary,
                        onClick = callbacks::onRequestMicPermission
                    )
                } else {
                    LiquidGlassPillButton(
                        text = tr(isId, "Buka Chat Voice", "Open Voice Chat"),
                        icon = Icons.Rounded.CheckCircle,
                        style = GlassButtonStyle.Primary,
                        onClick = {
                            if (state.webView == null) callbacks.onExitHostMode()
                            else state.activeTab = AgyScreenTab.WORKBENCH
                        }
                    )
                }
                LiquidGlassPillButton(
                    text = tr(isId, "Izin Android", "Android Permissions"),
                    icon = Icons.Rounded.Settings,
                    onClick = callbacks::onOpenAppSystemSettings
                )
            }
        }
    }

    val adbAndPowerCard: @Composable () -> Unit = {
        val connectedDev = adbStatus.optString("connectedDevice", "")
        val isDiscovering = adbStatus.optBoolean("discovering", false)
        val pHost = adbStatus.optString("pairingHost", "")
        val pPort = adbStatus.optInt("pairingPort", 0)
        val adbMsg = adbStatus.optString("lastMessage", tr(isId, "Siap untuk Wireless Debugging", "Ready for Wireless Debugging"))

        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            LiquidGlassSectionHeader(tr(isId, "Built-in Wireless ADB (Tanpa Shizuku)", "Built-in Wireless ADB (No Shizuku)"))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiquidGlassStatusDot(if (connectedDev.isNotEmpty()) glass.success else glass.warning, pulsing = isDiscovering)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (connectedDev.isNotEmpty()) "${tr(isId, "Terhubung", "Connected")}: $connectedDev" else adbMsg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.primaryText
                )
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidGlassPillButton(
                    text = tr(isId, "Pairing ADB", "Pair ADB"),
                    icon = Icons.Rounded.Usb,
                    style = GlassButtonStyle.Primary,
                    onClick = { AdbPairingManager.getInstance(ctx).startPairing() }
                )
                LiquidGlassPillButton(
                    text = tr(isId, "Sambung Ulang", "Reconnect"),
                    icon = Icons.Rounded.Refresh,
                    onClick = { AdbPairingManager.getInstance(ctx).connectKnown() }
                )
                if (connectedDev.isNotEmpty()) {
                    LiquidGlassPillButton(
                        text = tr(isId, "Tes ADB", "Test ADB"),
                        icon = Icons.Rounded.Terminal,
                        onClick = {
                            scope.launch {
                                adbTestOutput = tr(isId, "Menjalankan id…", "Running id…")
                                adbTestOutput = withContext(Dispatchers.IO) {
                                    AdbPairingManager.getInstance(ctx).execShell("id")
                                }
                            }
                        }
                    )
                }
                if (connectedDev.isNotEmpty() || isDiscovering) {
                    LiquidGlassPillButton(
                        text = "Stop",
                        style = GlassButtonStyle.Destructive,
                        onClick = {
                            adbTestOutput = null
                            AdbPairingManager.getInstance(ctx).stopPairing()
                        }
                    )
                }
            }

            if (isDiscovering && pPort > 0 && pHost.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "${tr(isId, "Layanan pairing terdeteksi", "Pairing service detected")}: $pHost:$pPort",
                    style = MaterialTheme.typography.labelMedium,
                    color = glass.accent
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = pairingCodeInput,
                        onValueChange = { pairingCodeInput = it.filter { ch -> ch.isDigit() }.take(6) },
                        label = { Text(tr(isId, "Kode 6 digit", "6-digit code")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    LiquidGlassPillButton(
                        text = tr(isId, "Kirim", "Pair"),
                        style = GlassButtonStyle.Primary,
                        enabled = pairingCodeInput.length == 6,
                        onClick = {
                            val code = pairingCodeInput
                            pairingCodeInput = ""
                            AdbPairingManager.getInstance(ctx).handlePairingCode(code)
                        }
                    )
                }
            }

            if (!adbTestOutput.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = adbTestOutput.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = if (adbTestOutput!!.startsWith("error:")) glass.danger else glass.success
                )
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = glass.divider)
            Spacer(Modifier.height(12.dp))
            LiquidGlassToggleRow(
                title = tr(isId, "Tetap Aktif di Latar", "Keep Awake in Background"),
                subtitle = tr(isId, "Jaga Core tetap hidup untuk notifikasi real-time", "Keep Core alive for instant notifications"),
                checked = keepAwake,
                onCheckedChange = {
                    keepAwake = it
                    PowerPrefs.save(ctx, keepAwake, stopOnSwipe, PowerPrefs.getIdleTimeoutMinutes(ctx))
                    CoreServerService.notifyPowerStateChanged()
                }
            )
            Spacer(Modifier.height(10.dp))
            LiquidGlassToggleRow(
                title = tr(isId, "Hentikan Saat Swipe", "Stop on Swipe Away"),
                subtitle = tr(isId, "Matikan engine otomatis saat aplikasi ditutup & idle", "Stop engine automatically when closed & idle"),
                checked = stopOnSwipe,
                onCheckedChange = {
                    stopOnSwipe = it
                    PowerPrefs.save(ctx, keepAwake, stopOnSwipe, PowerPrefs.getIdleTimeoutMinutes(ctx))
                    CoreServerService.notifyPowerStateChanged()
                }
            )
        }
    }

    val backupAndUpdateCard: @Composable () -> Unit = {
        val bkType = backupState.optString("type", "idle")
        val bkMsg = backupState.optString("message", "")
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            LiquidGlassSectionHeader(tr(isId, "Backup, Restore & Pembaruan", "Backup, Restore & Updates"))
            Spacer(Modifier.height(8.dp))
            Text("Antigravity Android v${BuildConfig.CORE_VERSION} (Full Native Compose)", style = MaterialTheme.typography.titleMedium, color = glass.primaryText)
            if (bkMsg.isNotBlank() && bkType != "idle") {
                Spacer(Modifier.height(4.dp))
                Text(bkMsg, style = MaterialTheme.typography.bodyMedium, color = if (bkType == "error") glass.danger else glass.accent)
            }
            if (latestRelease != null) {
                Spacer(Modifier.height(4.dp))
                Text("${tr(isId, "Rilis terbaru GitHub", "Latest GitHub release")}: $latestRelease", style = MaterialTheme.typography.bodyMedium, color = glass.accent)
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidGlassPillButton(
                    text = tr(isId, "Export Backup", "Export Backup"),
                    icon = Icons.Rounded.Backup,
                    onClick = callbacks::onExportBackup
                )
                LiquidGlassPillButton(
                    text = tr(isId, "Restore Backup", "Restore Backup"),
                    icon = Icons.Rounded.Restore,
                    onClick = callbacks::onRestoreBackup
                )
                LiquidGlassPillButton(
                    text = tr(isId, "Cek Update", "Check Update"),
                    icon = Icons.Rounded.SystemUpdate,
                    style = GlassButtonStyle.Primary,
                    onClick = {
                        AppUpdateManager.getInstance(ctx).checkForUpdates(true)
                        scope.launch {
                            val rel = OkHttpHostClient.fetchLatestRelease()
                            latestRelease = rel?.tagName ?: tr(isId, "Gagal memeriksa", "Check failed")
                        }
                    }
                )
                LiquidGlassPillButton(
                    text = tr(isId, "Kembali ke Chat", "Back to Chat"),
                    icon = Icons.Rounded.Code,
                    onClick = {
                        if (state.webView == null) callbacks.onExitHostMode()
                        else state.activeTab = AgyScreenTab.WORKBENCH
                    }
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiquidGlassBrandIcon(size = 38.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Control Center", style = MaterialTheme.typography.headlineSmall, color = glass.primaryText)
                Text("Kotlin · Jetpack Compose · Material 3 · OkHttp · Coil", style = MaterialTheme.typography.labelMedium, color = glass.secondaryText)
            }
        }
        if (twoColumn) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    appearanceCard()
                    voiceCard()
                    backupAndUpdateCard()
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    adbAndPowerCard()
                }
            }
        } else {
            appearanceCard()
            voiceCard()
            adbAndPowerCard()
            backupAndUpdateCard()
        }
    }
}
