package com.example.herdmanagementmobile.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent

/**
 * Otwiera stronę w karcie przeglądarki systemowej (Custom Tabs). Logowanie OAuth musi
 * odbywać się w przeglądarce, a nie w WebView — aplikacja nie ma wtedy dostępu do
 * wpisywanego hasła, a rolnik widzi prawdziwy adres serwera logowania.
 */
fun Context.openInCustomTab(uri: Uri) {
    try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, uri)
    } catch (_: ActivityNotFoundException) {
        openInBrowser(uri.toString())
    }
}

fun Context.openInBrowser(url: String) {
    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
