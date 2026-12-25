package com.techomato.dailyboard.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.techomato.dailyboard.ui.*
import com.techomato.dailyboard.widgets.store

/** On Home when a newer Android build is out: says so and sends the person to the download page on the web app. */
@Composable
fun UpdateNotice() {
    val store = store
    val build = store.newBuild ?: return
    val uri = LocalUriHandler.current
    Card("Update available") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T("DailyBoard ${build.name} is out. Download it from ${store.downloadUrl.substringAfter("://")} and install it over this one. Your data stays.")
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Btn("Download", { runCatching { uri.openUri(store.downloadUrl) } }, Modifier.weight(1f))
                Btn("Later", { store.laterUpdate() }, Modifier.weight(1f), ghost = true)
            }
        }
    }
}

/** In Settings: look for an update now. Not shown where the app cannot update by download (the web). */
@Composable
fun UpdateCard() {
    val store = store
    if (!store.updatesOn) return
    val uri = LocalUriHandler.current
    val build = store.newBuild
    Card("App updates") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val line = build?.let { "DailyBoard ${it.name} is available." } ?: store.updateStatus
            if (line.isNotEmpty()) Note(line)
            if (build != null) Btn("Download the update", { runCatching { uri.openUri(store.downloadUrl) } }, Modifier.fillMaxWidth())
            Btn("Check for updates", { store.checkUpdate(manual = true) }, Modifier.fillMaxWidth(), ghost = true)
        }
    }
}
