package com.elitedarkkaiser.redmagic

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.elitedarkkaiser.redmagic.ui.AppTheme
import com.elitedarkkaiser.redmagic.ui.components.LedControlViewFactory
import com.elitedarkkaiser.redmagic.ui.components.MainActivityUiKit

class MainActivity : Activity() {
    private val backgroundReleaseHandler =
        Handler(Looper.getMainLooper())

    private val releaseUiForGameplay = Runnable {
        if (
            !isFinishing &&
            !isDestroyed &&
            (
                NativeTgkRuntimeState.isActive() ||
                    RefreshRateCoordinator.isActive() ||
                    PerformanceModeCoordinator.isActive()
                )
        ) {
            /*
             * The accessibility/gameplay runtime shares this process.
             * Do not retain the complete five-tab activity hierarchy
             * behind a memory-intensive game after its profile becomes
             * active. Reopening the launcher activity reconstructs it.
             */
            finishAndRemoveTask()
        }
    }

    private var useFahrenheit = true
    private var uiLaunched = false
    private var pendingOpenTab: String? = null
    private var deviceCapabilities = DeviceCapabilities.unknown()

    private lateinit var activityRuntime: MainActivityRuntime
    private lateinit var tabHost: MainTabHost

    private val uiKit: MainActivityUiKit by lazy(
        LazyThreadSafetyMode.NONE
    ) {
        MainActivityUiKit(this)
    }

    private val ledViews: LedControlViewFactory by lazy(
        LazyThreadSafetyMode.NONE
    ) {
        LedControlViewFactory(this)
    }

    private val deviceGateActions: MainDeviceGateActions by lazy(
        LazyThreadSafetyMode.NONE
    ) {
        MainDeviceGateActions(this, uiKit)
    }

    private val gameModeActions: MainGameModeActions by lazy(
        LazyThreadSafetyMode.NONE
    ) {
        MainGameModeActions(this, uiKit, ledViews)
    }

    private val homeController: MainHomeController by lazy(
        LazyThreadSafetyMode.NONE
    ) {
        MainHomeController(
            activity = this,
            uiKit = uiKit,
            requestStatusRefresh = ::refreshStatus,
            openSection = { id -> tabHost.select(id) },
            gameModeActions = gameModeActions
        )
    }

    private val coolingController: MainCoolingTabActions by lazy(
        LazyThreadSafetyMode.NONE
    ) {
        MainCoolingTabActions(
            activity = this,
            uiKit = uiKit,
            runBackground = ::submitBackgroundTask,
            refreshStatus = ::refreshStatus,
            capabilities = { deviceCapabilities },
            useFahrenheit = { useFahrenheit }
        )
    }

    private val controlsController: MainControlsController by lazy(
        LazyThreadSafetyMode.NONE
    ) {
        MainControlsController(
            activity = this,
            uiKit = uiKit,
            runBackground = ::submitBackgroundTask,
            refreshStatus = ::refreshStatus,
            capabilities = { deviceCapabilities }
        )
    }

    private val hardwareActions: MainHardwareTabActions by lazy(
        LazyThreadSafetyMode.NONE
    ) {
        MainHardwareTabActions(
            activity = this,
            runBackground = ::submitBackgroundTask,
            onMasterProfileApplied = ::applyMasterProfileToUiState
        )
    }

    private val hardwareController: MainHardwareController by lazy(
        LazyThreadSafetyMode.NONE
    ) {
        MainHardwareController(
            activity = this,
            uiKit = uiKit,
            actions = hardwareActions,
            runBackground = ::submitBackgroundTask,
            refreshStatus = ::refreshStatus,
            capabilities = { deviceCapabilities }
        )
    }

    private val lightingActions: MainLightingTabActions by lazy(
        LazyThreadSafetyMode.NONE
    ) {
        MainLightingTabActions(
            activity = this,
            runBackground = ::submitBackgroundTask,
            dp = { value -> uiKit.dp(value) },
            filterChip = { label, selected, onClick ->
                ledViews.filterChip(label, selected, onClick)
            },
            updateSelectableButton = { button, selected ->
                uiKit.updateSelectableButton(button, selected)
            }
        )
    }

    private val lightingController: MainLightingController by lazy(
        LazyThreadSafetyMode.NONE
    ) {
        MainLightingController(
            activity = this,
            uiKit = uiKit,
            ledViews = ledViews,
            actions = lightingActions,
            runBackground = ::submitBackgroundTask,
            capabilities = { deviceCapabilities },
            showGameModeAppPicker = {
                gameModeActions.showAppPicker()
            },
            showGameModeProfileDialog = {
                gameModeActions.showProfileDialog()
            }
        )
    }

    internal fun openMagicKeyFromGaming() {
        tabHost.openMagicKeyFromHardware()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppTheme.configure(this)
        pendingOpenTab = requestedTab(intent)

        if (!DeviceCompatibility.isSupportedDevice()) {
            deviceGateActions.showUnsupportedDevice()
            return
        }

        activityRuntime = MainActivityRuntime(
            activity = this,
            onStatusSnapshot = ::applyStatusSnapshot
        )

        initDefaultTriggerMappingsStorage(this)
        deviceCapabilities = deviceCapabilitiesStorage(this)

        val permissionSnapshot = PermissionBootstrap.inspect(this)
        val setupCompleted = isFirstInstallPermissionsPromptedStorage(this)
        val needsFirstInstallSetup = !setupCompleted || !permissionSnapshot.success

        if (needsFirstInstallSetup) {
            // Accessibility may still be connecting just after unlock.
            if (setupCompleted && permissionSnapshot.missingPermissions == listOf("Accessibility service")) {
                BootDiagnostics.record(this, "Accessibility missing at launch; waiting before setup recheck")
                window.decorView.postDelayed({
                    if (isFinishing || isDestroyed) return@postDelayed
                    val refreshed = PermissionBootstrap.inspect(this)
                    if (refreshed.success) {
                        BootDiagnostics.record(this, "Accessibility setup recheck passed")
                        verifyRootAndLaunch()
                    } else {
                        showPermissionSetup(refreshed)
                    }
                }, 2_000L)
            } else {
                showPermissionSetup(permissionSnapshot)
            }
        } else {
            verifyRootAndLaunch()
        }
    }

    private fun showPermissionSetup(snapshot: PermissionBootstrapResult) {
        BootDiagnostics.record(this, "Permission setup opened: completed=${isFirstInstallPermissionsPromptedStorage(this)}; missing=${snapshot.missingPermissions.joinToString()}")
        FirstInstallPermissionsDialog.show(this) {
            setCachedRootAccessStorage(this, true)
            launchMainUi()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingOpenTab = requestedTab(intent)

        if (uiLaunched && ::tabHost.isInitialized) {
            selectPendingTab()
        }
    }

    @Deprecated("Legacy result API retained for Android 9 compatibility")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (
            NativeTgkDocumentTransfer.handleActivityResult(
                activity = this,
                requestCode = requestCode,
                resultCode = resultCode,
                data = data,
                runBackground = ::submitBackgroundTask
            )
        ) {
            return
        }

        MasterProfileDocumentTransfer.handleActivityResult(
            activity = this,
            requestCode = requestCode,
            resultCode = resultCode,
            data = data,
            runBackground = ::submitBackgroundTask
        )
    }

    override fun onStart() {
        super.onStart()
        GameplayRuntimeService.ensureRunning(this)
        GameplayRuntimeSupervisor.ensureInstalled(this)
        backgroundReleaseHandler.removeCallbacks(
            releaseUiForGameplay
        )
        if (::activityRuntime.isInitialized) {
            activityRuntime.onStart()
        }
    }

    override fun onResume() {
        super.onResume()
        RomSettingsLauncherIntegration.reconcile(this)
        GameModeActions.toolboxResumed(this)
        if (uiLaunched) HardwareServiceActions.ensureLightingServices(this)

        val savedUnit = isUseFahrenheitStorage(this)
        if (savedUnit != useFahrenheit) {
            useFahrenheit = savedUnit
            if (uiLaunched) refreshStatus()
        }
    }

    override fun onPause() {
        GameModeActions.toolboxPaused()
        super.onPause()
    }

    override fun onStop() {
        if (::activityRuntime.isInitialized) {
            activityRuntime.onStop()
        }
        if (!isChangingConfigurations) {
            backgroundReleaseHandler.removeCallbacks(
                releaseUiForGameplay
            )
            backgroundReleaseHandler.postDelayed(
                releaseUiForGameplay,
                GAMEPLAY_UI_RELEASE_DELAY_MS
            )
        }
        super.onStop()
    }

    private val gamingPages = mutableListOf<android.view.View>()

    internal fun showGamingPage(title: String, content: android.view.View): () -> Unit {
        val host = findViewById<android.view.ViewGroup>(android.R.id.content)
        val page = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setBackgroundColor(AppTheme.bgColor)
            val header = android.widget.TextView(this@MainActivity).apply {
                text = "‹    $title"
                textSize = 24f
                setTypeface(AppTheme.appTypeface, android.graphics.Typeface.BOLD)
                setTextColor(AppTheme.textPrimary)
                setPadding(24, 24, 24, 24)
                setOnClickListener { closeGamingPage() }
            }
            addView(header)
            (content.parent as? android.view.ViewGroup)?.removeView(content)
            addView(content, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
        }
        host.addView(page, android.view.ViewGroup.LayoutParams(-1, -1))
        gamingPages.add(page)
        return { if (gamingPages.lastOrNull() === page) closeGamingPage() }
    }

    private fun closeGamingPage(): Boolean {
        if (gamingPages.isEmpty()) return false
        val page = gamingPages.removeAt(gamingPages.lastIndex)
        (page.parent as? android.view.ViewGroup)?.removeView(page)
        return true
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (closeGamingPage()) return
        if (::tabHost.isInitialized && tabHost.handleBack()) return
        super.onBackPressed()
    }

    override fun onDestroy() {
        backgroundReleaseHandler.removeCallbacksAndMessages(null)
        if (::activityRuntime.isInitialized) {
            activityRuntime.destroy()
        }
        super.onDestroy()
    }

    companion object {
        internal const val EXTRA_OPEN_TAB =
            "com.elitedarkkaiser.redmagic.OPEN_TAB"

        private const val GAMEPLAY_UI_RELEASE_DELAY_MS = 5_000L

        private val TOOLBOX_TABS = setOf(
            "home",
            "cooling",
            "controls",
            "hardware",
            "lighting"
        )
    }

    private fun verifyRootAndLaunch() {
        if (hasCachedRootAccessStorage(this)) {
            launchMainUi()
            return
        }

        val submitted = activityRuntime.verifyRoot { rooted ->
            if (rooted) {
                setCachedRootAccessStorage(this, true)
                launchMainUi()
            } else {
                deviceGateActions.showRootRequired()
            }
        }

        if (!submitted && !isFinishing && !isDestroyed) {
            deviceGateActions.showRootRequired()
        }
    }

    private fun launchMainUi() {
        if (uiLaunched || isFinishing || isDestroyed) return

        lightingController.loadSavedState()
        coolingController.loadSavedPumpState()
        useFahrenheit = isUseFahrenheitStorage(this)

        tabHost = MainTabHost(
            activity = this,
            topInset = uiKit.getStatusBarHeight(),
            backgroundColor = AppTheme.bgColor,
            dp = { value -> uiKit.dp(value) },
            createHome = { homeController.createView() },
            createCooling = { coolingController.createView() },
            createControls = { controlsController.createView() },
            createHardware = { hardwareController.createView() },
            createLighting = { lightingController.createView() }
        )
        tabHost.launch()
        uiLaunched = true
        selectPendingTab()

        coolingController.startAutoPumpIfEnabled()
        HardwareServiceActions.ensureLightingServices(this)
        startTriggerAutoStartIfEnabled()
        activityRuntime.onUiReady()
        startCapabilityScan()
        window.decorView.post {
            PostUpdateRebootNotice.showIfNeeded(this)
        }
    }

    private fun selectPendingTab() {
        val tabId = pendingOpenTab ?: return
        pendingOpenTab = null
        tabHost.select(tabId)
        intent?.removeExtra(EXTRA_OPEN_TAB)
    }

    private fun requestedTab(intent: Intent?): String? {
        return intent
            ?.getStringExtra(EXTRA_OPEN_TAB)
            ?.takeIf { it in TOOLBOX_TABS }
    }

    private fun startCapabilityScan() {
        DeviceScanActions.runBackgroundScan(
            this,
            force = !DeviceCompatibility.isStockRedmagicFirmware() &&
                ( !deviceCapabilities.ledAvailable || !deviceCapabilities.triggersAvailable ||
                    deviceScanSummaryStorage(this).contains("Custom root path probe: unverified") )
        ) { capabilities ->
            deviceCapabilities = capabilities

            runOnUiThread {
                if (
                    uiLaunched &&
                    ::tabHost.isInitialized &&
                    !isFinishing &&
                    !isDestroyed
                ) {
                    tabHost.refreshBuiltTabs()
                }
            }
        }
    }

    private fun startTriggerAutoStartIfEnabled() {
        if (!readTriggerPrefsSnapshot(this).triggersAutoStart) return

        submitBackgroundTask {
            HardwareServiceActions.startTriggersIfAutoStartEnabled(this)
            refreshStatus()
        }
    }

    private fun applyMasterProfileToUiState(profile: MasterProfile) {
        coolingController.applyMasterProfile(profile.hardware)
        lightingController.applyMasterProfile(profile)
        useFahrenheit = profile.useFahrenheit
        refreshStatus()
    }

    private fun applyStatusSnapshot(snapshot: MainStatusSnapshot) {
        coolingController.applyFanPower(snapshot.telemetry.fanEnabled)
        coolingController.applyFanRpm(snapshot.telemetry.fanRpm)
        coolingController.applyTemperature(
            snapshot.telemetry.temperatureF
        )
        homeController.applyStatusSnapshot(
            snapshot,
            useFahrenheit
        )
    }

    private fun refreshStatus() {
        if (::activityRuntime.isInitialized) {
            activityRuntime.requestStatusRefresh()
        }
    }

    private fun submitBackgroundTask(task: () -> Unit): Boolean {
        return if (::activityRuntime.isInitialized) {
            activityRuntime.submit(task)
        } else {
            false
        }
    }
}
