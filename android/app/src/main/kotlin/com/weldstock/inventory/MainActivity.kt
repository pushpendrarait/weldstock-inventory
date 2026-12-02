package com.weldstock.inventory

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.weldstock.inventory.ui.screens.MainAppContainer
import com.weldstock.inventory.ui.theme.MarketBg
import com.weldstock.inventory.ui.theme.WeldStockTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WeldStockTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MarketBg
                ) {
                    MainAppContainer()
                }
            }
        }
    }
}
