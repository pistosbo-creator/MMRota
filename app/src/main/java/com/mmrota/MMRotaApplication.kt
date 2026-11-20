package com.mmrota

import android.app.Application
import com.mmrota.data.db.AppDatabase
import com.mmrota.service.DiagLog
import com.mmrota.service.OfferProcessor
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class MMRotaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DiagLog.attach(filesDir)
        OfferProcessor.init(this)
        // Aquece o banco no processo principal para o pipeline de ofertas não
        // pagar o custo de abrir o Room na primeira leitura.
        AppDatabase.getInstance(this)
        DiagLog.i("MMRotaApp", "🚀 App iniciado (pkg=$packageName)")
        DiagLog.i("MMRotaApp", "   filesDir=${filesDir.absolutePath}")
    }
}
