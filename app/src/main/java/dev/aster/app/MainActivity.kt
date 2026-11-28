package dev.aster.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import dev.aster.app.data.AsterState
import dev.aster.app.theme.AsterTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current
            val state = remember { AsterState(context.applicationContext) }
            val prefs = remember { getSharedPreferences("aster", Context.MODE_PRIVATE) }

            val vpnLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult(),
            ) { result ->
                if (result.resultCode == RESULT_OK) state.connect()
            }
            val fileLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri ->
                if (uri != null) state.importFile(uri, "本地配置")
            }
            val notificationLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { }

            LaunchedEffect(state.theme) {
                prefs.edit().putString("theme", state.theme.name).apply()
            }
            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            AsterTheme(state.theme) {
                AsterApp(
                    state = state,
                    onConnectRequest = {
                        if (state.connected) {
                            state.disconnect()
                        } else {
                            val prepare: Intent? = state.vpnPrepareIntent()
                            if (prepare != null) vpnLauncher.launch(prepare) else state.connect()
                        }
                    },
                    onPickFile = { fileLauncher.launch(arrayOf("*/*")) },
                )
            }
        }
    }
}