package ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WbCloudy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import domain.auth.FeatureSignInPromptState
import domain.auth.RestrictedFeature

private val PromptSurface = Color(0xFF141B24)
private val PromptBorder = Color(0xFF283648)
private val PromptTeal = Color(0xFF00C2A8)
private val PromptGold = Color(0xFFFFC857)
private val PromptMuted = Color(0xFF9FB0C4)

/**
 * Polished MAYUR sign-in prompt displayed when a Guest Mode user taps one of the
 * 5 account-gated features. Never interrupts active audio or video playback.
 */
@Composable
fun FeatureSignInPromptDialog(
    prompt: FeatureSignInPromptState,
    isAuthBusy: Boolean = false,
    onContinueWithGoogle: () -> Unit,
    onSignInWithEmail: () -> Unit,
    onCreateAccount: () -> Unit,
    onDismiss: () -> Unit
) {
    val featureIcon = when {
        prompt.customDisplayName?.contains("HQ Audio", ignoreCase = true) == true -> Icons.Rounded.HighQuality
        prompt.customDisplayName?.contains("Internet Activity", ignoreCase = true) == true -> Icons.Rounded.Security
        else -> featureIconFor(prompt.feature)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = true)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("feature_signin_prompt_dialog"),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = PromptSurface),
            border = BorderStroke(1.dp, PromptBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    PromptTeal.copy(alpha = 0.25f),
                                    PromptGold.copy(alpha = 0.22f)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = featureIcon,
                        contentDescription = prompt.customDisplayName ?: prompt.feature.displayName,
                        tint = PromptGold,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = PromptTeal.copy(alpha = 0.14f),
                    border = BorderStroke(0.75.dp, PromptTeal.copy(alpha = 0.32f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = PromptTeal,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "MAYUR Account Feature",
                            fontFamily = PlusJakartaFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = PromptTeal
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = prompt.customTitle ?: prompt.feature.promptTitle,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = prompt.customMessage ?: prompt.feature.promptMessage,
                    fontFamily = PlusJakartaFontFamily,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = PromptMuted,
                    textAlign = TextAlign.Center
                )

                if (!prompt.detailNote.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = prompt.detailNote,
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = PromptGold.copy(alpha = 0.92f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // 1. Continue with Google
                Button(
                    onClick = onContinueWithGoogle,
                    enabled = !isAuthBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("feature_signin_google_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF101820)
                    )
                ) {
                    if (isAuthBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF101820)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = Color(0xFF0B8A79),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Continue with Google",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 2. Sign in with Email
                Button(
                    onClick = onSignInWithEmail,
                    enabled = !isAuthBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("feature_signin_email_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PromptTeal,
                        contentColor = Color(0xFF04221E)
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Email,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Sign in with Email",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 3. Create Account
                OutlinedButton(
                    onClick = onCreateAccount,
                    enabled = !isAuthBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("feature_signin_create_account_button"),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, PromptTeal.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PersonAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Create Account",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // 4. Not Now
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("feature_signin_not_now_button")
                ) {
                    Text(
                        text = "Not Now",
                        fontFamily = PlusJakartaFontFamily,
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.labelLarge,
                        color = PromptMuted
                    )
                }
            }
        }
    }
}

private fun featureIconFor(feature: RestrictedFeature): ImageVector = when (feature) {
    RestrictedFeature.VIRTUAL_PET -> Icons.Rounded.Pets
    RestrictedFeature.ONLINE_AUDIO_DOWNLOAD -> Icons.Rounded.CloudDownload
    RestrictedFeature.AMBIENT_WEATHER -> Icons.Rounded.WbCloudy
    RestrictedFeature.FESTIVAL_ATMOSPHERE -> Icons.Rounded.Celebration
    RestrictedFeature.SEEKBAR_CUSTOMIZATION -> Icons.Rounded.GraphicEq
}
