package io.github.tellyskin.camera

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import io.github.tellyskin.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keeps the recorder and its login, encrypted with a key that never leaves the TV's own key store. */
class CameraStore(context: Context) {
    private val saved = context.getSharedPreferences("cameras", Context.MODE_PRIVATE)

    fun save(nvr: Nvr) {
        val cameras = JSONArray(nvr.cameras.map { JSONObject().put("number", it.number).put("path", it.path) })
        val text = JSONObject().put("host", nvr.host).put("port", nvr.port).put("user", nvr.user).put("password", nvr.password).put("cameras", cameras)
        val cipher = Cipher.getInstance(AES).apply { init(Cipher.ENCRYPT_MODE, key()) }
        saved.edit().putString("nvr", encode(cipher.iv) + ":" + encode(cipher.doFinal(text.toString().toByteArray()))).apply()
    }

    /** Null when nothing is saved, or when the TV has lost the key. Then the user sets it up again. */
    fun load(): Nvr? = try {
        saved.getString("nvr", null)?.split(":")?.map { Base64.decode(it, Base64.NO_WRAP) }?.let { (iv, data) ->
            val cipher = Cipher.getInstance(AES).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
            JSONObject(String(cipher.doFinal(data))).run {
                val cameras = getJSONArray("cameras").let { list -> List(list.length()) { i -> list.getJSONObject(i).run { Camera(getInt("number"), getString("path")) } } }
                Nvr(getString("host"), getInt("port"), getString("user"), getString("password"), cameras).takeIf { cameras.isNotEmpty() }
            }
        }
    } catch (e: Exception) { // Key stores fail in many ways, and none of them may stop the screen from opening.
        Log.w("TellySkin", "Cannot read the saved recorder: ${e.javaClass.simpleName}")
        null
    }

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun key(): SecretKey = KeyStore.getInstance(STORE).apply { load(null) }.getKey(NAME, null) as SecretKey?
        ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply {
            init(KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val NAME = "cameras"
        const val AES = "AES/GCM/NoPadding"
    }
}

/** Only the numbers of the cameras, for the button setup. It runs in another process, which must not need the login. */
fun cameraNumbers(context: Context): List<Int> = try {
    numbersFile(context).readText().split(",").mapNotNull(String::toIntOrNull)
} catch (e: IOException) { // No cameras yet.
    emptyList()
}

fun saveCameraNumbers(context: Context, cameras: List<Camera>) = try {
    numbersFile(context).writeText(cameras.joinToString(",") { it.number.toString() })
} catch (e: IOException) {
    Log.w("TellySkin", "Cannot save the list of cameras", e)
    Unit
}

private fun numbersFile(context: Context) = File(context.filesDir, "cameras.txt")

fun cameraName(context: Context, numbers: List<Int>) = when {
    numbers == listOf(0) -> context.getString(R.string.all_cameras)
    numbers.size == 1 -> context.getString(R.string.camera, numbers[0])
    else -> context.getString(R.string.camera_group, numbers.joinToString(", "))
}
