package com.techomato.dailyboard

import android.app.Application
import com.techomato.dailyboard.app.AppStore
import com.techomato.dailyboard.app.UiState
import kotlinx.coroutines.MainScope

class DailyBoardApp : Application() {
    val platform by lazy { AndroidPlatform(this) }
    val store by lazy { AppStore(platform, MainScope()) }
    val ui by lazy { UiState() } // outlives the activity, so a rotation keeps your place
}
