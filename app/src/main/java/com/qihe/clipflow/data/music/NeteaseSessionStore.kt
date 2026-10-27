package com.qihe.clipflow.data.music

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.google.gson.Gson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 网易云登录态（Cookie + 账号信息）的本地存储。
 *
 * 与 B 站登录一样走 Android Keystore 加密后写入私有 SharedPreferences：
 * Cookie 等价于账号密码，不能明文落在 DataStore 或日志里。
 */
object NeteaseSessionStore {

    private const val KEY_ALIAS = "clipflow_netease_session"
    private const val PREFS = "clipflow_netease_secure_session"
    private const val ENTRY = "session"
    private const val IV_SIZE = 12

    private val gson = Gson()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var cached: NeteaseSession? = null

    @Volatile
    private var cacheLoaded = false

    /**
     * 登录态的可观察副本。
     *
     * 顶栏账号按钮与音乐页是两个独立的 Compose 作用域，各自 remember 一份会话
     * 会导致「顶栏登录后音乐页还显示未登录」。统一订阅这个 Flow 即可保持一致。
     */
    private val _session = MutableStateFlow<NeteaseSession?>(null)
    val sessionFlow: StateFlow<NeteaseSession?> = _session.asStateFlow()

    fun initialize(context: Context) {
        appContext = context.applicationContext
        // 启动时预热一次，让订阅者立刻拿到已保存的账号。
        _session.value = session()
    }

    @Synchronized
    fun session(): NeteaseSession? {
        if (cacheLoaded) return cached
        val context = appContext ?: return null
        val encoded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ENTRY, null)
        cached = if (encoded == null) {
            null
        } else {
            runCatching {
                val bytes = Base64.decode(encoded, Base64.NO_WRAP)
                if (bytes.size <= IV_SIZE) {
                    null
                } else {
                    val plain = cipher(Cipher.DECRYPT_MODE, bytes.copyOfRange(0, IV_SIZE))
                        .doFinal(bytes.copyOfRange(IV_SIZE, bytes.size))
                    gson.fromJson(String(plain, Charsets.UTF_8), NeteaseSession::class.java)
                        ?.takeIf { it.cookie.isNotBlank() }
                }
            }.getOrNull()
        }
        cacheLoaded = true
        _session.value = cached
        return cached
    }

    fun account(): NeteaseAccount? = session()?.account

    fun cookie(): String = session()?.cookie.orEmpty()

    @Synchronized
    fun save(session: NeteaseSession) {
        val context = appContext ?: return
        runCatching {
            val plain = gson.toJson(session).toByteArray(Charsets.UTF_8)
            val encrypted = cipher(Cipher.ENCRYPT_MODE, null).run {
                iv + doFinal(plain)
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(ENTRY, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .apply()
            cached = session
            cacheLoaded = true
            _session.value = session
        }
    }

    @Synchronized
    fun clear() {
        val context = appContext ?: return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(ENTRY).apply()
        cached = null
        cacheLoaded = true
        _session.value = null
    }

    private fun cipher(mode: Int, iv: ByteArray?): Cipher {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key: SecretKey = (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)
            ?.secretKey ?: generateKey()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            if (mode == Cipher.ENCRYPT_MODE) {
                init(mode, key)
            } else {
                init(mode, key, GCMParameterSpec(128, iv))
            }
        }
    }

    private fun generateKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }
}
