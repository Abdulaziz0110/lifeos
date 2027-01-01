package uz.lifeos.app

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import uz.lifeos.app.feature.root.LifeOsRoot

/** Yagona asosiy oyna. AppCompatActivity - ilova ichida til almashtirish uchun. */
class MainActivity : AppCompatActivity() {
    companion object { const val EXTRA_ROUTE = "route" }

    private val app get() = application as LifeOsApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val crashed = app.consumeCrashMarker()
        if (savedInstanceState == null) takeRoute(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.container.settings.settings.collect { s ->
                    if (s.secureScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
        setContent { LifeOsRoot(app.container, crashedLastTime = crashed) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeRoute(intent)
    }

    /** Faqat o'z vidjet va bildirishnomalarimiz beradigan oddiy manzillar qabul qilinadi (hech narsa yozilmaydi). */
    private fun takeRoute(intent: Intent?) {
        val r = intent?.getStringExtra(EXTRA_ROUTE) ?: return
        if (ALLOWED.matches(r)) app.container.openRoute.value = r
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) app.container.updater.installInBackground()
    }
}

private val ALLOWED = Regex("""debts\?f=(me|i)?|person/\d{1,18}|spend\?cat=\d{1,18}|accounts|time""")
