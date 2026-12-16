package com.novavoice.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.novavoice.ai.ui.NovaApp
import com.novavoice.ai.ui.NovaTheme

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NovaTheme { NovaApp(model) } }
    }

    override fun onStop() {
        super.onStop()
        model.stop()
        if (model.recording) model.stopRecording()
    }
}
