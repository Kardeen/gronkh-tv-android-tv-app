package dev.hans.gronkhtv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.hans.gronkhtv.ui.theme.GronkhTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GronkhTheme {
                AppRoot()
            }
        }
    }
}
