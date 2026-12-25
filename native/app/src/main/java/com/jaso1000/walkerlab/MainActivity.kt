package com.jaso1000.walkerlab

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import com.jaso1000.walkerlab.ui.LocalTv
import com.jaso1000.walkerlab.ui.Root
import com.jaso1000.walkerlab.ui.Screen
import kotlin.math.roundToInt

/** On a TV everything is drawn a little smaller than Android's own size, so more fits on the screen. */
private const val TV_SCALE = 0.9f

class MainActivity : ComponentActivity() {
    private val app get() = (application as WalkerLabApp).state

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        if (!BuildConfig.TV) return
        // Here rather than in Compose, so menus (windows of their own) get it too.
        val c = base.resources.configuration
        applyOverrideConfiguration(Configuration().apply {
            fontScale = c.fontScale
            densityDpi = (c.densityDpi * TV_SCALE).roundToInt()
            screenWidthDp = (c.screenWidthDp / TV_SCALE).roundToInt()
            screenHeightDp = (c.screenHeightDp / TV_SCALE).roundToInt()
            smallestScreenWidthDp = (c.smallestScreenWidthDp / TV_SCALE).roundToInt()
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CompositionLocalProvider(LocalTv provides BuildConfig.TV) { Root(app) } }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (BuildConfig.TV && keyCode == KeyEvent.KEYCODE_SEARCH) { app.open.value = Screen.Search(voice = true); return true }
        return super.onKeyDown(keyCode, event)
    }
}
