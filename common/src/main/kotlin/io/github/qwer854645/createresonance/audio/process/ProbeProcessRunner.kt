package io.github.qwer854645.createresonance.audio.process

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** Metadata probes own their process until both output pipes have been drained. */
internal object ProbeProcessRunner {
    data class Result(val output: String, val errorOutput: String, val exitCode: Int)

    suspend fun run(command: List<String>, timeoutMillis: Long): Result = withContext(Dispatchers.IO) {
        coroutineContext.ensureActive()
        val process = ProcessBuilder(command).start()
        val id = ProcessLifecycleManager.registerProcess(process)
        try {
            val stdout = readPipe(process.inputStream)
            val stderr = readPipe(process.errorStream)
            withTimeoutOrNull(timeoutMillis) {
                while (process.isAlive || !stdout.isDone || !stderr.isDone) delay(20)
                Result(stdout.get(), stderr.get(), process.exitValue())
            } ?: throw IOException("Metadata probe timed out after ${timeoutMillis}ms")
        } finally {
            // Run before waiting on reader threads: cancelling a coroutine cannot unblock readText().
            withContext(NonCancellable + Dispatchers.IO) {
                try {
                    if (process.isAlive) {
                        process.destroyForcibly()
                        process.waitFor(1, TimeUnit.SECONDS)
                    }
                } finally {
                    runCatching { process.inputStream.close() }
                    runCatching { process.errorStream.close() }
                    runCatching { process.outputStream.close() }
                    ProcessLifecycleManager.unregisterProcess(id)
                }
            }
        }
    }

    private fun readPipe(stream: InputStream): CompletableFuture<String> {
        val result = CompletableFuture<String>()
        Thread.ofVirtual().name("Resonance probe output").start {
            try {
                result.complete(stream.bufferedReader().use { it.readText() })
            } catch (e: Exception) {
                result.completeExceptionally(e)
            }
        }
        return result
    }
}
