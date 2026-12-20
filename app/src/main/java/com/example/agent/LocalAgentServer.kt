package com.example.agent

import android.os.PowerManager
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** One authenticated command per connection. The session lives only in the signed-in workspace. */
internal class LocalAgentServer(
    private val powerManager: PowerManager? = null,
) : Closeable {
    private val random = SecureRandom()
    private val key = ByteArray(32).also(random::nextBytes)
    val token = key.joinToString("") { "%02x".format(it) }
    private val listener = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    val port = listener.localPort
    private val clients = ConcurrentHashMap.newKeySet<Socket>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start(dispatch: suspend (JSONObject) -> JSONObject) {
        scope.launch {
            try {
                while (isActive) {
                    val client = listener.accept()
                    if (clients.size >= 8) {
                        client.close()
                        continue
                    }
                    clients.add(client)
                    launch {
                        try {
                            client.use { serve(it, dispatch) }
                        } catch (_: IOException) {
                            // Disconnect, read timeout or revocation.
                        } finally {
                            clients.remove(client)
                        }
                    }
                }
            } catch (_: IOException) {
                close()
            }
        }
    }

    private fun proof(role: String, challenge: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            update(role.toByteArray())
            doFinal(challenge)
        }

    private suspend fun serve(socket: Socket, dispatch: suspend (JSONObject) -> JSONObject) {
        socket.soTimeout = 5000
        val input = DataInputStream(socket.getInputStream())
        val output = DataOutputStream(socket.getOutputStream())
        // Prove both endpoints know the session secret before exchanging chat data.
        val clientNonce = ByteArray(32).also(input::readFully)
        val serverNonce = ByteArray(32).also(random::nextBytes)
        val challenge = clientNonce + serverNonce
        output.write(serverNonce + proof("server", challenge))
        val answer = ByteArray(32).also(input::readFully)
        if (!MessageDigest.isEqual(answer, proof("client", challenge))) return

        val size = input.readInt()
        if (size !in 1..MAX_REQUEST_BYTES) return
        val bytes = ByteArray(size).also(input::readFully)
        // Acquire a short bounded partial WakeLock only after mutual HMAC succeeds so overnight
        // companion tasks finish cleanly without letting the CPU sleep mid-request.
        val wakeLock = runCatching {
            powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)?.apply {
                setReferenceCounted(false)
                acquire(REQUEST_WAKE_LOCK_TIMEOUT_MS)
            }
        }.getOrNull()
        try {
            val result = try {
                val request = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
                val response = withTimeout(90_000) { dispatch(request) }
                JSONObject().put("ok", true).put("result", response)
            } catch (_: TimeoutCancellationException) {
                errorResponse("timeout", "Check status before retrying. A write may have committed.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: AgentError) {
                errorResponse(e.code, e.message)
            } catch (_: org.json.JSONException) {
                errorResponse("invalid_request", "Expected a JSON command object.")
            } catch (_: Exception) {
                // Provider exceptions can contain credentials or request bodies.
                errorResponse("failed", "Operation failed. Check connectivity and app settings.")
            }
            currentCoroutineContext().ensureActive()
            output.write(result.toString().toByteArray())
        } finally {
            runCatching {
                if (wakeLock?.isHeld == true) wakeLock.release()
            }
        }
    }

    override fun close() {
        scope.cancel()
        listener.close()
        clients.forEach { it.close() }
    }

    private fun errorResponse(code: String, message: String) =
        JSONObject().put("ok", false).put("error", code).put("message", message)

    companion object {
        const val MAX_REQUEST_BYTES = 12 * 1024 * 1024
        private const val WAKE_LOCK_TAG = "GrokBot:OfficeRequest"
        private const val REQUEST_WAKE_LOCK_TIMEOUT_MS = 100_000L
    }
}

internal class AgentError(val code: String, override val message: String) : Exception(message)
