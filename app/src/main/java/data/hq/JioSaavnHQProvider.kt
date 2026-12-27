package data.hq

import domain.hq.HqAudioSettings
import domain.hq.HqConnectionTestResult
import domain.hq.HqProviderConnectionStatus
import domain.hq.HqProviderStatusState
import domain.hq.HqResolutionDecision
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient

/**
 * Top-level facade for the optional JioSaavn HQ (up to 320 kbps) audio provider in MAYUR.
 */
class JioSaavnHQProvider(
    private val isSignedInProvider: () -> Boolean,
    private val isNetworkOnlineProvider: () -> Boolean,
    okHttpClient: OkHttpClient = JioSaavnSearchRepository.defaultClient(),
    baseUrls: List<String> = JioSaavnSearchRepository.DEFAULT_BASE_URLS,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    allowPrivateHostsForTests: Boolean = false,
    rightsPolicy: HqDownloadRightsPolicy = HqDownloadRightsPolicy.DEFAULT_STRICT_POLICY
) {

    private val _settings = MutableStateFlow(HqAudioSettings.DEFAULT)
    val settings: StateFlow<HqAudioSettings> = _settings.asStateFlow()

    private val _statusState = MutableStateFlow(HqProviderStatusState())
    val statusState: StateFlow<HqProviderStatusState> = _statusState.asStateFlow()

    val searchRepository = JioSaavnSearchRepository(
        okHttpClient = okHttpClient,
        baseUrls = baseUrls,
        clockMs = clockMs,
        allowPrivateHostsForTests = allowPrivateHostsForTests
    )

    val metadataRepository = JioSaavnMetadataRepository(
        okHttpClient = okHttpClient,
        baseUrls = baseUrls,
        clockMs = clockMs,
        allowPrivateHostsForTests = allowPrivateHostsForTests
    )

    val catalogRepository = JioSaavnCatalogRepository(
        okHttpClient = okHttpClient,
        baseUrls = baseUrls,
        clockMs = clockMs,
        allowPrivateHostsForTests = allowPrivateHostsForTests
    )

    val availabilityChecker = HQAudioAvailabilityChecker(
        searchRepository = searchRepository,
        isSignedInProvider = isSignedInProvider,
        isHqEnabledProvider = { _settings.value.enabled },
        isNetworkOnlineProvider = isNetworkOnlineProvider
    )

    val streamResolver = JioSaavnStreamResolver(
        metadataRepository = metadataRepository,
        okHttpClient = okHttpClient,
        clockMs = clockMs,
        allowPrivateHostsForTests = allowPrivateHostsForTests
    )

    val fallbackManager = HQAudioFallbackManager(
        availabilityChecker = availabilityChecker,
        searchRepository = searchRepository,
        metadataRepository = metadataRepository,
        streamResolver = streamResolver,
        clockMs = clockMs,
        onResolutionTelemetry = ::handleResolutionTelemetry
    )

    val downloadManager = JioSaavnDownloadManager(
        availabilityChecker = availabilityChecker,
        fallbackManager = fallbackManager,
        isSignedInProvider = isSignedInProvider,
        rightsPolicy = rightsPolicy
    )

    fun syncState(persistedSettings: HqAudioSettings, isSignedIn: Boolean) {
        val effectiveEnabled = isSignedIn && persistedSettings.enabled
        _settings.value = HqAudioSettings(enabled = effectiveEnabled)
        refreshStatusBanner(isSignedIn = isSignedIn, enabled = effectiveEnabled)
    }

    fun disableForGuestSession() {
        _settings.value = HqAudioSettings.DEFAULT
        fallbackManager.clearCaches()
        catalogRepository.clearCache()
        searchRepository.clearCooldowns()
        _statusState.value = HqProviderStatusState(
            status = HqProviderConnectionStatus.LOCKED_GUEST,
            statusDetail = "Sign in to enable optional HQ Audio (JioSaavn). Your default music source remains active."
        )
    }

    suspend fun testProviderConnection(): HqConnectionTestResult {
        _statusState.update {
            it.copy(
                status = HqProviderConnectionStatus.TESTING,
                statusDetail = "Testing connection to JioSaavn HQ provider…",
                isTestingConnection = true
            )
        }
        val result = availabilityChecker.testProviderConnection()
        val now = clockMs()
        _statusState.update { prev ->
            val newStatus = when {
                !isSignedInProvider() -> HqProviderConnectionStatus.LOCKED_GUEST
                result.reachable -> HqProviderConnectionStatus.CONNECTED
                result.httpStatusCode == 429 -> HqProviderConnectionStatus.RATE_LIMITED
                !isNetworkOnlineProvider() -> HqProviderConnectionStatus.OFFLINE
                else -> HqProviderConnectionStatus.UNAVAILABLE
            }
            prev.copy(
                status = newStatus,
                statusDetail = result.message,
                lastCheckedAtMs = now,
                lastLatencyMs = result.latencyMs.takeIf { result.reachable },
                verifiedMaxBitrateKbps = result.verifiedMaxBitrateKbps ?: prev.verifiedMaxBitrateKbps,
                activeEndpointHost = result.endpointHost.takeIf { it.isNotBlank() } ?: prev.activeEndpointHost,
                isTestingConnection = false
            )
        }
        return result
    }

    private fun handleResolutionTelemetry(decision: HqResolutionDecision) {
        when (decision) {
            is HqResolutionDecision.BypassToPrimary -> {
                _statusState.update {
                    it.copy(
                        lastActiveSourceLabel = "Default provider",
                        lastVerifiedQualityLabel = null
                    )
                }
            }
            is HqResolutionDecision.UseJioSaavnHq -> {
                val qualityText = if (decision.isVerified320Kbps) {
                    "AAC • 320 kbps (Verified)"
                } else {
                    "AAC • ${decision.verifiedBitrateKbps} kbps (Verified)"
                }
                _statusState.update {
                    it.copy(
                        status = HqProviderConnectionStatus.CONNECTED,
                        statusDetail = "Active • Streaming $qualityText",
                        verifiedMaxBitrateKbps = maxOf(it.verifiedMaxBitrateKbps ?: 0, decision.verifiedBitrateKbps),
                        lastActiveSourceLabel = decision.resolvedStream.providerName,
                        lastVerifiedQualityLabel = qualityText
                    )
                }
            }
            is HqResolutionDecision.FallbackToPrimary -> {
                val nextStatus = when {
                    decision.httpStatusCode == 429 || searchRepository.isInRateLimitCooldown() ->
                        HqProviderConnectionStatus.RATE_LIMITED
                    searchRepository.isInOutageCooldown() ->
                        HqProviderConnectionStatus.UNAVAILABLE
                    !isNetworkOnlineProvider() ->
                        HqProviderConnectionStatus.OFFLINE
                    else ->
                        HqProviderConnectionStatus.READY
                }
                _statusState.update {
                    it.copy(
                        status = nextStatus,
                        statusDetail = decision.reason,
                        lastActiveSourceLabel = "Default provider (HQ fallback)",
                        lastVerifiedQualityLabel = null
                    )
                }
            }
        }
    }

    private fun refreshStatusBanner(isSignedIn: Boolean, enabled: Boolean) {
        _statusState.update { prev ->
            when {
                !isSignedIn -> prev.copy(
                    status = HqProviderConnectionStatus.LOCKED_GUEST,
                    statusDetail = "Sign in to enable optional HQ Audio (JioSaavn).",
                    isTestingConnection = false
                )
                !enabled -> prev.copy(
                    status = HqProviderConnectionStatus.DISABLED,
                    statusDetail = "HQ Audio is off. Using your default music source.",
                    lastActiveSourceLabel = null,
                    lastVerifiedQualityLabel = null,
                    isTestingConnection = false
                )
                !isNetworkOnlineProvider() -> prev.copy(
                    status = HqProviderConnectionStatus.OFFLINE,
                    statusDetail = "Offline. Will use HQ Audio when back online.",
                    isTestingConnection = false
                )
                else -> prev.copy(
                    status = if (prev.status == HqProviderConnectionStatus.CONNECTED) {
                        HqProviderConnectionStatus.CONNECTED
                    } else {
                        HqProviderConnectionStatus.READY
                    },
                    statusDetail = if (prev.status == HqProviderConnectionStatus.CONNECTED && prev.lastVerifiedQualityLabel != null) {
                        "Active • ${prev.lastVerifiedQualityLabel}"
                    } else {
                        "Enabled • Prefers verified HQ streams with automatic fallback."
                    },
                    isTestingConnection = false
                )
            }
        }
    }
}
