package com.example.engine.power

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.DeadObjectException
import android.os.IBinder
import android.os.RemoteException
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.engine.power.aidl.PowerEngineTelemetry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages discovery, certificate-validated explicit Bound Service connection,
 * telemetry callbacks, performance profile requests, and automatic reconnection
 * for the separate POLYFORGE POWER ENGINE companion APK.
 *
 * Guarantees:
 * - Never fakes a connected state when the service is unconfigured, missing, or untrusted.
 * - Never requests root access or claims unrestricted hardware control.
 * - Allows POLYFORGE to operate normally when POWER ENGINE is not installed.
 */
class PowerEngineConnectionManager(
  context: Context,
  initialConfig: PowerEngineEndpointConfig = PowerEngineEndpointConfig.UNCONFIGURED,
  private val binderClientFactory: PowerEngineBinderClientFactory = AidlPowerEngineBinderClientFactory(),
  private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
  private val appContext: Context = context.applicationContext ?: context
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  @Volatile private var config: PowerEngineEndpointConfig = initialConfig
  @Volatile private var activeClient: PowerEngineBinderClient? = null
  @Volatile private var isBound = false
  @Volatile private var receiverRegistered = false
  @Volatile private var autoReconnectEnabled = true
  @Volatile private var userDisconnected = false
  private val disposed = AtomicBoolean(false)
  private var reconnectJob: Job? = null
  private var telemetryPollJob: Job? = null

  private val _state = MutableStateFlow(
    PowerEngineSnapshot(
      connectionState = PowerEngineConnectionState.DISCONNECTED,
      statusMessage = if (initialConfig.isConfigured) {
        "Ready to discover Power Engine service."
      } else {
        "Power Engine endpoint not configured. POLYFORGE is running standalone."
      },
      isConfigured = initialConfig.isConfigured,
      endpointPackageName = initialConfig.packageName,
      endpointServiceClassName = initialConfig.serviceClassName,
    ),
  )
  val state: StateFlow<PowerEngineSnapshot> = _state.asStateFlow()

  private val serviceListener = object : PowerEngineServiceListener {
    override fun onTelemetry(telemetry: PowerEngineTelemetry) {
      val clean = telemetry.sanitized()
      _state.update { st ->
        st.copy(
          telemetry = clean,
          activeProfileId = clean.activeProfileId.ifBlank { st.activeProfileId },
          lastUpdatedMs = System.currentTimeMillis(),
        )
      }
    }

    override fun onActiveProfileChanged(profileId: String) {
      _state.update { st ->
        st.copy(
          activeProfileId = profileId,
          lastProfileRequestResult = "Active profile updated to $profileId",
          lastUpdatedMs = System.currentTimeMillis(),
        )
      }
    }

    override fun onServiceNotice(message: String) {
      _state.update { st ->
        st.copy(
          statusMessage = message,
          lastUpdatedMs = System.currentTimeMillis(),
        )
      }
    }
  }

  private val serviceConnection = object : ServiceConnection {
    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
      if (disposed.get()) return
      if (service == null) {
        handleConnectionError("Service connected with a null Binder token.", scheduleRetry = true)
        return
      }
      val client = binderClientFactory.create(service)
      if (client == null) {
        safeUnbind()
        handleConnectionError(
          "Bound service did not expose a compatible Power Engine AIDL interface.",
          scheduleRetry = false,
        )
        return
      }
      scope.launch {
        completeHandshake(client, name)
      }
    }

    override fun onServiceDisconnected(name: ComponentName?) {
      if (disposed.get()) return
      stopTelemetryLoop()
      activeClient = null
      _state.update { st ->
        st.copy(
          connectionState = PowerEngineConnectionState.DISCONNECTED,
          statusMessage = "Power Engine service disconnected. Waiting to reconnect…",
          telemetry = null,
          supportedProfiles = emptyList(),
          protocolVersion = null,
          lastUpdatedMs = System.currentTimeMillis(),
        )
      }
      if (autoReconnectEnabled && !userDisconnected) {
        scheduleReconnect()
      }
    }

    override fun onBindingDied(name: ComponentName?) {
      if (disposed.get()) return
      stopTelemetryLoop()
      activeClient = null
      safeUnbind()
      handleConnectionError(
        "Power Engine binding died. Reconnecting when available…",
        scheduleRetry = autoReconnectEnabled && !userDisconnected,
      )
    }

    override fun onNullBinding(name: ComponentName?) {
      if (disposed.get()) return
      stopTelemetryLoop()
      activeClient = null
      safeUnbind()
      handleConnectionError(
        "Power Engine service returned a null binding.",
        scheduleRetry = false,
      )
    }
  }

  private val packageReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
      if (disposed.get()) return
      val targetPkg = config.packageName.trim()
      if (targetPkg.isEmpty()) return
      val changedPkg = intent?.data?.schemeSpecificPart ?: return
      if (changedPkg != targetPkg) return

      when (intent.action) {
        Intent.ACTION_PACKAGE_ADDED,
        Intent.ACTION_PACKAGE_REPLACED,
        -> {
          if (autoReconnectEnabled && !userDisconnected) {
            Log.i(TAG, "Power Engine package updated/installed; attempting connection.")
            connect(manual = false)
          }
        }
        Intent.ACTION_PACKAGE_REMOVED -> {
          val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
          if (!replacing) {
            disconnectInternal(userInitiated = false, message = "Power Engine was uninstalled. POLYFORGE is running standalone.", pkgInstalled = false)
          }
        }
      }
    }
  }

  /**
   * Starts automatic discovery and package-change watching. Safe to call when unconfigured
   * or when the companion APK is not installed.
   */
  fun start() {
    if (disposed.get()) return
    registerPackageWatcherIfNeeded()
    if (config.isConfigured && !userDisconnected) {
      connect(manual = false)
    }
  }

  /**
   * Updates the companion endpoint configuration (package, service class, allowed SHA-256 certs)
   * and re-runs discovery/connection immediately if configured.
   */
  fun updateEndpointConfig(newConfig: PowerEngineEndpointConfig) {
    if (disposed.get()) return
    disconnectInternal(
      userInitiated = false,
      message = if (newConfig.isConfigured) {
        "Endpoint updated. Discovering Power Engine…"
      } else {
        "Power Engine endpoint not configured. POLYFORGE is running standalone."
      },
      pkgInstalled = false,
    )
    unregisterPackageWatcher()
    config = newConfig
    userDisconnected = false
    _state.update { st ->
      st.copy(
        isConfigured = newConfig.isConfigured,
        endpointPackageName = newConfig.packageName,
        endpointServiceClassName = newConfig.serviceClassName,
        certificateVerified = false,
        reconnectAttempt = 0,
        lastError = null,
      )
    }
    registerPackageWatcherIfNeeded()
    if (newConfig.isConfigured) {
      connect(manual = false)
    }
  }

  /**
   * Attempts explicit discovery, signing-certificate validation, and Bound Service connection.
   */
  fun connect(manual: Boolean = true) {
    if (disposed.get()) return
    if (manual) {
      userDisconnected = false
      reconnectJob?.cancel()
      _state.update { it.copy(reconnectAttempt = 0, lastError = null) }
    }

    val currentConfig = config
    if (!currentConfig.isConfigured) {
      _state.update { st ->
        st.copy(
          connectionState = PowerEngineConnectionState.DISCONNECTED,
          isConfigured = false,
          isPackageInstalled = false,
          certificateVerified = false,
          statusMessage = "Power Engine endpoint not configured. POLYFORGE is running standalone.",
          lastError = null,
          lastUpdatedMs = System.currentTimeMillis(),
        )
      }
      return
    }

    if (isBound && activeClient != null) {
      refreshTelemetry()
      return
    }

    _state.update { st ->
      st.copy(
        connectionState = PowerEngineConnectionState.CONNECTING,
        isConfigured = true,
        statusMessage = "Verifying Power Engine package and certificate…",
        lastError = null,
        lastUpdatedMs = System.currentTimeMillis(),
      )
    }

    scope.launch {
      val result = withContext(ioDispatcher) {
        PowerEngineSecurityValidator.verifyEndpoint(appContext, currentConfig)
      }
      if (disposed.get()) return@launch
      when (result) {
        is PowerEngineVerificationResult.NotConfigured -> {
          _state.update { st ->
            st.copy(
              connectionState = PowerEngineConnectionState.DISCONNECTED,
              isConfigured = false,
              isPackageInstalled = false,
              certificateVerified = false,
              statusMessage = result.reason,
              lastUpdatedMs = System.currentTimeMillis(),
            )
          }
        }
        is PowerEngineVerificationResult.NotInstalled -> {
          _state.update { st ->
            st.copy(
              connectionState = PowerEngineConnectionState.DISCONNECTED,
              isPackageInstalled = false,
              certificateVerified = false,
              statusMessage = "${result.reason} POLYFORGE continues normally.",
              lastError = null,
              lastUpdatedMs = System.currentTimeMillis(),
            )
          }
          if (autoReconnectEnabled && !userDisconnected) {
            scheduleReconnect(baseDelayMs = MISSING_PACKAGE_RETRY_MS)
          }
        }
        is PowerEngineVerificationResult.Rejected -> {
          _state.update { st ->
            st.copy(
              connectionState = PowerEngineConnectionState.CONNECTION_ERROR,
              certificateVerified = false,
              statusMessage = result.reason,
              lastError = result.reason,
              lastUpdatedMs = System.currentTimeMillis(),
            )
          }
        }
        is PowerEngineVerificationResult.Verified -> {
          bindVerifiedService(result.componentName)
        }
      }
    }
  }

  private fun bindVerifiedService(componentName: ComponentName) {
    val bindIntent = PowerEngineSecurityValidator.buildExplicitBindIntent(componentName)
    _state.update { st ->
      st.copy(
        connectionState = PowerEngineConnectionState.CONNECTING,
        isPackageInstalled = true,
        certificateVerified = true,
        statusMessage = "Binding to verified Power Engine service…",
        lastUpdatedMs = System.currentTimeMillis(),
      )
    }
    try {
      safeUnbind()
      val bound = appContext.bindService(bindIntent, serviceConnection, Context.BIND_AUTO_CREATE)
      isBound = bound
      if (!bound) {
        handleConnectionError(
          "Android refused bindService() for Power Engine.",
          scheduleRetry = autoReconnectEnabled && !userDisconnected,
        )
      }
    } catch (se: SecurityException) {
      isBound = false
      handleConnectionError(
        "Binding denied by Android security policy: ${se.message ?: "permission denied"}",
        scheduleRetry = false,
      )
    } catch (t: Throwable) {
      isBound = false
      handleConnectionError(
        "Failed to bind Power Engine service: ${t.message ?: t::class.java.simpleName}",
        scheduleRetry = autoReconnectEnabled && !userDisconnected,
      )
    }
  }

  private suspend fun completeHandshake(client: PowerEngineBinderClient, componentName: ComponentName?) {
    val handshake = withContext(ioDispatcher) {
      runCatching {
        val version = client.getProtocolVersion()
        if (version < config.minProtocolVersion) {
          throw IllegalStateException("Unsupported Power Engine protocol v$version (requires v${config.minProtocolVersion}+).")
        }
        val profiles = client.getSupportedProfiles()
        val telemetry = client.getCurrentTelemetry()
        Triple(version, profiles, telemetry)
      }
    }
    if (disposed.get()) return
    handshake.onSuccess { (version, profiles, telemetry) ->
      activeClient = client
      reconnectJob?.cancel()
      runCatching {
        withContext(ioDispatcher) { client.registerListener(serviceListener) }
      }
      _state.update { st ->
        st.copy(
          connectionState = PowerEngineConnectionState.CONNECTED,
          isPackageInstalled = true,
          certificateVerified = true,
          protocolVersion = version,
          supportedProfiles = profiles,
          telemetry = telemetry,
          activeProfileId = telemetry?.activeProfileId?.ifBlank { null } ?: st.activeProfileId,
          statusMessage = "Connected to verified Power Engine service (${componentName?.packageName ?: config.packageName}).",
          reconnectAttempt = 0,
          lastError = null,
          lastUpdatedMs = System.currentTimeMillis(),
        )
      }
      startTelemetryLoop()
    }.onFailure { err ->
      safeUnbind()
      activeClient = null
      handleConnectionError(
        err.message ?: "Power Engine handshake failed.",
        scheduleRetry = err is RemoteException && autoReconnectEnabled && !userDisconnected,
      )
    }
  }

  /**
   * Manually refreshes CPU, RAM, thermal, and battery telemetry from the bound service.
   */
  fun refreshTelemetry() {
    val client = activeClient ?: return
    if (disposed.get()) return
    scope.launch {
      val result = withContext(ioDispatcher) {
        runCatching { client.getCurrentTelemetry() }
      }
      result.onSuccess { tel ->
        if (tel != null) {
          _state.update { st ->
            st.copy(
              telemetry = tel.sanitized(),
              activeProfileId = tel.activeProfileId.ifBlank { st.activeProfileId },
              lastUpdatedMs = System.currentTimeMillis(),
            )
          }
        }
      }.onFailure { err ->
        handleRemoteFailure(err, "Telemetry refresh failed")
      }
    }
  }

  /**
   * Requests a supported performance profile from the companion Power Engine service.
   * Never fakes success when disconnected or unsupported.
   */
  fun requestPerformanceProfile(profileId: String, onComplete: (Boolean, String) -> Unit = { _, _ -> }) {
    val cleanId = profileId.trim().take(64)
    if (cleanId.isEmpty()) {
      onComplete(false, "Invalid performance profile ID.")
      return
    }
    val client = activeClient
    val snap = _state.value
    if (client == null || snap.connectionState != PowerEngineConnectionState.CONNECTED) {
      val msg = "Power Engine is not connected."
      _state.update { it.copy(lastProfileRequestResult = msg) }
      onComplete(false, msg)
      return
    }
    if (snap.supportedProfiles.isNotEmpty() && snap.supportedProfiles.none { it.id == cleanId }) {
      val msg = "Profile '$cleanId' is not advertised by Power Engine."
      _state.update { it.copy(lastProfileRequestResult = msg) }
      onComplete(false, msg)
      return
    }

    scope.launch {
      val result = withContext(ioDispatcher) {
        runCatching { client.requestPerformanceProfile(cleanId) }
      }
      result.onSuccess { accepted ->
        val msg = if (accepted) {
          "Requested profile '$cleanId' accepted by Power Engine."
        } else {
          "Power Engine declined profile '$cleanId'."
        }
        _state.update { st ->
          st.copy(
            activeProfileId = if (accepted) cleanId else st.activeProfileId,
            lastProfileRequestResult = msg,
            lastUpdatedMs = System.currentTimeMillis(),
          )
        }
        onComplete(accepted, msg)
      }.onFailure { err ->
        val msg = handleRemoteFailure(err, "Profile request failed")
        onComplete(false, msg)
      }
    }
  }

  fun disconnect() {
    disconnectInternal(
      userInitiated = true,
      message = "Disconnected by user. POLYFORGE is running standalone.",
      pkgInstalled = _state.value.isPackageInstalled,
    )
  }

  fun dispose() {
    if (!disposed.compareAndSet(false, true)) return
    disconnectInternal(userInitiated = true, message = "Disconnected.", pkgInstalled = _state.value.isPackageInstalled)
    unregisterPackageWatcher()
    scope.cancel()
  }

  private fun disconnectInternal(userInitiated: Boolean, message: String, pkgInstalled: Boolean) {
    if (userInitiated) userDisconnected = true
    reconnectJob?.cancel()
    reconnectJob = null
    stopTelemetryLoop()
    val client = activeClient
    activeClient = null
    runCatching { client?.unregisterListener() }
    safeUnbind()
    _state.update { st ->
      st.copy(
        connectionState = PowerEngineConnectionState.DISCONNECTED,
        isPackageInstalled = pkgInstalled,
        protocolVersion = null,
        telemetry = null,
        supportedProfiles = emptyList(),
        activeProfileId = null,
        statusMessage = message,
        lastError = null,
        lastUpdatedMs = System.currentTimeMillis(),
      )
    }
  }

  private fun handleRemoteFailure(err: Throwable, contextLabel: String): String {
    val msg = "$contextLabel: ${err.message ?: err::class.java.simpleName}"
    if (err is DeadObjectException || err is RemoteException) {
      stopTelemetryLoop()
      activeClient = null
      safeUnbind()
      handleConnectionError(msg, scheduleRetry = autoReconnectEnabled && !userDisconnected)
    } else {
      _state.update { st ->
        st.copy(
          lastProfileRequestResult = msg,
          lastError = msg,
          lastUpdatedMs = System.currentTimeMillis(),
        )
      }
    }
    return msg
  }

  private fun handleConnectionError(message: String, scheduleRetry: Boolean) {
    _state.update { st ->
      st.copy(
        connectionState = PowerEngineConnectionState.CONNECTION_ERROR,
        statusMessage = message,
        lastError = message,
        telemetry = null,
        supportedProfiles = emptyList(),
        protocolVersion = null,
        lastUpdatedMs = System.currentTimeMillis(),
      )
    }
    if (scheduleRetry) {
      scheduleReconnect()
    }
  }

  private fun scheduleReconnect(baseDelayMs: Long = RECONNECT_BASE_DELAY_MS) {
    if (disposed.get() || !config.isConfigured || userDisconnected) return
    if (reconnectJob?.isActive == true) return
    val attempt = (_state.value.reconnectAttempt + 1).coerceAtMost(MAX_BACKOFF_STEP)
    val delayMs = (baseDelayMs * (1L shl (attempt - 1).coerceAtMost(4))).coerceAtMost(RECONNECT_MAX_DELAY_MS)
    _state.update { it.copy(reconnectAttempt = attempt) }
    reconnectJob = scope.launch {
      delay(delayMs)
      if (!disposed.get() && autoReconnectEnabled && !userDisconnected && activeClient == null) {
        connect(manual = false)
      }
    }
  }

  private fun startTelemetryLoop() {
    telemetryPollJob?.cancel()
    telemetryPollJob = scope.launch {
      while (!disposed.get() && activeClient != null) {
        delay(TELEMETRY_POLL_INTERVAL_MS)
        if (!disposed.get() && activeClient != null) {
          refreshTelemetry()
        }
      }
    }
  }

  private fun stopTelemetryLoop() {
    telemetryPollJob?.cancel()
    telemetryPollJob = null
  }

  private fun safeUnbind() {
    if (!isBound) return
    isBound = false
    runCatching { appContext.unbindService(serviceConnection) }
  }

  private fun registerPackageWatcherIfNeeded() {
    if (receiverRegistered || !config.isConfigured || disposed.get()) return
    val filter = IntentFilter().apply {
      addAction(Intent.ACTION_PACKAGE_ADDED)
      addAction(Intent.ACTION_PACKAGE_REPLACED)
      addAction(Intent.ACTION_PACKAGE_REMOVED)
      addDataScheme("package")
    }
    runCatching {
      ContextCompat.registerReceiver(
        appContext,
        packageReceiver,
        filter,
        ContextCompat.RECEIVER_NOT_EXPORTED,
      )
      receiverRegistered = true
    }.onFailure { err ->
      Log.w(TAG, "Unable to register package watcher for Power Engine", err)
    }
  }

  private fun unregisterPackageWatcher() {
    if (!receiverRegistered) return
    receiverRegistered = false
    runCatching { appContext.unregisterReceiver(packageReceiver) }
  }

  companion object {
    private const val TAG = "PowerEngineConnMgr"
    private const val RECONNECT_BASE_DELAY_MS = 2_000L
    private const val MISSING_PACKAGE_RETRY_MS = 15_000L
    private const val RECONNECT_MAX_DELAY_MS = 30_000L
    private const val TELEMETRY_POLL_INTERVAL_MS = 4_000L
    private const val MAX_BACKOFF_STEP = 10
  }
}
