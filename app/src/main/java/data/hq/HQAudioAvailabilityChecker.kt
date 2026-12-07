package data.hq

import domain.hq.HqConnectionTestResult
import domain.hq.HqProviderConnectionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Checks whether optional HQ Audio (JioSaavn) is eligible to run right now, and performs
 * on-demand connection probes for the Settings screen.
 */
class HQAudioAvailabilityChecker(
    private val searchRepository: JioSaavnSearchRepository,
    private val isSignedInProvider: () -> Boolean,
    private val isHqEnabledProvider: () -> Boolean,
    private val isNetworkOnlineProvider: () -> Boolean
) {

    data class EligibilityCheck(
        val allowed: Boolean,
        val status: HqProviderConnectionStatus,
        val reason: String
    )

    fun checkCurrentEligibility(): EligibilityCheck {
        if (!isSignedInProvider()) {
            return EligibilityCheck(
                allowed = false,
                status = HqProviderConnectionStatus.LOCKED_GUEST,
                reason = "Sign in required for optional HQ Audio."
            )
        }
        if (!isHqEnabledProvider()) {
            return EligibilityCheck(
                allowed = false,
                status = HqProviderConnectionStatus.DISABLED,
                reason = "HQ Audio (JioSaavn) is turned off."
            )
        }
        if (!isNetworkOnlineProvider()) {
            return EligibilityCheck(
                allowed = false,
                status = HqProviderConnectionStatus.OFFLINE,
                reason = "Device is offline."
            )
        }
        if (searchRepository.isInRateLimitCooldown()) {
            return EligibilityCheck(
                allowed = false,
                status = HqProviderConnectionStatus.RATE_LIMITED,
                reason = "JioSaavn provider is temporarily rate-limited; using default music source."
            )
        }
        if (searchRepository.isInOutageCooldown()) {
            return EligibilityCheck(
                allowed = false,
                status = HqProviderConnectionStatus.UNAVAILABLE,
                reason = "JioSaavn provider is temporarily unavailable; using default music source."
            )
        }
        return EligibilityCheck(
            allowed = true,
            status = HqProviderConnectionStatus.READY,
            reason = "HQ Audio provider ready."
        )
    }

    suspend fun testProviderConnection(): HqConnectionTestResult = withContext(Dispatchers.IO) {
        if (!isSignedInProvider()) {
            return@withContext HqConnectionTestResult(
                reachable = false,
                endpointHost = "",
                latencyMs = 0L,
                message = "Sign in to test and use optional HQ Audio."
            )
        }
        if (!isNetworkOnlineProvider()) {
            return@withContext HqConnectionTestResult(
                reachable = false,
                endpointHost = "",
                latencyMs = 0L,
                message = "No internet connection available."
            )
        }

        searchRepository.clearCooldowns()
        when (val response = searchRepository.searchSongs(
            query = CONNECTION_PROBE_QUERY,
            page = 1,
            limit = 2,
            bypassCache = true
        )) {
            is JioSaavnSearchRepository.SearchResponse.Success -> {
                val maxBitrate = response.tracks
                    .flatMap { it.downloadUrls }
                    .maxOfOrNull { it.bitrateKbps }
                val qualityNote = when {
                    maxBitrate != null && maxBitrate >= 320 ->
                        "Connected (${response.latencyMs} ms) • Verified up to 320 kbps AAC available"
                    maxBitrate != null && maxBitrate > 0 ->
                        "Connected (${response.latencyMs} ms) • Verified up to $maxBitrate kbps available"
                    else ->
                        "Connected (${response.latencyMs} ms) • Provider responded"
                }
                HqConnectionTestResult(
                    reachable = true,
                    endpointHost = response.endpointHost,
                    latencyMs = response.latencyMs,
                    httpStatusCode = 200,
                    verifiedMaxBitrateKbps = maxBitrate,
                    message = qualityNote
                )
            }

            is JioSaavnSearchRepository.SearchResponse.Failure -> {
                HqConnectionTestResult(
                    reachable = false,
                    endpointHost = "",
                    latencyMs = 0L,
                    httpStatusCode = response.httpStatusCode,
                    message = response.message
                )
            }
        }
    }

    companion object {
        private const val CONNECTION_PROBE_QUERY = "Kesariya Arijit Singh"
    }
}
