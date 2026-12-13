package com.universalremote.core.protocol.wifi

import android.content.Context
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.File
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure Kotlin ADB-over-TCP (port 5555) client for Amazon Fire TV / Fire Stick.
 *
 * Uses standard ADB protocol framing + 2048-bit RSA key authentication.
 * Never bypasses Fire TV security: on first connection, Fire TV displays the
 * "Allow USB debugging?" RSA authorization dialog on screen.
 */
@Singleton
class AdbFireTvClient @Inject constructor(
    @ApplicationContext private val context: Context
) {
    sealed interface ConnectResult {
        data object Connected : ConnectResult
        data object AwaitingTvAuthorization : ConnectResult
        data class Unreachable(val reason: String) : ConnectResult
    }

    private data class AdbSession(
        val socket: Socket,
        val input: DataInputStream,
        val output: OutputStream,
        val localIdCounter: AtomicInteger = AtomicInteger(1)
    )

    private val sessions = ConcurrentHashMap<String, AdbSession>()
    private val keyPair: KeyPair by lazy { loadOrCreateKeyPair() }

    suspend fun connect(host: String, port: Int = 5555, timeoutMs: Int = 5000): ConnectResult =
        withContext(Dispatchers.IO) {
            sessions[host]?.let { existing ->
                if (!existing.socket.isClosed && existing.socket.isConnected) {
                    return@withContext ConnectResult.Connected
                }
                sessions.remove(host)
            }

            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                socket.soTimeout = 10_000
                val input = DataInputStream(socket.getInputStream())
                val output = socket.getOutputStream()

                // Send CNXN
                val banner = "host::UniversalRemote\u0000".toByteArray(Charsets.UTF_8)
                writePacket(output, CMD_CNXN, A_VERSION, MAX_PAYLOAD, banner)

                var sentPublicKey = false
                var result: ConnectResult? = null
                while (result == null) {
                    val pkt = readPacket(input)
                    when (pkt.command) {
                        CMD_CNXN -> {
                            sessions[host] = AdbSession(socket, input, output)
                            result = ConnectResult.Connected
                        }
                        CMD_AUTH -> {
                            if (pkt.arg0 == AUTH_TYPE_TOKEN) {
                                if (!sentPublicKey) {
                                    // Try signing token with our RSA private key first
                                    val sig = signAdbToken(pkt.payload, keyPair.private as RSAPrivateKey)
                                    writePacket(output, CMD_AUTH, AUTH_TYPE_SIGNATURE, 0, sig)
                                    sentPublicKey = true
                                } else {
                                    // Send public key so Fire TV shows "Allow USB debugging?" prompt
                                    val pubPayload = encodeAdbPublicKey(
                                        keyPair.public as RSAPublicKey,
                                        "universalremote@android"
                                    )
                                    writePacket(output, CMD_AUTH, AUTH_TYPE_RSAPUBLICKEY, 0, pubPayload)
                                    socket.soTimeout = 15_000
                                    val next = runCatching { readPacket(input) }.getOrNull()
                                    if (next?.command == CMD_CNXN) {
                                        socket.soTimeout = 5_000
                                        sessions[host] = AdbSession(socket, input, output)
                                        result = ConnectResult.Connected
                                    } else {
                                        runCatching { socket.close() }
                                        result = ConnectResult.AwaitingTvAuthorization
                                    }
                                }
                            }
                        }
                        else -> {
                            runCatching { socket.close() }
                            result = ConnectResult.Unreachable("Unexpected ADB response: ${pkt.command}")
                        }
                    }
                }
                result
            } catch (t: Throwable) {
                runCatching { socket.close() }
                val rawMsg = t.message.orEmpty()
                val friendlyMsg = if (rawMsg.contains("ECONNREFUSED", ignoreCase = true)) {
                    "Fire TV at $host:$port refused connection because ADB Debugging is OFF. " +
                        "On your Fire TV, go to Settings → My Fire TV → Developer Options → turn ADB Debugging ON " +
                        "(if Developer Options is hidden, go to About and press OK 7 times on your Fire TV name)."
                } else {
                    t.message ?: "Unable to connect to Fire TV ADB at $host:$port."
                }
                ConnectResult.Unreachable(friendlyMsg)
            }
        }

    suspend fun disconnect(host: String) = withContext(Dispatchers.IO) {
        sessions.remove(host)?.let { runCatching { it.socket.close() } }
    }

    suspend fun sendShellCommand(host: String, port: Int = 5555, shellCommand: String): Result<String> =
        withContext(Dispatchers.IO) {
            val session = sessions[host] ?: when (val conn = connect(host, port)) {
                ConnectResult.Connected -> sessions[host]!!
                ConnectResult.AwaitingTvAuthorization -> {
                    return@withContext Result.failure(
                        IllegalStateException("Check your Fire TV screen and tap 'Allow' on the USB Debugging prompt.")
                    )
                }
                is ConnectResult.Unreachable -> {
                    return@withContext Result.failure(IllegalStateException(conn.reason))
                }
            }

            synchronized(session) {
                runCatching {
                    val localId = session.localIdCounter.getAndIncrement()
                    val dest = "shell:$shellCommand\u0000".toByteArray(Charsets.UTF_8)
                    writePacket(session.output, CMD_OPEN, localId, 0, dest)

                    val sb = StringBuilder()
                    var closed = false
                    while (!closed) {
                        val pkt = readPacket(session.input)
                        when (pkt.command) {
                            CMD_OKAY -> { /* stream opened or write acked */ }
                            CMD_WRTE -> {
                                if (pkt.payload.isNotEmpty()) {
                                    sb.append(String(pkt.payload, Charsets.UTF_8))
                                }
                                writePacket(session.output, CMD_OKAY, localId, pkt.arg0, ByteArray(0))
                            }
                            CMD_CLSE -> {
                                writePacket(session.output, CMD_CLSE, localId, pkt.arg0, ByteArray(0))
                                closed = true
                            }
                        }
                    }
                    sb.toString().trim()
                }.onFailure {
                    sessions.remove(host)
                    runCatching { session.socket.close() }
                }
            }
        }

    private fun loadOrCreateKeyPair(): KeyPair {
        val privFile = File(context.filesDir, "adb_rsa_priv.pk8")
        val pubFile = File(context.filesDir, "adb_rsa_pub.x509")
        if (privFile.exists() && pubFile.exists()) {
            val loaded = runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
                KeyPair(pub, priv)
            }.getOrNull()
            if (loaded != null) return loaded
        }

        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val generated = kpg.generateKeyPair()
        runCatching {
            privFile.writeBytes(generated.private.encoded)
            pubFile.writeBytes(generated.public.encoded)
        }
        return generated
    }

    internal data class AdbPacket(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val payload: ByteArray
    )

    companion object {
        internal const val CMD_CNXN = 0x4e584e43
        internal const val CMD_AUTH = 0x48545541
        internal const val CMD_OPEN = 0x4e45504f
        internal const val CMD_OKAY = 0x59414b4f
        internal const val CMD_CLSE = 0x45534c43
        internal const val CMD_WRTE = 0x45545257

        private const val A_VERSION = 0x01000000
        private const val MAX_PAYLOAD = 256 * 1024

        private const val AUTH_TYPE_TOKEN = 1
        private const val AUTH_TYPE_SIGNATURE = 2
        private const val AUTH_TYPE_RSAPUBLICKEY = 3

        private val SHA1_DIGEST_INFO_PREFIX = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
            0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14
        )

        internal fun checksum(payload: ByteArray): Int {
            var sum = 0
            for (b in payload) {
                sum += (b.toInt() and 0xFF)
            }
            return sum
        }

        internal fun buildPacketBytes(command: Int, arg0: Int, arg1: Int, payload: ByteArray): ByteArray {
            val buf = ByteBuffer.allocate(24 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(command)
            buf.putInt(arg0)
            buf.putInt(arg1)
            buf.putInt(payload.size)
            buf.putInt(checksum(payload))
            buf.putInt(command xor -1)
            buf.put(payload)
            return buf.array()
        }

        private fun writePacket(output: OutputStream, command: Int, arg0: Int, arg1: Int, payload: ByteArray) {
            output.write(buildPacketBytes(command, arg0, arg1, payload))
            output.flush()
        }

        private fun readPacket(input: DataInputStream): AdbPacket {
            val headerBytes = ByteArray(24)
            input.readFully(headerBytes)
            val buf = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN)
            val command = buf.int
            val arg0 = buf.int
            val arg1 = buf.int
            val length = buf.int
            buf.int // crc
            buf.int // magic
            val payload = ByteArray(length)
            if (length > 0) {
                input.readFully(payload)
            }
            return AdbPacket(command, arg0, arg1, payload)
        }

        internal fun signAdbToken(token: ByteArray, privateKey: RSAPrivateKey): ByteArray {
            val digestInfo = SHA1_DIGEST_INFO_PREFIX + token
            val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            cipher.init(Cipher.ENCRYPT_MODE, privateKey)
            return cipher.doFinal(digestInfo)
        }

        /**
         * Encodes an RSAPublicKey into Android ADB's 524-byte RSAPublicKey struct,
         * Base64-encoded with the host identifier suffix.
         */
        internal fun encodeAdbPublicKey(publicKey: RSAPublicKey, name: String): ByteArray {
            val n = publicKey.modulus
            val r32 = BigInteger.ONE.shiftLeft(32)
            val n0inv = r32.subtract(n.modInverse(r32)).toInt()
            val r = BigInteger.ONE.shiftLeft(2048)
            val rr = r.multiply(r).mod(n)

            val struct = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN)
            struct.putInt(64) // 2048 / 32
            struct.putInt(n0inv)
            putBigIntLittleEndianWords(struct, n, 64)
            putBigIntLittleEndianWords(struct, rr, 64)
            struct.putInt(publicKey.publicExponent.toInt())

            val base64 = Base64.encodeToString(struct.array(), Base64.NO_WRAP)
            return "$base64 $name\u0000".toByteArray(Charsets.UTF_8)
        }

        private fun putBigIntLittleEndianWords(buf: ByteBuffer, value: BigInteger, words: Int) {
            var current = value
            val mask = BigInteger.valueOf(0xFFFFFFFFL)
            repeat(words) {
                buf.putInt(current.and(mask).toInt())
                current = current.shiftRight(32)
            }
        }
    }
}
