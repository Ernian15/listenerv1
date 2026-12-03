package com.moneytracker

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Smart Payment Listener: only Alipay and WeChat packages are read; nothing is sent anywhere. */
class PaymentListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var voiceJob: Job? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        voiceJob?.cancel()
        // Speaks detections even when the app UI is closed (the service is what runs in background).
        voiceJob = scope.launch {
            Bus.events.collect { ev -> try { Voice.announce(applicationContext, ev) } catch (_: Exception) { } }
        }
    }

    override fun onListenerDisconnected() { voiceJob?.cancel(); super.onListenerDisconnected() }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg != Processor.ALIPAY && pkg != Processor.WECHAT) return
        val n = sbn.notification ?: return
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        val e = n.extras
        val text = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)
            .mapNotNull { e.getCharSequence(it)?.toString() }.joinToString(" ")
        val key = sbn.key
        val post = sbn.postTime
        scope.launch { try { Processor.handle(applicationContext, pkg, text, key, post) } catch (_: Exception) { } }
    }
}
