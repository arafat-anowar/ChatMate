package com.veylco.chatmate.desktop.security

import java.util.concurrent.TimeUnit

sealed class HelloResult {
    data object Verified : HelloResult()
    data class Failed(val message: String) : HelloResult()
    data object Unavailable : HelloResult()
}

/**
 * Invokes Windows Hello (fingerprint / face / PIN fallback) via WinRT UserConsentVerifier.
 */
object WindowsHelloHelper {

    fun verify(promptMessage: String = "Unlock ChatMate"): HelloResult {
        val isWindows = System.getProperty("os.name").orEmpty().lowercase().contains("win")
        if (!isWindows) return HelloResult.Unavailable

        val safeMsg = promptMessage.replace("'", "''")
        val script = """
            try {
                Add-Type -AssemblyName System.Runtime.WindowsRuntime
                [Windows.Security.Credentials.UI.UserConsentVerifier, Windows.Security.Credentials.UI, ContentType=WindowsRuntime] | Out-Null
                ${'$'}asTaskGeneric = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
                    ${'$'}_.Name -eq 'AsTask' -and ${'$'}_.GetParameters().Count -eq 1 -and ${'$'}_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
                })[0]
                function Await(${'$'}op, ${'$'}type) {
                    ${'$'}asTask = ${'$'}asTaskGeneric.MakeGenericMethod(${'$'}type)
                    ${'$'}netTask = ${'$'}asTask.Invoke(${'$'}null, @(${'$'}op))
                    ${'$'}netTask.Wait(-1) | Out-Null
                    ${'$'}netTask.Result
                }
                ${'$'}avail = Await ([Windows.Security.Credentials.UI.UserConsentVerifier]::CheckAvailabilityAsync()) ([Windows.Security.Credentials.UI.UserConsentVerifierAvailability])
                if (${'$'}avail -ne 'Available') {
                    Write-Output "UNAVAILABLE:${'$'}avail"
                    exit 0
                }
                ${'$'}res = Await ([Windows.Security.Credentials.UI.UserConsentVerifier]::RequestVerificationAsync('$safeMsg')) ([Windows.Security.Credentials.UI.UserConsentVerificationResult])
                Write-Output "RESULT:${'$'}res"
            } catch {
                Write-Output "ERROR:${'$'}(${'$'}_.Exception.Message)"
            }
        """.trimIndent()

        return runCatching {
            val process = ProcessBuilder(
                "powershell.exe",
                "-NoProfile",
                "-NonInteractive",
                "-ExecutionPolicy", "Bypass",
                "-Command", script
            )
                .redirectErrorStream(true)
                .start()

            val finished = process.waitFor(90, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return HelloResult.Failed("Windows Hello timed out.")
            }

            val output = process.inputStream.bufferedReader().readText().trim()
            when {
                output.contains("RESULT:Verified") -> HelloResult.Verified
                output.contains("RESULT:Canceled") -> HelloResult.Failed("Verification canceled.")
                output.contains("RESULT:RetriesExhausted") -> HelloResult.Failed("Too many attempts. Try again.")
                output.contains("UNAVAILABLE:") -> HelloResult.Unavailable
                output.contains("RESULT:") -> {
                    val code = output.substringAfter("RESULT:").lineSequence().firstOrNull().orEmpty()
                    HelloResult.Failed("Verification failed ($code).")
                }
                else -> HelloResult.Unavailable
            }
        }.getOrElse {
            HelloResult.Unavailable
        }
    }
}
