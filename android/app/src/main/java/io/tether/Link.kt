package io.tether

import com.southernstorm.noise.protocol.CipherStatePair
import com.southernstorm.noise.protocol.HandshakeState
import java.util.concurrent.TimeUnit
import okhttp3.*
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject

data class Keys(val host: String, val pin: String, val relay: String, val auth: String) {
    fun encode() = "T1|$host|$pin|$relay|$auth"

    companion object {
        fun scan(raw: String): Keys {
            val p = raw.split('|')
            require(p.size == 5 && p[0] == "T1")
            require(
                p[1].matches(Regex("wss://tether-[0-9a-f]{24}\\.[a-z0-9-]{1,63}\\.workers\\.dev"))
            )
            require(p.drop(2).all { it.matches(Regex("[0-9a-f]{64}")) })
            return Keys(p[1], p[2], p[3], p[4])
        }
    }
}

class Link(
    private val keys: Keys,
    private val delivery: (JSONObject, ByteArray?) -> Unit,
    private val disconnected: (String) -> Unit,
) : WebSocketListener() {
    companion object {
        private val client =
            OkHttpClient.Builder()
                .followRedirects(false)
                .retryOnConnectionFailure(false)
                .pingInterval(15, TimeUnit.SECONDS)
                .build()
    }

    private val hs = HandshakeState("Noise_NK_25519_ChaChaPoly_SHA256", HandshakeState.INITIATOR)
    private var channel: CipherStatePair? = null
    private var photo: ByteArray? = null
    private var offset = 0
    private var socket: WebSocket? = null
    private var stopped = false
    private var code = ""

    @Synchronized
    fun start() {
        hs.remotePublicKey.setPublicKey(keys.pin.hexToByteArray(), 0)
        hs.start()
        socket =
            client.newWebSocket(
                Request.Builder()
                    .url(keys.host + "/phone")
                    .header("Authorization", "Bearer " + keys.relay)
                    .build(),
                this,
            )
    }

    @Synchronized
    override fun onOpen(webSocket: WebSocket, response: Response) {
        if (stopped) return
        val data = ByteArray(128)
        val n = hs.writeMessage(data, 0, ByteArray(0), 0, 0)
        webSocket.send(data.toByteString(0, n))
    }

    private fun encrypted(input: ByteArray): Boolean {
        val sender = channel?.sender ?: return false
        val data = ByteArray(input.size + 16)
        sender.encryptWithAd(null, input, 0, data, 0, input.size)
        return socket?.send(data.toByteString()) == true
    }

    @Synchronized
    fun command(op: String, id: String = ""): Boolean =
        !stopped &&
            encrypted(
                JSONObject()
                    .put("op", op)
                    .put("id", id)
                    .put("time", System.currentTimeMillis() / 1000)
                    .toString()
                    .toByteArray()
            )

    @Synchronized
    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
        if (stopped) return
        try {
            require(bytes.size in 16..65535)
            val data = bytes.toByteArray()
            val receiver = channel?.receiver
            if (receiver == null) {
                require(hs.readMessage(data, 0, data.size, ByteArray(128), 0) == 0)
                code = hs.handshakeHash.toHexString().take(8)
                channel = hs.split()
                check(encrypted(keys.auth.toByteArray()))
                return
            }
            val b = ByteArray(data.size - 16)
            receiver.decryptWithAd(null, data, 0, b, 0, data.size)
            val image = photo
            if (image != null) {
                require(b.isNotEmpty() && b.size <= image.size - offset)
                b.copyInto(image, offset)
                offset += b.size
                if (offset == image.size) {
                    photo = null
                    delivery(JSONObject(), image)
                }
                return
            }
            val obj = JSONObject(b.decodeToString())
            if (obj.has("bytes")) {
                val n = obj.getInt("bytes")
                require(n in 1..1_000_000)
                photo = ByteArray(n)
                offset = 0
            } else {
                if (obj.has("verify")) obj.put("code", code)
                delivery(obj, null)
            }
        } catch (_: Exception) {
            fail("Secure session ended")
        }
    }

    @Synchronized
    fun stop() {
        if (stopped) return
        stopped = true
        photo = null
        socket?.cancel()
        channel?.destroy()
        hs.destroy()
    }

    @Synchronized
    private fun fail(reason: String) {
        if (stopped) return
        stop()
        disconnected(reason)
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) =
        fail(if (code == 4001) "PC disconnected" else "Session ended")

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) =
        fail(
            when (response?.code) {
                503 -> "PC unavailable"
                403 -> "Pair again on PC"
                409 -> "Phone already connected"
                429 -> "Relay limit reached"
                else -> "Check network or relay"
            }
        )
}
