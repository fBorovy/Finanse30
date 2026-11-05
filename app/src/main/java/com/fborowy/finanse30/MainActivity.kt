package com.fborowy.finanse30

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
                FinanseNavHost()
            }
        }
    }
}
