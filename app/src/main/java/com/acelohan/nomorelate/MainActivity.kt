package com.acelohan.nomorelate

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.viewModels
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.acelohan.nomorelate.ui.CommuteApp
import com.acelohan.nomorelate.ui.CommuteViewModel
import com.acelohan.nomorelate.ui.theme.CommuteTheme

class MainActivity : ComponentActivity() {
    private val commuteModel by viewModels<CommuteViewModel> {
        viewModelFactory {
            initializer {
                val app = application as CommuteApplication
                CommuteViewModel(app.commuteRepository, app.alarms)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        setContent {
            CommuteTheme {
                CommuteApp(commuteModel)
            }
        }
    }
}
