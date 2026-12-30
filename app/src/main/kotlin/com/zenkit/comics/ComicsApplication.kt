package com.zenkit.comics

import android.app.Application
import com.zenkit.comics.data.AppContainer

class ComicsApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
