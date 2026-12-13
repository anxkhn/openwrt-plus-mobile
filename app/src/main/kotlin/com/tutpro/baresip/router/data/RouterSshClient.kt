package com.tutpro.baresip.router.data

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Properties

data class SshExecResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
)

class RouterSshClient(
    private val host: String,
    private val port: Int = 22,
    private val username: String = "admin",
    private val password: String
) {
    suspend fun testConnection(timeoutMs: Int = 8_000): Boolean = withContext(Dispatchers.IO) {
        try {
            val res = exec("echo OK", timeoutMs = timeoutMs)
            res.exitCode == 0 && res.stdout.contains("OK")
        } catch (_: Exception) {
            false
        }
    }

    suspend fun exec(command: String, timeoutMs: Int = 120_000): SshExecResult = withContext(Dispatchers.IO) {
        val jsch = JSch()
        var session: Session? = null
        var channel: ChannelExec? = null
        try {
            session = jsch.getSession(username, host, port).apply {
                setPassword(password)
                setConfig(buildSshConfig())
                serverAliveInterval = 10_000
                serverAliveCountMax = 3
                connect(minOf(timeoutMs, 15_000))
            }

            channel = (session.openChannel("exec") as ChannelExec).apply {
                setCommand(command)
                inputStream = null
            }

            val stdoutBuf = ByteArrayOutputStream()
            val stderrBuf = ByteArrayOutputStream()
            channel.setOutputStream(stdoutBuf)
            channel.setErrStream(stderrBuf)
            channel.connect(minOf(timeoutMs, 15_000))

            val deadline = System.currentTimeMillis() + timeoutMs
            while (!channel.isClosed) {
                if (System.currentTimeMillis() > deadline) {
                    throw IllegalStateException("SSH command timed out after ${timeoutMs / 1000}s")
                }
                Thread.sleep(100)
            }

            SshExecResult(
                exitCode = channel.exitStatus,
                stdout = stdoutBuf.toString(Charsets.UTF_8.name()),
                stderr = stderrBuf.toString(Charsets.UTF_8.name())
            )
        } finally {
            runCatching { channel?.disconnect() }
            runCatching { session?.disconnect() }
        }
    }

    private fun buildSshConfig(): Properties = Properties().apply {
        put("StrictHostKeyChecking", "no")
        put("PreferredAuthentications", "password,keyboard-interactive")
        // Support both modern OpenSSH and Dropbear on Zyxel/OpenWrt routers
        put("server_host_key", "ssh-ed25519,ecdsa-sha2-nistp256,rsa-sha2-512,rsa-sha2-256,ssh-rsa")
        put("PubkeyAcceptedAlgorithms", "ssh-ed25519,ecdsa-sha2-nistp256,rsa-sha2-512,rsa-sha2-256,ssh-rsa")
    }
}
