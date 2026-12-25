package com.agy.compose.ui

import android.content.Context
import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.agy.BuildConfig
import com.agy.adb.AdbPairingManager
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
import com.agy.core.CoreServerService
import com.agy.core.PowerPrefs
import com.agy.host.HostModePrefs
import com.agy.host.HostRpcClient
import com.agy.i18n.AppLanguageManager
import com.agy.runtime.DeviceProfileCollector
import com.agy.theme.ThemeColors
import com.agy.theme.ThemeManager
import com.agy.update.AppUpdateManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

enum class AgyScreenTab { WORKBENCH, HOST_DASHBOARD, DEVICE_INSPECTOR, SETTINGS }

class AgyUiStateHolder(initialThemeMode: Int, initialHostMode: Boolean) {
    var themeMode by mutableIntStateOf(initialThemeMode)
    var activeTab by mutableStateOf(if (initialHostMode) AgyScreenTab.HOST_DASHBOARD else AgyScreenTab.WORKBENCH)
    var splashVisible by mutableStateOf(!initialHostMode)
    var transientMessage by mutableStateOf<String?>(null)
    var fatalError by mutableStateOf<String?>(null)
    var webView by mutableStateOf<WebView?>(null)
}

interface AgyNativeCallbacks {
    fun onRetryCore()
    fun onExitHostMode()
    fun onEnterHostMode(hostname: String)
    fun onStopEngine()
    fun onThemeModeChanged(mode: Int)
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

@Composable
fun AgyRootScreen(
    state: AgyUiStateHolder,
    themeManager: ThemeManager,
    callbacks: AgyNativeCallbacks
) {
    val glass = LocalGlassPalette.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(glass.canvas)
    ) {
        val isWide = maxWidth >= 600.dp
        val isTabletLandscape = maxWidth >= 840.dp

        // Keep WebView mounted underneath when present so workbench state & SSE stay live
        val wv = state.webView
        if (wv != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                AndroidView(
                    factory = {
                        (wv.parent as? android.view.ViewGroup)?.removeView(wv)
                        wv
                    },
                    modifier = Modifier.fillMaxSize()
                )
                if (state.activeTab == AgyScreenTab.WORKBENCH) {
                    // Compact floating Apple HIG Liquid Glass pill (top-end) to open Native Control Center
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 10.dp)
                            .clip(CircleShape)
                            .background(glass.glassSurfaceElevated)
                            .border(0.75.dp, glass.glassBorder, CircleShape)
                            .clickable { state.activeTab = AgyScreenTab.SETTINGS }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = "Native Control Center",
                                tint = glass.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "AGY",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = glass.primaryText
                            )
                        }
                    }
                }
            }
        }

        if (wv == null || state.activeTab != AgyScreenTab.WORKBENCH) {
            // Native 100% Jetpack Compose adaptive shell (Phone Portrait / Landscape / Tablet Landscape)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(glass.canvas)
            ) {
                if (isWide) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                    ) {
                        NativeNavigationRail(
                            activeTab = state.activeTab,
                            hasWorkbench = wv != null,
                            onSelect = { tab ->
                                if (tab == AgyScreenTab.WORKBENCH && wv == null) {
                                    callbacks.onExitHostMode()
                                } else {
                                    state.activeTab = tab
                                }
                            }
                        )
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            NativeScreenContent(
                                activeTab = state.activeTab,
                                twoColumn = isTabletLandscape,
                                state = state,
                                themeManager = themeManager,
                                callbacks = callbacks
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                    ) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            NativeScreenContent(
                                activeTab = state.activeTab,
                                twoColumn = false,
                                state = state,
                                themeManager = themeManager,
                                callbacks = callbacks
                            )
                        }
                        NativeBottomGlassDock(
                            activeTab = state.activeTab,
                            hasWorkbench = wv != null,
                            onSelect = { tab ->
                                if (tab == AgyScreenTab.WORKBENCH && wv == null) {
                                    callbacks.onExitHostMode()
                                } else {
                                    state.activeTab = tab
                                }
                            }
                        )
                    }
                }
            }
        }

        // Native Liquid Glass Splash & Fatal Error Overlay (zero extra WebView)
        AnimatedVisibility(
            visible = state.activeTab == AgyScreenTab.WORKBENCH &&
                (state.splashVisible || state.fatalError != null || state.transientMessage != null),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            LiquidGlassSplashOverlay(
                transientMessage = state.transientMessage,
                fatalError = state.fatalError,
                onRetry = callbacks::onRetryCore,
                onOpenControlCenter = { state.activeTab = AgyScreenTab.SETTINGS }
            )
        }
    }
}

@Composable
private fun NativeScreenContent(
    activeTab: AgyScreenTab,
    twoColumn: Boolean,
    state: AgyUiStateHolder,
    themeManager: ThemeManager,
    callbacks: AgyNativeCallbacks
) {
    when (activeTab) {
        AgyScreenTab.HOST_DASHBOARD -> HostDashboardComposeScreen(
            twoColumn = twoColumn,
            callbacks = callbacks
        )
        AgyScreenTab.DEVICE_INSPECTOR -> DeviceInspectorComposeScreen(
            twoColumn = twoColumn
        )
        AgyScreenTab.SETTINGS, AgyScreenTab.WORKBENCH -> SettingsControlCenterScreen(
            twoColumn = twoColumn,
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
    onSelect: (AgyScreenTab) -> Unit
) {
    val glass = LocalGlassPalette.current
    Column(
        modifier = Modifier
            .width(92.dp)
            .fillMaxHeight()
            .padding(vertical = 14.dp, horizontal = 10.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(glass.glassSurface)
            .border(0.75.dp, glass.glassBorder, RoundedCornerShape(26.dp))
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LiquidGlassBrandIcon(size = 40.dp)
        Spacer(Modifier.height(6.dp))
        NavRailItem(Icons.Rounded.Code, if (hasWorkbench) "Chat" else "Full UI", activeTab == AgyScreenTab.WORKBENCH) {
            onSelect(AgyScreenTab.WORKBENCH)
        }
        NavRailItem(Icons.Rounded.Router, "Host", activeTab == AgyScreenTab.HOST_DASHBOARD) {
            onSelect(AgyScreenTab.HOST_DASHBOARD)
        }
        NavRailItem(Icons.Rounded.Memory, "Device", activeTab == AgyScreenTab.DEVICE_INSPECTOR) {
            onSelect(AgyScreenTab.DEVICE_INSPECTOR)
        }
        NavRailItem(Icons.Rounded.Settings, "Setting", activeTab == AgyScreenTab.SETTINGS) {
            onSelect(AgyScreenTab.SETTINGS)
        }
    }
}

@Composable
private fun NavRailItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val glass = LocalGlassPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) glass.accent.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = if (selected) glass.accent else glass.secondaryText, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) glass.accent else glass.secondaryText)
    }
}

@Composable
private fun NativeBottomGlassDock(
    activeTab: AgyScreenTab,
    hasWorkbench: Boolean,
    onSelect: (AgyScreenTab) -> Unit
) {
    val glass = LocalGlassPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(glass.glassSurfaceElevated)
            .border(0.75.dp, glass.glassBorder, RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        DockItem(Icons.Rounded.Code, if (hasWorkbench) "Workbench" else "Full UI", activeTab == AgyScreenTab.WORKBENCH) {
            onSelect(AgyScreenTab.WORKBENCH)
        }
        DockItem(Icons.Rounded.Router, "Host", activeTab == AgyScreenTab.HOST_DASHBOARD) {
            onSelect(AgyScreenTab.HOST_DASHBOARD)
        }
        DockItem(Icons.Rounded.Memory, "Device", activeTab == AgyScreenTab.DEVICE_INSPECTOR) {
            onSelect(AgyScreenTab.DEVICE_INSPECTOR)
        }
        DockItem(Icons.Rounded.Settings, "Settings", activeTab == AgyScreenTab.SETTINGS) {
            onSelect(AgyScreenTab.SETTINGS)
        }
    }
}

@Composable
private fun DockItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val glass = LocalGlassPalette.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) glass.accent.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = if (selected) glass.accent else glass.secondaryText, modifier = Modifier.size(19.dp))
        if (selected) {
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = glass.accent)
        }
    }
}

@Composable
private fun LiquidGlassSplashOverlay(
    transientMessage: String?,
    fatalError: String?,
    onRetry: () -> Unit,
    onOpenControlCenter: () -> Unit
) {
    val glass = LocalGlassPalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(glass.canvas),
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
                    Text("Core gagal dimulai", style = MaterialTheme.typography.titleMedium, color = glass.danger)
                    Spacer(Modifier.height(6.dp))
                    Text(fatalError, style = MaterialTheme.typography.bodyMedium, color = glass.secondaryText)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LiquidGlassPillButton("Coba Lagi", onRetry, icon = Icons.Rounded.Refresh, style = GlassButtonStyle.Primary)
                        LiquidGlassPillButton("Control Center", onOpenControlCenter, icon = Icons.Rounded.Settings)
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
                        Text("Menyiapkan core engine & antarmuka…", style = MaterialTheme.typography.bodyMedium, color = glass.secondaryText)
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

@Composable
private fun HostDashboardComposeScreen(
    twoColumn: Boolean,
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
                            snap == null -> "Memeriksa status engine…"
                            snap.webRtcActive -> "WebRTC Direct Aktif · RAM ${snap.engineRssMb} MB"
                            snap.tunnelConnected -> "Tunnel Terhubung · RAM ${snap.engineRssMb} MB"
                            ready -> "Core Siap (OkHttp RPC ${if (rpcReachable) "OK" else "…"}) · RAM ${snap.engineRssMb} MB"
                            else -> "Menyalakan language_server…"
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
                Text("Akun: ${snap?.accountEmail} (${snap?.accountPlan?.ifBlank { "Standard" }})", style = MaterialTheme.typography.bodyMedium, color = glass.primaryText)
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidGlassPillButton("Buka Full UI", callbacks::onExitHostMode, icon = Icons.Rounded.Code, style = GlassButtonStyle.Primary, modifier = Modifier.weight(1f))
                LiquidGlassPillButton("Stop Core", callbacks::onStopEngine, icon = Icons.Rounded.PowerSettingsNew, style = GlassButtonStyle.Destructive)
            }
        }
    }

    val pairingCard: @Composable () -> Unit = {
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("Pairing & Remote Host", style = MaterialTheme.typography.titleMedium, color = glass.primaryText)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = hostnameInput,
                onValueChange = { hostnameInput = it },
                label = { Text("Nama Host") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidGlassPillButton(
                    text = "Aktifkan Host",
                    onClick = { callbacks.onEnterHostMode(hostnameInput.trim()) },
                    icon = Icons.Rounded.Router,
                    style = GlassButtonStyle.Primary
                )
                LiquidGlassPillButton(
                    text = "Kode Pairing",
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
                    p.pairingCode.isNotBlank() -> "Kode Pairing: ${p.pairingCode}"
                    p.error.isNotBlank() -> "Gagal: ${p.error}"
                    else -> "Host siap tanpa kode pairing."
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
private fun DeviceInspectorComposeScreen(twoColumn: Boolean) {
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
            LiquidGlassSectionHeader("Hardware & Kernel")
            Spacer(Modifier.height(6.dp))
            SpecRow("Perangkat", "${device.optString("brand")} ${device.optString("model")} (${device.optString("device")})")
            SpecRow("SoC / Board", "${device.optString("socModel").ifBlank { device.optString("platform") }} · ${device.optString("hardware")}")
            SpecRow("OS / ROM", "Android ${os.optString("androidRelease")} (SDK ${os.optInt("sdkInt")}) · ${os.optString("romHint")}")
            SpecRow("Kernel", os.optString("kernelRelease"))
            SpecRow("Page / SELinux", "${os.optLong("pageSizeBytes", 4096) / 1024} KB · ${os.optString("selinux")}")
            SpecRow("CPU", "${cpu.optInt("cores")} cores · ${cpu.optString("arch")} · LSE=${cpu.optBoolean("hasLseAtomics")} · ${cpu.optInt("maxFreqMhz")} MHz")
            SpecRow("Layar", "${display.optInt("widthPx")}×${display.optInt("heightPx")} · ${display.optInt("densityDpi")} dpi · ${display.optDouble("refreshRateHz")} Hz")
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
            LiquidGlassSectionHeader("Memori, Storage & Daya")
            Spacer(Modifier.height(8.dp))
            Text("RAM: ${totalRam - availRam} / $totalRam MB (GOMEMLIMIT ${mem.optString("recommendedGoMemLimit")})", style = MaterialTheme.typography.bodyMedium, color = glass.primaryText)
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(progress = { usedRamFrac }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)), color = glass.accent, trackColor = glass.divider)
            Spacer(Modifier.height(10.dp))
            Text("Storage: ${freeDisk / 1024} GB bebas / ${totalDisk / 1024} GB", style = MaterialTheme.typography.bodyMedium, color = glass.primaryText)
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(progress = { usedDiskFrac }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)), color = glass.success, trackColor = glass.divider)
            Spacer(Modifier.height(10.dp))
            SpecRow("Baterai", "${power.optInt("batteryPct")}% · ${power.optDouble("batteryTempC")}°C · DozeExempt=${power.optBoolean("ignoringBatteryOptimizations")}")
            SpecRow("Jaringan", "${net.optString("transport")} · Connected=${net.optBoolean("connected")}")
            SpecRow("Built-in ADB", if (env.optBoolean("adbConnected")) "Terhubung (${env.optString("adbTarget")})" else "Belum terhubung")
        }
    }

    val toolsCard: @Composable () -> Unit = {
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            LiquidGlassSectionHeader("Toolchain & CLI Terdeteksi")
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

@Composable
private fun SettingsControlCenterScreen(
    twoColumn: Boolean,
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
    var latestRelease by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            adbStatus = JSONObject(AdbPairingManager.getInstance(ctx).statusJson)
            delay(2000)
        }
    }

    val appearanceCard: @Composable () -> Unit = {
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            LiquidGlassSectionHeader("Tampilan Apple HIG / Liquid Glass")
            Spacer(Modifier.height(10.dp))
            val selectedIdx = when (state.themeMode) {
                ThemeColors.MODE_LIGHT -> 1
                ThemeColors.MODE_DARK -> 2
                else -> 0
            }
            LiquidGlassSegmentedControl(
                options = listOf("Sistem", "Terang", "OLED Gelap"),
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
            LiquidGlassSectionHeader("Bahasa Aplikasi")
            Spacer(Modifier.height(8.dp))
            val curLang = AppLanguageManager.getMode(ctx)
            val langIdx = when (curLang) {
                "id" -> 1
                "en" -> 2
                else -> 0
            }
            LiquidGlassSegmentedControl(
                options = listOf("Otomatis", "Indonesia", "English"),
                selectedIndex = langIdx,
                onSelect = { idx ->
                    val code = when (idx) {
                        1 -> "id"
                        2 -> "en"
                        else -> "auto"
                    }
                    AppLanguageManager.setMode(ctx, code)
                }
            )
        }
    }

    val adbAndPowerCard: @Composable () -> Unit = {
        val connectedDev = adbStatus.optString("connectedDevice", "")
        val adbMsg = adbStatus.optString("lastMessage", "Siap untuk Wireless Debugging")
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            LiquidGlassSectionHeader("Built-in Wireless ADB (Tanpa Shizuku)")
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiquidGlassStatusDot(if (connectedDev.isNotEmpty()) glass.success else glass.warning)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (connectedDev.isNotEmpty()) "Terhubung: $connectedDev" else adbMsg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.primaryText
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidGlassPillButton(
                    text = "Pairing ADB",
                    icon = Icons.Rounded.Usb,
                    style = GlassButtonStyle.Primary,
                    onClick = { AdbPairingManager.getInstance(ctx).startPairing() }
                )
                LiquidGlassPillButton(
                    text = "Sambung Ulang",
                    icon = Icons.Rounded.Refresh,
                    onClick = { AdbPairingManager.getInstance(ctx).connectKnown() }
                )
                if (connectedDev.isNotEmpty() || adbStatus.optBoolean("discovering", false)) {
                    LiquidGlassPillButton(
                        text = "Stop",
                        style = GlassButtonStyle.Destructive,
                        onClick = { AdbPairingManager.getInstance(ctx).stopPairing() }
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = glass.divider)
            Spacer(Modifier.height(12.dp))
            LiquidGlassToggleRow(
                title = "Tetap Aktif di Latar",
                subtitle = "Jaga Core tetap hidup untuk notifikasi real-time",
                checked = keepAwake,
                onCheckedChange = {
                    keepAwake = it
                    PowerPrefs.save(ctx, keepAwake, stopOnSwipe, PowerPrefs.getIdleTimeoutMinutes(ctx))
                    CoreServerService.notifyPowerStateChanged()
                }
            )
            Spacer(Modifier.height(10.dp))
            LiquidGlassToggleRow(
                title = "Hentikan Saat Swipe",
                subtitle = "Matikan engine otomatis saat aplikasi ditutup & idle",
                checked = stopOnSwipe,
                onCheckedChange = {
                    stopOnSwipe = it
                    PowerPrefs.save(ctx, keepAwake, stopOnSwipe, PowerPrefs.getIdleTimeoutMinutes(ctx))
                    CoreServerService.notifyPowerStateChanged()
                }
            )
        }
    }

    val updateCard: @Composable () -> Unit = {
        LiquidGlassCard(modifier = Modifier.fillMaxWidth()) {
            LiquidGlassSectionHeader("Versi & Pembaruan")
            Spacer(Modifier.height(8.dp))
            Text("Antigravity Android v${BuildConfig.CORE_VERSION} (Full Native Compose)", style = MaterialTheme.typography.titleMedium, color = glass.primaryText)
            if (latestRelease != null) {
                Spacer(Modifier.height(4.dp))
                Text("Rilis terbaru GitHub: $latestRelease", style = MaterialTheme.typography.bodyMedium, color = glass.accent)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidGlassPillButton(
                    text = "Cek Update (OkHttp)",
                    icon = Icons.Rounded.SystemUpdate,
                    style = GlassButtonStyle.Primary,
                    onClick = {
                        AppUpdateManager.getInstance(ctx).checkForUpdates(true)
                        scope.launch {
                            val rel = OkHttpHostClient.fetchLatestRelease()
                            latestRelease = rel?.tagName ?: "Gagal memeriksa"
                        }
                    }
                )
                LiquidGlassPillButton(
                    text = "Kembali ke Chat",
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
                    updateCard()
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    adbAndPowerCard()
                }
            }
        } else {
            appearanceCard()
            adbAndPowerCard()
            updateCard()
        }
    }
}
