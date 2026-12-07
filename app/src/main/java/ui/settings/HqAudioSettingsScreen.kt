package ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import com.example.viewmodel.SonoraViewModel
import domain.hq.HqAudioSettings
import domain.hq.HqConnectionTestResult
import domain.hq.HqProviderConnectionStatus
import domain.hq.HqProviderStatusState
import domain.hq.JioSaavnLegalNotice
import ui.theme.EditorialColors
import ui.theme.LocalEditorialColors

@Composable
fun HqAudioSettingsScreen(
    viewModel: SonoraViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val authSession by viewModel.authSessionState.collectAsState()
    val hqSettings by viewModel.hqAudioSettings.collectAsState()
    val statusState by viewModel.hqProviderStatus.collectAsState()
    val testResult by viewModel.hqConnectionTestResult.collectAsState()

    HqAudioSettingsContent(
        isSignedIn = authSession.isSignedIn,
        settings = hqSettings,
        statusState = statusState,
        testResult = testResult,
        onToggleEnabled = { desired -> viewModel.setHqAudioEnabled(desired) },
        onRequestSignIn = {
            viewModel.requestHqAudioAccess("Sign in to enable optional HQ Audio (JioSaavn).")
        },
        onTestConnection = { viewModel.testHqProviderConnection() },
        onBack = onBack,
        modifier = modifier
    )
}

@Composable
fun HqAudioSettingsContent(
    isSignedIn: Boolean,
    settings: HqAudioSettings,
    statusState: HqProviderStatusState,
    testResult: HqConnectionTestResult?,
    onToggleEnabled: (Boolean) -> Unit,
    onRequestSignIn: () -> Unit,
    onTestConnection: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val colors = LocalEditorialColors.current
    val effectiveEnabled = isSignedIn && settings.enabled

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.backgroundBrush)
            .statusBarsPadding()
            .testTag("hq_audio_settings_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("hq_audio_settings_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(id = R.string.hq_audio_back_desc),
                        tint = colors.textPrimary
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(id = R.string.hq_audio_title),
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = colors.textPrimary
                    )
                    Text(
                        text = stringResource(id = R.string.hq_audio_subtitle_optional),
                        fontFamily = PlusJakartaFontFamily,
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .testTag("hq_audio_settings_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (!isSignedIn) {
                    item(key = "hq_guest_lock_banner") {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = colors.accentStrong.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, colors.accentStrong.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .clickable(onClick = onRequestSignIn)
                                .testTag("hq_audio_guest_lock_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(colors.accentStrong.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = stringResource(id = R.string.hq_audio_locked_desc),
                                        tint = colors.accentStrong,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(id = R.string.hq_audio_guest_locked_title),
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = colors.textPrimary
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = stringResource(id = R.string.hq_audio_guest_locked_body),
                                        fontFamily = PlusJakartaFontFamily,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "hq_enable_card") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surface,
                        border = BorderStroke(0.75.dp, colors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hq_audio_toggle_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        if (!isSignedIn) {
                                            onRequestSignIn()
                                        } else {
                                            onToggleEnabled(!effectiveEnabled)
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(colors.accentPill),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isSignedIn) Icons.Rounded.HighQuality else Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = colors.onAccentPill,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(id = R.string.hq_audio_title),
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = colors.textPrimary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (!isSignedIn) {
                                            stringResource(id = R.string.hq_audio_locked_status_short)
                                        } else if (effectiveEnabled) {
                                            stringResource(id = R.string.hq_audio_enabled_status_short)
                                        } else {
                                            stringResource(id = R.string.hq_audio_disabled_status_short)
                                        },
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.sp,
                                        color = if (effectiveEnabled) colors.accentStrong else colors.textSecondary
                                    )
                                }
                                Switch(
                                    checked = effectiveEnabled,
                                    onCheckedChange = { checked ->
                                        if (!isSignedIn) {
                                            onRequestSignIn()
                                        } else {
                                            onToggleEnabled(checked)
                                        }
                                    },
                                    modifier = Modifier.testTag("hq_audio_enable_switch"),
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = colors.onAccentStrong,
                                        checkedTrackColor = colors.accentStrong
                                    )
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(color = colors.cardBorder)
                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = stringResource(id = R.string.hq_audio_description),
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = colors.textSecondary
                            )
                        }
                    }
                }

                item(key = "hq_status_card") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surface,
                        border = BorderStroke(0.75.dp, colors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hq_audio_status_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.NetworkCheck,
                                        contentDescription = null,
                                        tint = colors.accentStrong,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(id = R.string.hq_audio_connection_status_header),
                                        fontFamily = OutfitFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.5.sp,
                                        color = colors.textPrimary
                                    )
                                }

                                val (badgeColor, badgeTextColor) = when (statusState.status) {
                                    HqProviderConnectionStatus.CONNECTED ->
                                        Color(0xFF14B8A6).copy(alpha = 0.18f) to Color(0xFF2DD4BF)
                                    HqProviderConnectionStatus.READY ->
                                        colors.accentPill to colors.onAccentPill
                                    HqProviderConnectionStatus.RATE_LIMITED,
                                    HqProviderConnectionStatus.UNAVAILABLE ->
                                        Color(0xFFF59E0B).copy(alpha = 0.18f) to Color(0xFFFBBF24)
                                    HqProviderConnectionStatus.OFFLINE ->
                                        Color(0xFFEF4444).copy(alpha = 0.16f) to Color(0xFFF87171)
                                    else ->
                                        colors.surfaceTinted to colors.textSecondary
                                }

                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = badgeColor
                                ) {
                                    Text(
                                        text = statusState.status.label,
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp,
                                        color = badgeTextColor,
                                        modifier = Modifier
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                            .testTag("hq_audio_status_badge")
                                    )
                                }
                            }

                            Text(
                                text = statusState.statusDetail,
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = colors.textSecondary
                            )

                            if (!statusState.lastActiveSourceLabel.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.surfaceTinted,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = stringResource(id = R.string.hq_audio_last_source_label),
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 11.5.sp,
                                            color = colors.textMuted
                                        )
                                        Text(
                                            text = statusState.lastVerifiedQualityLabel
                                                ?.let { "${statusState.lastActiveSourceLabel} • $it" }
                                                ?: statusState.lastActiveSourceLabel,
                                            fontFamily = PlusJakartaFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.5.sp,
                                            color = colors.textPrimary
                                        )
                                    }
                                }
                            }

                            testResult?.let { result ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (result.reachable) {
                                        Color(0xFF14B8A6).copy(alpha = 0.12f)
                                    } else {
                                        Color(0xFFF59E0B).copy(alpha = 0.12f)
                                    },
                                    border = BorderStroke(
                                        0.75.dp,
                                        if (result.reachable) Color(0xFF14B8A6).copy(alpha = 0.35f) else Color(0xFFF59E0B).copy(alpha = 0.35f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("hq_audio_test_result_card")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (result.reachable) Icons.Rounded.CheckCircle else Icons.Rounded.CloudOff,
                                            contentDescription = null,
                                            tint = if (result.reachable) Color(0xFF2DD4BF) else Color(0xFFFBBF24),
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = result.message,
                                            fontFamily = PlusJakartaFontFamily,
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            color = colors.textPrimary
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    if (!isSignedIn) onRequestSignIn() else onTestConnection()
                                },
                                enabled = !statusState.isTestingConnection,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("hq_audio_test_connection_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accentStrong,
                                    contentColor = colors.onAccentStrong
                                )
                            ) {
                                if (statusState.isTestingConnection) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.onAccentStrong
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(id = R.string.hq_audio_testing_connection),
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isSignedIn) Icons.Rounded.NetworkCheck else Icons.Rounded.Lock,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(id = R.string.hq_audio_test_connection_cta),
                                        fontFamily = PlusJakartaFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "hq_quality_info_card") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surface,
                        border = BorderStroke(0.75.dp, colors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hq_audio_quality_info_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = colors.accentStrong,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(id = R.string.hq_audio_quality_info_header),
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    color = colors.textPrimary
                                )
                            }

                            QualityInfoBullet(
                                icon = Icons.Rounded.VerifiedUser,
                                text = stringResource(id = R.string.hq_audio_quality_bullet_verified),
                                colors = colors
                            )
                            QualityInfoBullet(
                                icon = Icons.Rounded.Info,
                                text = stringResource(id = R.string.hq_audio_quality_bullet_matching),
                                colors = colors
                            )
                            QualityInfoBullet(
                                icon = Icons.Rounded.WarningAmber,
                                text = JioSaavnLegalNotice.DOWNLOAD_RIGHTS_NOTICE,
                                colors = colors
                            )
                        }
                    }
                }

                item(key = "hq_license_card") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surfaceTinted,
                        border = BorderStroke(0.75.dp, colors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hq_audio_license_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Gavel,
                                    contentDescription = null,
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(id = R.string.hq_audio_license_header),
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = colors.textPrimary
                                )
                            }
                            Text(
                                text = "${JioSaavnLegalNotice.REPOSITORY_NAME} • ${JioSaavnLegalNotice.COPYRIGHT_NOTICE}",
                                fontFamily = PlusJakartaFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = colors.textSecondary
                            )
                            Text(
                                text = JioSaavnLegalNotice.DISCLAIMER,
                                fontFamily = PlusJakartaFontFamily,
                                fontSize = 11.5.sp,
                                lineHeight = 16.5.sp,
                                color = colors.textMuted
                            )
                        }
                    }
                }

                item(key = "hq_bottom_spacer") {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun QualityInfoBullet(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    colors: EditorialColors
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(15.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            fontFamily = PlusJakartaFontFamily,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = colors.textSecondary
        )
    }
}
