package np.com.sudip.android

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import np.com.sudip.core.ui.SudipApp

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Hardened screen-capture shield (FLAG_SECURE)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )
    }
}
