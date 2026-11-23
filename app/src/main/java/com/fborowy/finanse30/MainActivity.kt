package com.fborowy.finanse30

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import com.fborowy.finanse30.ui.FinanseNavHost
import com.fborowy.finanse30.ui.theme.Finanse30Theme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Finanse30Theme {
                val focusManager = LocalFocusManager.current
                // A tap that nothing else handles (buttons, fields and scrolling consume theirs)
                // clears focus, which hides the keyboard.
                Box(Modifier.pointerInput(Unit) { detectTapGestures(onTap = { focusManager.clearFocus() }) }) {
                    FinanseNavHost()
                }
            }
        }
    }
}
