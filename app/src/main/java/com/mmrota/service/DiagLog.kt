package com.mmrota.service

import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Log de diagnóstico do leitor de ofertas.
 *
 * Antes, cada evento de acessibilidade abria um `FileWriter` na thread principal —
 * isso causava jank, ANR e podia fazer o Android **desativar** o serviço de
 * acessibilidade (ver PLANO.md, causa C6).
 *
 * Agora: `Log.i` imediato (barato) + escrita em arquivo enfileirada numa thread única,
 * com rotação por tamanho. Guarda também o último snapshot da árvore lida, que o card
 * de diagnóstico do overlay mostra e compartilha.
 */
object DiagLog {

    private const val MAX_BYTES = 512 * 1024L
    private const val TAG = "MMRotaDiag"

    @Volatile
    private var file: File? = null

    /** Último texto coletado da tela (janelas + conteúdo), para diagnóstico no aparelho. */
    @Volatile
    var lastSnapshot: String = ""
        private set

    private val pending = AtomicBoolean(false)
    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "mmrota-diag").apply { isDaemon = true }
    }

    /** Chamado uma vez pelo serviço de acessibilidade. */
    fun attach(filesDir: File) {
        if (file == null) file = File(filesDir, "mmrota_diagnostic.log")
    }

    fun i(tag: String, msg: String) {
        Log.i(tag, msg)
        append("I/$tag $msg")
    }

    fun w(tag: String, msg: String, e: Throwable? = null) {
        Log.w(tag, msg, e)
        append("W/$tag $msg${e?.message?.let { " | $it" }.orEmpty()}")
    }

    fun e(tag: String, msg: String, e: Throwable? = null) {
        Log.e(tag, msg, e)
        append("E/$tag $msg${e?.message?.let { " | $it" }.orEmpty()}")
    }

    fun snapshot(text: String) {
        lastSnapshot = text
    }

    /** Lê o fim do arquivo de log (chamado sob demanda, nunca no caminho quente). */
    fun read(maxChars: Int = 60_000): String {
        val f = file ?: return lastSnapshot.ifBlank { "Sem log disponível ainda." }
        return try {
            if (!f.exists()) lastSnapshot.ifBlank { "Sem log disponível ainda." }
            else f.readText().takeLast(maxChars)
        } catch (e: Exception) {
            "Falha ao ler log: ${e.message}\n\nÚltimo snapshot:\n$lastSnapshot"
        }
    }

    fun clear() {
        lastSnapshot = ""
        io.execute { runCatching { file?.delete() } }
    }

    private fun append(line: String) {
        val f = file ?: return
        val text = "${stamp()} $line\n"
        io.execute {
            try {
                if (f.exists() && f.length() > MAX_BYTES) {
                    val old = File(f.parentFile, f.name + ".old")
                    runCatching { old.delete() }
                    runCatching { f.renameTo(old) }
                }
                f.appendText(text)
            } catch (e: Exception) {
                Log.w(TAG, "Falha ao escrever log: ${e.message}")
            }
        }
    }

    private fun stamp() =
        SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
}
