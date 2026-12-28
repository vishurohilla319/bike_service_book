package com.mybikeservicebook.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.mybikeservicebook.app.ui.navigation.BikeServiceBookRoot
import com.mybikeservicebook.app.ui.theme.MyBikeServiceBookTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.parseColor("#0F1E36")),
            navigationBarStyle = SystemBarStyle.light(
                Color.parseColor("#F5F3F5"),
                Color.parseColor("#F5F3F5")
            )
        )
        setContent {
            MyBikeServiceBookTheme {
                BikeServiceBookRoot()
            }
        }
    }
}
