package app.waraq.reader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.waraq.reader.core.diag.WaraqDiag
import app.waraq.reader.core.i18n.LanguageStore
import app.waraq.reader.core.theme.WaraqTheme

class MainActivity : ComponentActivity() {

    private var incomingUri by mutableStateOf<Uri?>(null)
    private var incomingGrantFlags by mutableStateOf(0)

    /** Arabic RTL by default; the saved settings choice wins after that. */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageStore.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WaraqDiag.init(filesDir)
        WaraqDiag.info(
            "app",
            "start version=5.1 language=${LanguageStore.language(this)} " +
                "appearance=${LanguageStore.appearance(this)}"
        )
        enableEdgeToEdge()
        incomingUri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data
        incomingGrantFlags = intent?.flags ?: 0
        setContent {
            var language by androidx.compose.runtime.remember {
                mutableStateOf(LanguageStore.language(this))
            }
            var appearance by androidx.compose.runtime.remember {
                mutableStateOf(LanguageStore.appearance(this))
            }
            val dark = when (appearance) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            WaraqTheme(darkTheme = dark) {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding)) {
                        WaraqApp(
                            incomingUri = incomingUri,
                            onIncomingHandled = { incomingUri = null },
                            incomingGrantFlags = incomingGrantFlags,
                            language = language,
                            appearance = appearance,
                            onLanguageChange = { chosen ->
                                WaraqDiag.info("settings", "language=$chosen")
                                LanguageStore.setLanguage(this@MainActivity, chosen)
                                language = chosen
                                // Recreate so every string and direction flips.
                                recreate()
                            },
                            onAppearanceChange = { chosen ->
                                WaraqDiag.info("settings", "appearance=$chosen")
                                LanguageStore.setAppearance(this@MainActivity, chosen)
                                appearance = chosen
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) {
            incomingUri = intent.data
            incomingGrantFlags = intent.flags
        }
    }
}
