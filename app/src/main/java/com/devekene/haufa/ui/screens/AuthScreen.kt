package com.devekene.haufa.ui.screens

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.devekene.haufa.R
import com.devekene.haufa.data.remote.PhoneAuthHelper
import com.devekene.haufa.data.remote.PhoneVerificationState
import com.devekene.haufa.data.remote.attemptAutoSignIn
import com.devekene.haufa.data.remote.onGoogleSignInClicked
import com.devekene.haufa.ui.theme.HaufaBlueContainer
import com.devekene.haufa.ui.theme.HaufaBluePrimary
import com.devekene.haufa.ui.theme.HaufaOnlineGreen
import com.devekene.haufa.ui.theme.HaufaOutline
import com.devekene.haufa.ui.theme.HaufaTextSecondary
import com.devekene.haufa.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var isGoogleLoading by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    var showPhoneAuth by remember { mutableStateOf(false) }
    var countryCode by remember { mutableStateOf("+1") }
    var phoneInput by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }
    var phoneState by remember { mutableStateOf<PhoneVerificationState>(PhoneVerificationState.Idle) }
    var resendSeconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = {},
            scope = scope
        )
    }

    LaunchedEffect(resendSeconds) {
        if (resendSeconds > 0) {
            delay(1000L)
            resendSeconds -= 1
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White),
        color = Color.White
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_haufa_handshake_1796254381116),
                    contentDescription = "Haufa handshake logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(24.dp))
                )

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = stringResource(R.string.welcome_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = HaufaBluePrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = stringResource(R.string.welcome_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = HaufaTextSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(16.dp))

                Surface(
                    shape = CircleShape,
                    color = HaufaBlueContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = "End-to-end encrypted",
                            tint = HaufaBluePrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "ECDH + AES-256-GCM End-to-End Encryption",
                            style = MaterialTheme.typography.labelMedium,
                            color = HaufaBluePrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                // Primary Google Sign-In via Credential Manager
                Button(
                    onClick = {
                        authError = null
                        isGoogleLoading = true
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            onAuthSuccess = {
                                isGoogleLoading = false
                                onAuthSuccess()
                            },
                            onAuthError = { msg ->
                                isGoogleLoading = false
                                authError = msg
                            },
                            scope = scope,
                            onAuthCancelled = {
                                isGoogleLoading = false
                            }
                        )
                    },
                    enabled = !isGoogleLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("google_sign_in_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HaufaBluePrimary,
                        contentColor = Color.White
                    )
                ) {
                    if (isGoogleLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = Color.White,
                            strokeWidth = 2.5.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Signing in...", style = MaterialTheme.typography.labelLarge)
                    } else {
                        Text(
                            text = stringResource(R.string.sign_in_google),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                if (authError != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF2F2)),
                        border = BorderStroke(1.dp, Color(0xFFFECACA)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = authError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFB91C1C),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f), color = HaufaOutline)
                    Text(
                        text = "  OR  ",
                        style = MaterialTheme.typography.labelSmall,
                        color = HaufaTextSecondary
                    )
                    HorizontalDivider(modifier = Modifier.weight(1f), color = HaufaOutline)
                }

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedButton(
                    onClick = { showPhoneAuth = !showPhoneAuth },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("toggle_phone_auth_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, HaufaBluePrimary)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Phone,
                        contentDescription = "Phone authentication",
                        tint = HaufaBluePrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (showPhoneAuth) "Hide Phone Number Sign-In" else "Verify with Phone Number (OTP)",
                        color = HaufaBluePrimary
                    )
                }

                AnimatedVisibility(visible = showPhoneAuth) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                        border = BorderStroke(1.dp, HaufaOutline)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Phone Number Verification",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Enter your phone number to receive a 6-digit SMS verification code.",
                                style = MaterialTheme.typography.bodySmall,
                                color = HaufaTextSecondary
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = countryCode,
                                    onValueChange = { countryCode = it.take(5) },
                                    label = { Text("Code") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                    modifier = Modifier
                                        .width(92.dp)
                                        .testTag("country_code_input")
                                )
                                OutlinedTextField(
                                    value = phoneInput,
                                    onValueChange = { phoneInput = it.filter { ch -> ch.isDigit() }.take(15) },
                                    label = { Text("Phone number") },
                                    placeholder = { Text("5551234567") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("phone_number_input")
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            val state = phoneState
                            if (state is PhoneVerificationState.Idle ||
                                state is PhoneVerificationState.Error ||
                                state is PhoneVerificationState.SendingCode
                            ) {
                                Button(
                                    onClick = {
                                        val activity = context as? Activity
                                        if (activity != null) {
                                            PhoneAuthHelper.startPhoneVerification(
                                                activity = activity,
                                                phoneNumber = "$countryCode$phoneInput",
                                                onStateChanged = { newState ->
                                                    phoneState = newState
                                                    if (newState is PhoneVerificationState.CodeSent) {
                                                        resendSeconds = 60
                                                    }
                                                },
                                                onAutoSignedIn = onAuthSuccess
                                            )
                                        }
                                    },
                                    enabled = state !is PhoneVerificationState.SendingCode && phoneInput.length >= 6,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("send_otp_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    if (state is PhoneVerificationState.SendingCode) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            color = Color.White,
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Sending SMS code...")
                                    } else {
                                        Icon(Icons.Filled.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Send OTP Code")
                                    }
                                }
                            }

                            if (state is PhoneVerificationState.CodeSent || state is PhoneVerificationState.VerifyingOtp) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Surface(
                                    color = HaufaBlueContainer,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "OTP sent to $countryCode$phoneInput. Enter the 6-digit code below.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HaufaBluePrimary,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                OutlinedTextField(
                                    value = otpCode,
                                    onValueChange = { otpCode = it.filter { ch -> ch.isDigit() }.take(6) },
                                    label = { Text("6-digit OTP code") },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = JetBrainsMonoFamily
                                    ),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("otp_code_input")
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                val sentState = state as? PhoneVerificationState.CodeSent
                                Button(
                                    onClick = {
                                        if (sentState != null) {
                                            phoneState = PhoneVerificationState.VerifyingOtp
                                            scope.launch {
                                                PhoneAuthHelper.verifyOtpCode(sentState.verificationId, otpCode)
                                                    .onSuccess {
                                                        phoneState = PhoneVerificationState.Verified
                                                        onAuthSuccess()
                                                    }
                                                    .onFailure { e ->
                                                        phoneState = PhoneVerificationState.Error(
                                                            e.localizedMessage ?: "Invalid OTP code"
                                                        )
                                                    }
                                            }
                                        }
                                    },
                                    enabled = state !is PhoneVerificationState.VerifyingOtp && otpCode.length == 6,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("verify_otp_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    if (state is PhoneVerificationState.VerifyingOtp) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            color = Color.White,
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Verifying OTP...")
                                    } else {
                                        Text("Verify & Continue")
                                    }
                                }

                                if (sentState != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TextButton(
                                            onClick = { phoneState = PhoneVerificationState.Idle },
                                            modifier = Modifier.testTag("change_phone_button")
                                        ) {
                                            Text("Change number")
                                        }
                                        TextButton(
                                            onClick = {
                                                val activity = context as? Activity ?: return@TextButton
                                                PhoneAuthHelper.startPhoneVerification(
                                                    activity = activity,
                                                    phoneNumber = "$countryCode$phoneInput",
                                                    resendToken = sentState.resendToken,
                                                    onStateChanged = { newState ->
                                                        phoneState = newState
                                                        if (newState is PhoneVerificationState.CodeSent) {
                                                            resendSeconds = 60
                                                        }
                                                    },
                                                    onAutoSignedIn = onAuthSuccess
                                                )
                                            },
                                            enabled = resendSeconds == 0,
                                            modifier = Modifier.testTag("resend_otp_button")
                                        ) {
                                            Text(
                                                if (resendSeconds > 0) "Resend in ${resendSeconds}s"
                                                else "Resend code"
                                            )
                                        }
                                    }
                                }
                            }

                            if (state is PhoneVerificationState.Verified) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = "Verified",
                                        tint = HaufaOnlineGreen
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Phone number verified!",
                                        color = HaufaOnlineGreen,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }

                            if (state is PhoneVerificationState.Error) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFB91C1C)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
