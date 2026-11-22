package com.ubercab.driver.fake

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Recebe o clique nas ações da notificação e registra no logcat (tag FakeUber). */
class ActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.getStringExtra("action") ?: return
        Log.i("FakeUber", "AÇÃO (notificação): ${action.uppercase()}")
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager)
            .cancel(5001)
    }
}
