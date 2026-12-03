package com.moneytracker

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import java.util.Locale

/** Preference keys for the voice announcement (kept here, stored in the same DataStore). */
object TtsK {
    val on = booleanPreferencesKey("ttsOn")
    val lang = stringPreferencesKey("ttsLang") // id | en | zh
}

/** Android's built-in TextToSpeech. Prefers offline voices; no data leaves the phone. */
object Speaker {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val queue = ArrayDeque<Pair<String, Locale>>()

    fun speak(ctx: Context, text: String, loc: Locale, onProblem: (String) -> Unit = {}) {
        synchronized(this) {
            queue.add(text to loc)
            if (tts == null) {
                tts = TextToSpeech(ctx.applicationContext) { st ->
                    synchronized(this) {
                        ready = st == TextToSpeech.SUCCESS
                        if (ready) {
                            tts?.setAudioAttributes(AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                            flush(onProblem)
                        } else { queue.clear(); onProblem("Text-to-speech engine is not available on this phone") }
                    }
                }
            } else if (ready) flush(onProblem)
        }
    }

    private fun flush(problem: (String) -> Unit) {
        val t = tts ?: return
        while (queue.isNotEmpty()) {
            val (txt, loc) = queue.removeFirst()
            val r = t.setLanguage(loc)
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                problem("Voice for ${loc.displayLanguage} isn't installed. Android Settings > Text-to-speech > install voice data.")
                continue
            }
            try { // prefer an offline voice of that language
                t.voices?.firstOrNull { it.locale.language == loc.language && !it.isNetworkConnectionRequired }?.let { t.voice = it }
            } catch (_: Exception) { }
            t.speak(txt, TextToSpeech.QUEUE_ADD, null, "mt-" + System.nanoTime())
        }
    }
}

object Voice {
    fun locale(lang: String): Locale = when (lang) {
        "id" -> Locale("id", "ID"); "zh" -> Locale.SIMPLIFIED_CHINESE; else -> Locale.US
    }

    private fun amountText(sign: String, num: String, lang: String): String {
        val clean = num.replace(",", "")
        val parts = clean.split(".")
        val yuan = parts[0]; val fen = parts.getOrNull(1)?.padEnd(2, '0') ?: "00"
        return when (lang) {
            "zh" -> if (fen == "00") "${yuan}元" else "$yuan.${fen}元"
            "id" -> if (fen == "00") "$yuan yuan" else "$yuan yuan $fen fen"
            else -> if (fen == "00") "$yuan yuan" else "$yuan yuan $fen fen"
        }
    }

    private fun src(s: String, lang: String) = if (lang == "zh") (if (s == "Alipay") "支付宝" else "微信支付") else s

    fun sample(lang: String) = when (lang) {
        "id" -> "Pengeluaran Alipay, 18 yuan 50 fen"
        "zh" -> "支付宝支出，18.50元"
        else -> "Alipay expense, 18 yuan 50 fen"
    }

    /** Builds the sentence for a detection event; null if the event isn't a detected payment. */
    fun sentence(ev: Ev, lang: String): String? {
        if (ev.action == "tx") {
            val m = Regex("""^(.+?) · (\w+) ([+-]?)¥([\d,]+(?:\.\d{1,2})?) recorded""").find(ev.msg) ?: return null
            val (s, type, sign, num) = m.destructured
            val t = when (lang) {
                "id" -> when (type) { "Expense" -> "Pengeluaran"; "Income" -> "Pemasukan"; else -> "Pengembalian dana" }
                "zh" -> when (type) { "Expense" -> "支出"; "Income" -> "收入"; else -> "退款" }
                else -> type.lowercase()
            }
            val amt = amountText(sign, num, lang); val name = src(s, lang)
            return when (lang) { "id" -> "$t $name, $amt"; "zh" -> "$name$t，$amt"; else -> "$name $t, $amt" }
        }
        if (ev.action == "pending") {
            val s = Regex("""^(Alipay|WeChat Pay) payment""").find(ev.msg)?.groupValues?.get(1) ?: return null
            val name = src(s, lang)
            return when (lang) { "id" -> "Pembayaran $name perlu konfirmasi"; "zh" -> "${name}付款待确认"; else -> "$name payment needs confirmation" }
        }
        return null
    }

    suspend fun announce(ctx: Context, ev: Ev) {
        val p = ctx.ds.data.first()
        if (p[TtsK.on] != true) return
        val lang = p[TtsK.lang] ?: "id"
        val text = sentence(ev, lang) ?: return
        Speaker.speak(ctx, text, locale(lang)) { Bus.events.tryEmit(Ev(it)) }
    }
}
