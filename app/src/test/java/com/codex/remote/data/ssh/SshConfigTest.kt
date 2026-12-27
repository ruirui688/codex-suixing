// Modified for Codex Suixing, based on Codex Remote for Android v0.1.2.
package com.codex.remote.data.ssh

import com.codex.remote.domain.RemotePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SshConfigTest {
    @Test
    fun excludesCurve25519ThatAndroidCannotInstantiate() {
        val names = androidCompatibleSshConfig().keyExchangeFactories.map { it.name }

        assertFalse(names.any { it.contains("curve25519", ignoreCase = true) })
        assertTrue(names.any { it.contains("ecdh", ignoreCase = true) || it.contains("group14", ignoreCase = true) })
    }

    @Test
    fun posixCommandsUseTheRemoteLoginShell() {
        assertEquals(
            "exec \"\${SHELL:-/bin/sh}\" -lc 'codex --version'",
            codexVersionCommand(RemotePlatform.POSIX),
        )
        assertTrue(appServerCommand(RemotePlatform.POSIX).contains("-lc 'exec codex app-server"))
    }

    @Test
    fun windowsCommandsResolveDesktopInBothSteps() {
        listOf(codexVersionCommand(RemotePlatform.WINDOWS) to "--version",
            appServerCommand(RemotePlatform.WINDOWS) to "app-server --listen stdio://").forEach { (cmd, args) ->
            assertTrue(cmd.startsWith("powershell.exe -NoLogo -NoProfile -NonInteractive -EncodedCommand "))
            val source = String(java.util.Base64.getDecoder().decode(cmd.substringAfterLast(" ")), Charsets.UTF_16LE)
            assertTrue(source.contains("Get-Command codex.exe,codex.cmd"))
            assertTrue(source.contains("Get-AppxPackage -Name OpenAI.Codex"))
            assertTrue(source.contains("app\\resources\\codex.exe"))
            assertTrue(source.contains("& \$cli " + args))
        }
    }
}
