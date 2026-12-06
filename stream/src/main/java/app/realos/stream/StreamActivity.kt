package app.realos.stream

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import app.realos.stream.ui.AppTheme
import app.realos.stream.ui.Root

/** RealStream's one screen. The RealOS launcher extends it and wraps [Screen] in the launcher's parts. */
open class StreamActivity : ComponentActivity() {
    protected val model: AppModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        setContent { AppTheme { Screen(model) } }
    }

    @Composable
    protected open fun Screen(model: AppModel) = Root(model)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** A title picked on the TV home screen (Watch Next row, or RealOS's shelf). */
    private fun handle(intent: Intent?) {
        val ref = intent?.getStringExtra(EXTRA_REF) ?: return
        intent.removeExtra(EXTRA_REF)
        model.openLink(ref)
    }

    override fun onStop() {
        super.onStop()
        model.flushProgress()
        model.saveNow()
    }

    companion object {
        const val EXTRA_REF = "ref"
    }
}
