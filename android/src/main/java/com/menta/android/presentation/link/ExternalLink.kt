package com.menta.android.presentation.link

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import com.menta.android.BuildConfig
import com.menta.android.R

/**
 * Starts [url] through [start] and reports whether something handled it.
 * Only [ActivityNotFoundException] (no browser installed) is absorbed; any other failure propagates.
 */
fun openExternalLink(url: String, start: (String) -> Unit): Boolean =
    try {
        start(url)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

/**
 * Returns an action that opens the privacy policy in the system browser (no WebView, no permission).
 * If no browser can handle it, a short toast is shown instead of crashing.
 */
@Composable
fun rememberPrivacyPolicyOpener(): () -> Unit {
    val context = LocalContext.current
    return remember(context) {
        {
            val opened = openExternalLink(BuildConfig.PRIVACY_POLICY_URL) { url -> context.startBrowser(url) }
            if (!opened) {
                Toast.makeText(context, R.string.privacy_policy_no_browser, Toast.LENGTH_LONG).show()
            }
        }
    }
}

private fun Context.startBrowser(url: String) {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri())
    // A non-Activity context (e.g. an application context) cannot start an activity without a new task.
    if (this !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(intent)
}
