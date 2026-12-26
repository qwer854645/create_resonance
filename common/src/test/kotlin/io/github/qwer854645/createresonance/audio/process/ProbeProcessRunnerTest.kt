package io.github.qwer854645.createresonance.audio.process

import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration

class ProbeProcessRunnerTest {
    @TempDir lateinit var temporary: Path

    private fun command(mode: String, marker: Path): List<String> {
        val java = File(System.getProperty("java.home"), "bin/java").absolutePath
        val classpath = listOf(
            ProbeChild::class.java.protectionDomain.codeSource.location.toURI().path,
            Unit::class.java.protectionDomain.codeSource.location.toURI().path,
        ).joinToString(File.pathSeparator) { File(it).path }
        return listOf(java, "-cp", classpath, ProbeChild::class.java.name, mode, marker.toString())
    }

    @Test fun `drains stdout and stderr concurrently`() = runBlocking {
        val result = ProbeProcessRunner.run(command("output", temporary.resolve("output")), 10_000)
        assertEquals(0, result.exitCode)
        assertEquals(200_000, result.output.length)
        assertEquals(200_000, result.errorOutput.length)
    }

    @Test fun `timeout terminates a silent process`() {
        val marker = temporary.resolve("timeout")
        assertTimeoutPreemptively(Duration.ofSeconds(10)) {
            assertThrows(IOException::class.java) {
                runBlocking { ProbeProcessRunner.run(command("wait", marker), 2_000) }
            }
            assertFalse(ProcessHandle.of(Files.readString(marker).toLong()).map { it.isAlive }.orElse(false))
        }
    }

    @Test fun `cancellation terminates process before joining`() {
        val marker = temporary.resolve("cancel")
        assertTimeoutPreemptively(Duration.ofSeconds(10)) {
            runBlocking {
                val task = async { ProbeProcessRunner.run(command("wait", marker), 60_000) }
                while (!Files.exists(marker)) delay(20)
                task.cancelAndJoin()
                assertTrue(task.isCancelled)
                assertFalse(ProcessHandle.of(Files.readString(marker).toLong()).map { it.isAlive }.orElse(false))
            }
        }
    }
}

object ProbeChild {
    @JvmStatic fun main(args: Array<String>) {
        Files.writeString(Path.of(args[1]), ProcessHandle.current().pid().toString())
        if (args[0] == "output") {
            System.out.print("o".repeat(200_000))
            System.err.print("e".repeat(200_000))
        } else {
            Thread.sleep(60_000)
        }
    }
}
