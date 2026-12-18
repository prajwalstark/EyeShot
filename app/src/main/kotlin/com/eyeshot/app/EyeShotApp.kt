package com.eyeshot.app

import android.app.Application
import com.eyeshot.core.data.EyeShotData
import com.eyeshot.domain.repository.AppGraph
import com.eyeshot.domain.repository.AppGraphProvider

/** Application entry point; owns the manual dependency graph. */
class EyeShotApp : Application(), AppGraphProvider {
    override val appGraph: AppGraph by lazy { EyeShotData.get(this) }

    override fun onCreate() {
        super.onCreate()
        // Touch the graph so catalogue seeding starts in the background right away.
        appGraph
    }
}
