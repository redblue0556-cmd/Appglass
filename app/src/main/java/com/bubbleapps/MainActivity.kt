package com.bubbleapps

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bubbleapps.ui.theme.BubbleAppsTheme
import com.bubbleapps.ui.theme.CosmicNavy
import com.bubbleapps.ui.theme.CosmicNight
import com.bubbleapps.ui.theme.CyanGlow
import com.bubbleapps.ui.theme.GlassBorder
import com.bubbleapps.ui.theme.GlassSurface
import com.bubbleapps.ui.theme.LiquidDockTab
import com.bubbleapps.ui.theme.LiquidGlassButton
import com.bubbleapps.ui.theme.LiquidGlassCard
import com.bubbleapps.ui.theme.LiquidGlassDock
import com.bubbleapps.ui.theme.LiquidGlassPill
import com.bubbleapps.ui.theme.LiquidStarTouchHost
import com.bubbleapps.ui.theme.LocalStarBurst
import com.bubbleapps.ui.theme.MintGlow
import com.bubbleapps.ui.theme.TextPrimary
import com.bubbleapps.ui.theme.TextSecondary
import com.bubbleapps.ui.theme.VioletGlow
import com.bubbleapps.ui.theme.liquidGlassSurface
import com.bubbleapps.ui.theme.rememberLiquidPhase
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {

    data class AppItem(
        val label: String,
        val component: String,
        val pkg: String,
        val rawIcon: Drawable,
        val bitmap: ImageBitmap
    )

    data class MainUiState(
        val hasOverlay: Boolean = false,
        val hasNotifPerm: Boolean = false,
        val hasNotifListener: Boolean = false,
        val engineReady: Boolean = false,
        val engineStatus: String = "Belum aktif",
        val engineBusy: Boolean = false,
        val multiWindow: Boolean = false,
        val launcherOn: Boolean = false,
        val notifCards: Boolean = false,
        val hidePopup: Boolean = false,
        val query: String = "",
        val apps: List<AppItem> = emptyList(),
        val recentComponents: List<String> = emptyList(),
        val loadingApps: Boolean = true
    )

    private val uiState = MutableStateFlow(MainUiState())
    private var adbSetup: AdbSetup? = null
    private var pendingComponent: String? = null
    private var pendingLabel: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        loadApps()
        refreshStatus()

        setContent {
            BubbleAppsTheme {
                val state by uiState.collectAsStateWithLifecycle()
                MainScreen(
                    state = state,
                    onRequestOverlay = { requestOverlayPermission() },
                    onRequestNotif = { requestNotificationSetup() },
                    onStartEngine = { startEngine() },
                    onToggleMulti = { checked ->
                        BubbleService.setMulti(this, checked)
                        uiState.value = uiState.value.copy(multiWindow = checked)
                    },
                    onToggleLauncher = { checked ->
                        if (checked && !Settings.canDrawOverlays(this)) {
                            requestOverlayPermission()
                        } else {
                            BubbleService.setLauncherOn(this, checked)
                            uiState.value = uiState.value.copy(launcherOn = checked)
                        }
                    },
                    onToggleCards = { checked ->
                        if (checked && !NotifListener.isEnabled(this)) {
                            openNotificationListenerSettings()
                        } else {
                            NotifListener.setCards(this, checked)
                            uiState.value = uiState.value.copy(notifCards = checked)
                        }
                    },
                    onToggleHidePopup = { checked ->
                        NotifListener.setHidePopup(this, checked)
                        uiState.value = uiState.value.copy(hidePopup = checked)
                    },
                    onOpenDevOptions = {
                        runCatching {
                            startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                        }.onFailure {
                            runCatching { startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }
                        }
                    },
                    onRestartEngine = { restartEngine() },
                    onCopyReport = { Report.copy(this) },
                    onQueryChange = { q -> uiState.value = uiState.value.copy(query = q) },
                    onAppTap = { item -> handleAppTap(item) },
                    onOpenAppFloating = { item -> openInFloatingWindow(item) },
                    onPinShortcut = { item -> Shortcuts.pin(this, item.component, item.label, item.rawIcon) },
                    onAppInfo = { item ->
                        runCatching {
                            startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.parse("package:${item.pkg}")
                                }
                            )
                        }
                    },
                    onPostSampleNotif = { NotifListener.postSample(this) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        val pComp = pendingComponent
        val pLabel = pendingLabel
        if (pComp != null && Settings.canDrawOverlays(this)) {
            pendingComponent = null
            pendingLabel = null
            BubbleService.open(this, pComp, pLabel ?: "Aplikasi")
            moveTaskToBack(true)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        adbSetup?.cancel()
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshStatus()
        if (requestCode == 1002 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startEngine()
        }
    }

    private fun refreshStatus() {
        val overlayOk = Settings.canDrawOverlays(this)
        val notifPermOk = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val notifListenerOk = NotifListener.isEnabled(this)
        val recents = getSharedPreferences("bubble", Context.MODE_PRIVATE)
            .getString("recent_apps", "")
            .orEmpty()
            .split('\n')
            .filter { it.isNotEmpty() }

        uiState.value = uiState.value.copy(
            hasOverlay = overlayOk,
            hasNotifPerm = notifPermOk,
            hasNotifListener = notifListenerOk,
            multiWindow = BubbleService.multi(this),
            launcherOn = BubbleService.launcherOn(this),
            notifCards = NotifListener.cardsOn(this),
            hidePopup = NotifListener.hidePopupOn(this),
            recentComponents = recents
        )

        thread(isDaemon = true, name = "bubble-check") {
            val token = Engine.token(this)
            val v = Engine.ping(token)
            val ready = v >= Engine.VERSION
            runOnUiThread {
                val cur = uiState.value
                uiState.value = cur.copy(
                    engineReady = ready,
                    engineStatus = if (ready) {
                        "Aktif"
                    } else if (cur.engineBusy) {
                        cur.engineStatus
                    } else {
                        "Belum aktif"
                    }
                )
                if (ready) {
                    val prefs = getSharedPreferences("bubble", Context.MODE_PRIVATE)
                    if (!prefs.getBoolean("engine_ok_once", false)) {
                        prefs.edit().putBoolean("engine_ok_once", true).apply()
                    }
                    BubbleService.restore(this)
                }
            }
        }
    }

    private fun loadApps() {
        thread(isDaemon = true, name = "bubble-apps-load") {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            val selfPkg = packageName
            val loaded = resolved
                .filter { it.activityInfo.packageName != selfPkg }
                .map { ri ->
                    val pkg = ri.activityInfo.packageName
                    val comp = "$pkg/${ri.activityInfo.name}"
                    val label = ri.loadLabel(pm).toString()
                    val icon = ri.loadIcon(pm)
                    AppItem(label, comp, pkg, icon, drawableToImageBitmap(icon))
                }
                .sortedBy { it.label.lowercase(Locale.ROOT) }
            runOnUiThread {
                uiState.value = uiState.value.copy(apps = loaded, loadingApps = false)
            }
        }
    }

    private fun requestOverlayPermission() {
        runCatching {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        }
    }

    private fun requestNotificationSetup() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            return
        }
        openNotificationListenerSettings()
    }

    private fun openNotificationListenerSettings() {
        val cn = ComponentName(this, NotifListener::class.java).flattenToString()
        if (Build.VERSION.SDK_INT >= 30) {
            val opened = runCatching {
                startActivity(
                    Intent("android.settings.NOTIFICATION_LISTENER_DETAIL_SETTINGS").apply {
                        putExtra("android.provider.extra.NOTIFICATION_LISTENER_COMPONENT_NAME", cn)
                    }
                )
                true
            }.getOrDefault(false)
            if (opened) return
        }
        runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
    }

    private fun startEngine() {
        if (uiState.value.engineBusy) return
        uiState.value = uiState.value.copy(
            engineBusy = true,
            engineStatus = "Menyambung ke debug nirkabel…"
        )
        adbSetup?.cancel()
        adbSetup = AdbSetup(
            activity = this,
            token = Engine.token(this),
            onStatus = { status ->
                uiState.value = uiState.value.copy(engineStatus = status)
            },
            onDone = { ok ->
                uiState.value = uiState.value.copy(
                    engineBusy = false,
                    engineReady = ok
                )
                if (ok) {
                    BubbleService.restore(this)
                }
            }
        ).also { it.start() }
    }

    private fun restartEngine() {
        Toast.makeText(this, "Memulai ulang mesin…", Toast.LENGTH_SHORT).show()
        thread(isDaemon = true, name = "bubble-restart") {
            Engine.quit(Engine.token(this))
            Thread.sleep(350)
            runOnUiThread { startEngine() }
        }
    }

    private fun handleAppTap(item: AppItem): Boolean {
        if (!Settings.canDrawOverlays(this)) {
            pendingComponent = item.component
            pendingLabel = item.label
            requestOverlayPermission()
            return false
        }
        val supportsSecondary = packageManager.hasSystemFeature("android.software.activities_on_secondary_displays")
        val prefs = getSharedPreferences("bubble", Context.MODE_PRIVATE)
        if (!supportsSecondary && !prefs.getBoolean("novd_ack", false)) {
            return true
        }
        openInFloatingWindow(item)
        return false
    }

    private fun openInFloatingWindow(item: AppItem) {
        if (!Settings.canDrawOverlays(this)) {
            pendingComponent = item.component
            pendingLabel = item.label
            requestOverlayPermission()
            return
        }
        BubbleService.open(this, item.component, item.label)
        moveTaskToBack(true)
    }

    private fun drawableToImageBitmap(d: Drawable): ImageBitmap {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        d.setBounds(0, 0, size, size)
        d.draw(canvas)
        return bmp.asImageBitmap()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun MainScreen(
    state: MainActivity.MainUiState,
    onRequestOverlay: () -> Unit,
    onRequestNotif: () -> Unit,
    onStartEngine: () -> Unit,
    onToggleMulti: (Boolean) -> Unit,
    onToggleLauncher: (Boolean) -> Unit,
    onToggleCards: (Boolean) -> Unit,
    onToggleHidePopup: (Boolean) -> Unit,
    onOpenDevOptions: () -> Unit,
    onRestartEngine: () -> Unit,
    onCopyReport: () -> Unit,
    onQueryChange: (String) -> Unit,
    onAppTap: (MainActivity.AppItem) -> Boolean,
    onOpenAppFloating: (MainActivity.AppItem) -> Unit,
    onPinShortcut: (MainActivity.AppItem) -> Unit,
    onAppInfo: (MainActivity.AppItem) -> Unit,
    onPostSampleNotif: () -> Unit
) {
    val context = LocalContext.current
    val starBurst = LocalStarBurst.current
    val phase = rememberLiquidPhase()

    var selectedTab by remember { mutableIntStateOf(0) }
    var noVdCandidate by remember { mutableStateOf<MainActivity.AppItem?>(null) }
    var actionTarget by remember { mutableStateOf<MainActivity.AppItem?>(null) }
    var showTouchGuideDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = selectedTab != 0) {
        selectedTab = 0
    }

    val filteredApps = remember(state.apps, state.query) {
        val q = state.query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) state.apps else state.apps.filter {
            it.label.lowercase(Locale.ROOT).contains(q)
        }
    }

    val recentApps = remember(state.apps, state.recentComponents) {
        if (state.recentComponents.isEmpty()) emptyList()
        else {
            val map = state.apps.associateBy { it.component }
            state.recentComponents.mapNotNull { map[it] }
        }
    }

    val needsSetup = !state.hasOverlay || !state.hasNotifPerm || !state.engineReady

    val dockTabs = remember {
        listOf(
            LiquidDockTab("apps", "Semua", Icons.Default.Apps),
            LiquidDockTab("quick", "Cepat", Icons.Default.AutoAwesome),
            LiquidDockTab("settings", "Setelan", Icons.Default.Tune)
        )
    }

    LiquidStarTouchHost {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isLandscape = maxWidth > maxHeight

            // Full-bleed responsive anime wallpaper (dedicated portrait & landscape crops)
            Crossfade(
                targetState = isLandscape,
                animationSpec = tween(durationMillis = 360),
                label = "wallpaper_orientation"
            ) { landscape ->
                Image(
                    painter = painterResource(
                        if (landscape) R.drawable.bg_anime_land else R.drawable.bg_anime_port
                    ),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = if (landscape) Alignment.Center else Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Whisper-light atmospheric edge wash so sky/character stay bright while text stays crisp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x4A060E24),
                            0.35f to Color(0x14060E24),
                            0.72f to Color(0x28060E24),
                            1f to Color(0x66040A1A)
                        )
                    )
            )

            // Main content area with safe-drawing insets
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 860.dp)
                        .align(Alignment.TopCenter)
                ) {
                    // Floating Liquid Glass Top Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiquidGlassPill(
                            phaseDeg = phase,
                            tintAlpha = 0.22f,
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Column {
                                    Text(
                                        text = stringResource(R.string.app_name),
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontWeight = FontWeight.Bold,
                                            shadow = Shadow(
                                                color = Color(0x66000000),
                                                offset = Offset(0f, 2f),
                                                blurRadius = 6f
                                            )
                                        ),
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = stringResource(R.string.app_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xE0E8F6FF),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        var btnCenter by remember { mutableStateOf(Offset.Zero) }
                        IconButton(
                            onClick = {
                                starBurst?.burstAt(btnCenter, dramatic = true)
                                selectedTab = if (selectedTab == 2) 0 else 2
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .onGloballyPositioned { c ->
                                    val p = c.positionInRoot()
                                    btnCenter = Offset(p.x + c.size.width / 2f, p.y + c.size.height / 2f)
                                }
                                .clip(CircleShape)
                                .liquidGlassSurface(
                                    cornerRadius = 999.dp,
                                    phaseDeg = phase,
                                    tintAlpha = 0.22f
                                )
                                .testTag("settings_toggle_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = stringResource(R.string.cd_settings),
                                tint = Color.White
                            )
                        }
                    }

                    // Tab body with fluid transition
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            fadeIn(tween(200)) togetherWith fadeOut(tween(160))
                        },
                        modifier = Modifier.weight(1f),
                        label = "tab_content"
                    ) { tab ->
                        when (tab) {
                            0 -> AppsGridTab(
                                state = state,
                                needsSetup = needsSetup,
                                filteredApps = filteredApps,
                                phase = phase,
                                isLandscape = isLandscape,
                                onRequestOverlay = onRequestOverlay,
                                onRequestNotif = onRequestNotif,
                                onStartEngine = onStartEngine,
                                onQueryChange = onQueryChange,
                                onTapApp = { app ->
                                    if (onAppTap(app)) {
                                        noVdCandidate = app
                                    }
                                },
                                onLongPressApp = { app -> actionTarget = app }
                            )

                            1 -> QuickFloatTab(
                                state = state,
                                recentApps = recentApps,
                                phase = phase,
                                onToggleLauncher = onToggleLauncher,
                                onToggleCards = onToggleCards,
                                onToggleMulti = onToggleMulti,
                                onPostSampleNotif = onPostSampleNotif,
                                onTapApp = { app ->
                                    if (onAppTap(app)) {
                                        noVdCandidate = app
                                    }
                                },
                                onLongPressApp = { app -> actionTarget = app }
                            )

                            else -> SettingsTab(
                                state = state,
                                phase = phase,
                                onRequestOverlay = onRequestOverlay,
                                onRequestNotif = onRequestNotif,
                                onStartEngine = onStartEngine,
                                onToggleMulti = onToggleMulti,
                                onToggleLauncher = onToggleLauncher,
                                onToggleCards = onToggleCards,
                                onToggleHidePopup = onToggleHidePopup,
                                onOpenDevOptions = onOpenDevOptions,
                                onRestartEngine = onRestartEngine,
                                onCopyReport = onCopyReport,
                                onPostSampleNotif = onPostSampleNotif
                            )
                        }
                    }
                }

                // Bottom Floating Liquid-Glass Capsule Dock (like the video)
                LiquidGlassDock(
                    tabs = dockTabs,
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                        .widthIn(max = 360.dp)
                        .fillMaxWidth()
                )
            }
        }

        // No Virtual Display confirmation dialog
        val cand = noVdCandidate
        if (cand != null) {
            AlertDialog(
                onDismissRequest = { noVdCandidate = null },
                containerColor = Color(0xE80C1736),
                titleContentColor = TextPrimary,
                textContentColor = TextSecondary,
                title = { Text(stringResource(R.string.dialog_novd_title)) },
                text = { Text(stringResource(R.string.dialog_novd_msg, cand.label)) },
                dismissButton = {
                    TextButton(onClick = { noVdCandidate = null }) {
                        Text(stringResource(R.string.dialog_cancel), color = TextSecondary)
                    }
                },
                confirmButton = {
                    LiquidGlassButton(
                        onClick = {
                            context.getSharedPreferences("bubble", Context.MODE_PRIVATE)
                                .edit()
                                .putBoolean("novd_ack", true)
                                .apply()
                            noVdCandidate = null
                            onOpenAppFloating(cand)
                        }
                    ) {
                        Text(
                            stringResource(R.string.dialog_try_anyway),
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            )
        }

        // App long-press options sheet
        val target = actionTarget
        if (target != null) {
            ModalBottomSheet(
                onDismissRequest = { actionTarget = null },
                containerColor = Color(0xEB0B1533),
                contentColor = TextPrimary
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                        .padding(bottom = 24.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            bitmap = target.bitmap,
                            contentDescription = target.label,
                            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = target.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    SheetActionRow(stringResource(R.string.menu_open_floating)) {
                        actionTarget = null
                        onOpenAppFloating(target)
                    }
                    SheetActionRow(stringResource(R.string.menu_create_shortcut)) {
                        actionTarget = null
                        onPinShortcut(target)
                    }
                    SheetActionRow(stringResource(R.string.menu_app_info)) {
                        actionTarget = null
                        onAppInfo(target)
                    }
                    SheetActionRow(stringResource(R.string.menu_touch_issue)) {
                        actionTarget = null
                        showTouchGuideDialog = true
                    }
                }
            }
        }

        if (showTouchGuideDialog) {
            AlertDialog(
                onDismissRequest = { showTouchGuideDialog = false },
                containerColor = Color(0xE80C1736),
                titleContentColor = TextPrimary,
                textContentColor = TextSecondary,
                title = { Text("Masalah: jendela tidak bisa disentuh") },
                text = { Text(Report.touchBlockedGuide()) },
                dismissButton = {
                    TextButton(onClick = { showTouchGuideDialog = false }) {
                        Text("Tutup", color = TextSecondary)
                    }
                },
                confirmButton = {
                    LiquidGlassButton(
                        onClick = {
                            showTouchGuideDialog = false
                            onOpenDevOptions()
                        }
                    ) {
                        Text(
                            stringResource(R.string.action_dev_options),
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun AppsGridTab(
    state: MainActivity.MainUiState,
    needsSetup: Boolean,
    filteredApps: List<MainActivity.AppItem>,
    phase: Float,
    isLandscape: Boolean,
    onRequestOverlay: () -> Unit,
    onRequestNotif: () -> Unit,
    onStartEngine: () -> Unit,
    onQueryChange: (String) -> Unit,
    onTapApp: (MainActivity.AppItem) -> Unit,
    onLongPressApp: (MainActivity.AppItem) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = if (isLandscape) 94.dp else 82.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (needsSetup) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                SetupChecklistCard(
                    state = state,
                    phase = phase,
                    onRequestOverlay = onRequestOverlay,
                    onRequestNotif = onRequestNotif,
                    onStartEngine = onStartEngine
                )
            }
        } else {
            item(span = { GridItemSpan(maxLineSpan) }) {
                LiquidGlassPill(
                    phaseDeg = phase,
                    tintAlpha = 0.22f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ready_banner")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MintGlow,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.ready_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Liquid glass search pill
        item(span = { GridItemSpan(maxLineSpan) }) {
            LiquidGlassPill(
                phaseDeg = phase,
                tintAlpha = 0.24f,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_search),
                        contentDescription = stringResource(R.string.cd_search),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (state.query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.search_apps_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xBBFFFFFF)
                            )
                        }
                        BasicTextField(
                            value = state.query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                            cursorBrush = SolidColor(CyanGlow),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("search_apps_input")
                        )
                    }
                    if (state.query.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryChange("") },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.cd_clear_search),
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        if (state.loadingApps) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = stringResource(R.string.loading_apps),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp)
                )
            }
        } else {
            items(filteredApps, key = { it.component }) { app ->
                LiquidAppIconTile(
                    app = app,
                    phase = phase,
                    onTap = { onTapApp(app) },
                    onLongPress = { onLongPressApp(app) }
                )
            }
        }
    }
}

@Composable
private fun QuickFloatTab(
    state: MainActivity.MainUiState,
    recentApps: List<MainActivity.AppItem>,
    phase: Float,
    onToggleLauncher: (Boolean) -> Unit,
    onToggleCards: (Boolean) -> Unit,
    onToggleMulti: (Boolean) -> Unit,
    onPostSampleNotif: () -> Unit,
    onTapApp: (MainActivity.AppItem) -> Unit,
    onLongPressApp: (MainActivity.AppItem) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            LiquidGlassCard(phaseDeg = phase, tintAlpha = 0.26f) {
                Text(
                    text = "Akses Cepat Mengambang",
                    style = MaterialTheme.typography.titleMedium,
                    color = CyanGlow
                )
                Spacer(Modifier.height(10.dp))
                SettingToggleRow(
                    label = stringResource(R.string.setting_launcher_bubble),
                    checked = state.launcherOn,
                    onCheckedChange = onToggleLauncher,
                    testTag = "switch_launcher_bubble"
                )
                SettingToggleRow(
                    label = stringResource(R.string.setting_multi_window),
                    checked = state.multiWindow,
                    onCheckedChange = onToggleMulti,
                    testTag = "switch_multi_window"
                )
                SettingToggleRow(
                    label = stringResource(R.string.setting_notif_cards),
                    checked = state.notifCards,
                    onCheckedChange = onToggleCards,
                    testTag = "switch_notif_cards"
                )
                Spacer(Modifier.height(10.dp))
                LiquidGlassButton(
                    onClick = onPostSampleNotif,
                    accentGlow = VioletGlow,
                    modifier = Modifier.fillMaxWidth().testTag("btn_sample_notif")
                ) {
                    Text(
                        text = "Kirim Pesan Contoh Mengambang",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
            }
        }

        item {
            LiquidGlassCard(phaseDeg = phase, tintAlpha = 0.24f) {
                Text(
                    text = "Terakhir Dibuka",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Spacer(Modifier.height(10.dp))
                if (recentApps.isEmpty()) {
                    Text(
                        text = "Belum ada aplikasi yang dibuka mengambang. Ketuk aplikasi di tab Semua untuk memulai.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        recentApps.take(4).forEach { app ->
                            Box(modifier = Modifier.weight(1f)) {
                                LiquidAppIconTile(
                                    app = app,
                                    phase = phase,
                                    onTap = { onTapApp(app) },
                                    onLongPress = { onLongPressApp(app) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(
    state: MainActivity.MainUiState,
    phase: Float,
    onRequestOverlay: () -> Unit,
    onRequestNotif: () -> Unit,
    onStartEngine: () -> Unit,
    onToggleMulti: (Boolean) -> Unit,
    onToggleLauncher: (Boolean) -> Unit,
    onToggleCards: (Boolean) -> Unit,
    onToggleHidePopup: (Boolean) -> Unit,
    onOpenDevOptions: () -> Unit,
    onRestartEngine: () -> Unit,
    onCopyReport: () -> Unit,
    onPostSampleNotif: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            SetupChecklistCard(
                state = state,
                phase = phase,
                onRequestOverlay = onRequestOverlay,
                onRequestNotif = onRequestNotif,
                onStartEngine = onStartEngine
            )
        }

        item {
            LiquidGlassCard(
                phaseDeg = phase,
                tintAlpha = 0.28f,
                modifier = Modifier.testTag("settings_card")
            ) {
                Text(
                    text = "Pengaturan GlassFloat",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Spacer(Modifier.height(10.dp))
                SettingToggleRow(
                    label = stringResource(R.string.setting_multi_window),
                    checked = state.multiWindow,
                    onCheckedChange = onToggleMulti,
                    testTag = "switch_multi_window"
                )
                SettingToggleRow(
                    label = stringResource(R.string.setting_launcher_bubble),
                    checked = state.launcherOn,
                    onCheckedChange = onToggleLauncher,
                    testTag = "switch_launcher_bubble"
                )
                SettingToggleRow(
                    label = stringResource(R.string.setting_notif_cards),
                    checked = state.notifCards,
                    onCheckedChange = onToggleCards,
                    testTag = "switch_notif_cards"
                )
                SettingToggleRow(
                    label = stringResource(R.string.setting_hide_popup),
                    checked = state.hidePopup,
                    onCheckedChange = onToggleHidePopup,
                    testTag = "switch_hide_popup"
                )
                if (!state.hasNotifListener) {
                    Text(
                        text = stringResource(R.string.settings_notif_required),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFFD99B),
                        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LiquidGlassButton(
                        onClick = onOpenDevOptions,
                        modifier = Modifier.weight(1f).testTag("btn_dev_options")
                    ) {
                        Text(
                            text = stringResource(R.string.action_dev_options),
                            fontSize = 12.sp,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    LiquidGlassButton(
                        onClick = onRestartEngine,
                        accentGlow = MintGlow,
                        modifier = Modifier.weight(1f).testTag("btn_restart_engine")
                    ) {
                        Text(
                            text = stringResource(R.string.action_restart_engine),
                            fontSize = 12.sp,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LiquidGlassButton(
                        onClick = onCopyReport,
                        modifier = Modifier.weight(1f).testTag("btn_copy_report")
                    ) {
                        Text(
                            text = stringResource(R.string.action_copy_report),
                            fontSize = 12.sp,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                    LiquidGlassButton(
                        onClick = onPostSampleNotif,
                        accentGlow = VioletGlow,
                        modifier = Modifier.weight(1f).testTag("btn_sample_notif")
                    ) {
                        Text(
                            text = "Pesan contoh",
                            fontSize = 12.sp,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupChecklistCard(
    state: MainActivity.MainUiState,
    phase: Float,
    onRequestOverlay: () -> Unit,
    onRequestNotif: () -> Unit,
    onStartEngine: () -> Unit
) {
    LiquidGlassCard(
        phaseDeg = phase,
        tintAlpha = 0.28f,
        modifier = Modifier.testTag("setup_card")
    ) {
        Text(
            text = stringResource(R.string.setup_title),
            style = MaterialTheme.typography.titleMedium,
            color = CyanGlow
        )
        Spacer(Modifier.height(10.dp))

        SetupRow(
            title = stringResource(R.string.setup_overlay_title),
            subtitle = if (state.hasOverlay) {
                stringResource(R.string.status_allowed)
            } else {
                stringResource(R.string.setup_overlay_sub)
            },
            done = state.hasOverlay,
            actionLabel = stringResource(R.string.action_allow),
            onAction = onRequestOverlay,
            testTag = "setup_overlay_button"
        )
        HorizontalDivider(color = Color(0x36FFFFFF), modifier = Modifier.padding(vertical = 8.dp))

        val notifDone = state.hasNotifPerm && state.hasNotifListener
        SetupRow(
            title = stringResource(R.string.setup_notif_title),
            subtitle = if (notifDone) {
                stringResource(R.string.status_allowed)
            } else {
                stringResource(R.string.setup_notif_sub)
            },
            done = notifDone,
            actionLabel = stringResource(R.string.action_allow),
            onAction = onRequestNotif,
            testTag = "setup_notif_button"
        )
        HorizontalDivider(color = Color(0x36FFFFFF), modifier = Modifier.padding(vertical = 8.dp))

        SetupRow(
            title = stringResource(R.string.setup_engine_title),
            subtitle = if (state.engineReady) {
                stringResource(R.string.status_active)
            } else if (state.engineStatus != "Belum aktif") {
                state.engineStatus
            } else {
                stringResource(R.string.setup_engine_sub)
            },
            done = state.engineReady,
            actionLabel = stringResource(R.string.action_start),
            busy = state.engineBusy,
            onAction = onStartEngine,
            testTag = "setup_engine_button"
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LiquidAppIconTile(
    app: MainActivity.AppItem,
    phase: Float,
    onTap: () -> Unit,
    onLongPress: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val starBurst = LocalStarBurst.current
    var centerInRoot by remember { mutableStateOf(Offset.Zero) }

    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "app_tile_scale"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .onGloballyPositioned { coords ->
                val p = coords.positionInRoot()
                centerInRoot = Offset(p.x + coords.size.width / 2f, p.y + coords.size.height / 2f)
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .liquidGlassSurface(
                cornerRadius = 20.dp,
                phaseDeg = phase,
                pressed = pressed,
                tintAlpha = 0.18f,
                prismAlpha = if (pressed) 1f else 0.72f
            )
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    starBurst?.burstAt(centerInRoot, dramatic = true)
                    onTap()
                },
                onLongClick = {
                    starBurst?.burstAt(centerInRoot, dramatic = true)
                    onLongPress()
                }
            )
            .padding(horizontal = 6.dp, vertical = 10.dp)
            .testTag("app_item_${app.pkg}")
    ) {
        Image(
            bitmap = app.bitmap,
            contentDescription = app.label,
            modifier = Modifier
                .size(50.dp)
                .clip(RoundedCornerShape(14.dp))
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = app.label,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = FontWeight.Medium,
                shadow = Shadow(
                    color = Color(0x88000000),
                    offset = Offset(0f, 1.5f),
                    blurRadius = 4f
                )
            ),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SetupRow(
    title: String,
    subtitle: String,
    done: Boolean,
    actionLabel: String,
    busy: Boolean = false,
    onAction: () -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (done) MintGlow else Color(0xD6E8F6FF)
            )
        }
        if (done) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = stringResource(R.string.status_allowed),
                tint = MintGlow,
                modifier = Modifier.size(24.dp)
            )
        } else {
            LiquidGlassButton(
                onClick = onAction,
                enabled = !busy,
                modifier = Modifier.testTag(testTag)
            ) {
                Text(
                    text = if (busy) "…" else actionLabel,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val starBurst = LocalStarBurst.current
    var centerInRoot by remember { mutableStateOf(Offset.Zero) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { c ->
                val p = c.positionInRoot()
                centerInRoot = Offset(p.x + c.size.width * 0.85f, p.y + c.size.height / 2f)
            }
            .clip(RoundedCornerShape(14.dp))
            .clickable {
                starBurst?.burstAt(centerInRoot, dramatic = true)
                onCheckedChange(!checked)
            }
            .padding(vertical = 4.dp, horizontal = 4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = { next ->
                starBurst?.burstAt(centerInRoot, dramatic = true)
                onCheckedChange(next)
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0x995CE1FF),
                checkedBorderColor = Color(0xCCFFFFFF),
                uncheckedThumbColor = Color(0xCCFFFFFF),
                uncheckedTrackColor = GlassSurface,
                uncheckedBorderColor = GlassBorder
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SheetActionRow(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary
        )
    }
}
