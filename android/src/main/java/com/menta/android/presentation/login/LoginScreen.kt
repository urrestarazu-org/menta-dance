package com.menta.android.presentation.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.menta.android.R
import com.menta.android.presentation.link.rememberPrivacyPolicyOpener
import com.menta.android.presentation.session.SessionNotice

/** Stateful entry point: owns the ViewModel and forwards the signed-in event to [onSignedIn]. */
@Composable
fun LoginRoute(
    notice: SessionNotice?,
    onSignedIn: () -> Unit,
    viewModel: LoginViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.signedIn.collect { onSignedIn() } }

    LoginScreen(
        uiState = uiState,
        notice = notice,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSubmit = viewModel::onSubmit,
        onOpenPrivacyPolicy = rememberPrivacyPolicyOpener(),
    )
}

@Composable
fun LoginScreen(
    uiState: LoginUiState,
    notice: SessionNotice?,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
) {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = stringResource(R.string.login_title), style = MaterialTheme.typography.headlineMedium)
            notice?.let {
                Spacer(modifier = Modifier.height(12.dp))
                Text(text = it.message(), style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(modifier = Modifier.height(24.dp))

            OutlinedTextField(
                value = uiState.email,
                onValueChange = onEmailChange,
                label = { Text(stringResource(R.string.login_email_label)) },
                isError = uiState.emailRequired,
                supportingText = if (uiState.emailRequired) {
                    { Text(stringResource(R.string.login_email_required)) }
                } else {
                    null
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = uiState.password,
                onValueChange = onPasswordChange,
                label = { Text(stringResource(R.string.login_password_label)) },
                isError = uiState.passwordRequired,
                supportingText = if (uiState.passwordRequired) {
                    { Text(stringResource(R.string.login_password_required)) }
                } else {
                    null
                },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )

            uiState.error?.let { error ->
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = error.message(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onSubmit,
                enabled = !uiState.isLoading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (uiState.isLoading) {
                    CircularProgressIndicator(modifier = Modifier.height(20.dp))
                } else {
                    Text(stringResource(R.string.login_submit))
                }
            }

            // Material3 TextButton keeps the 48dp minimum touch target; its text is the accessible name.
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = onOpenPrivacyPolicy) {
                Text(stringResource(R.string.privacy_policy_link))
            }
        }
    }
}

@Composable
private fun LoginError.message(): String = when (this) {
    LoginError.InvalidCredentials -> stringResource(R.string.login_error_invalid_credentials)
    LoginError.AccountLocked -> stringResource(R.string.login_error_account_locked)
    is LoginError.RateLimited ->
        if (retryAfterSeconds != null) {
            pluralStringResource(R.plurals.login_error_rate_limited, retryAfterSeconds.toInt(), retryAfterSeconds.toInt())
        } else {
            stringResource(R.string.login_error_rate_limited_unknown)
        }
    LoginError.Unavailable -> stringResource(R.string.login_error_unavailable)
    LoginError.StudentsOnly -> stringResource(R.string.login_error_students_only)
}

@Composable
private fun SessionNotice.message(): String = when (this) {
    SessionNotice.SessionExpired -> stringResource(R.string.notice_session_expired)
    SessionNotice.ResumeRejected -> stringResource(R.string.notice_resume_rejected)
    SessionNotice.ResumeUnavailable -> stringResource(R.string.notice_resume_unavailable)
    SessionNotice.StudentsOnly -> stringResource(R.string.login_error_students_only)
}
