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

/** Keeps the recorders and cameras with their logins, encrypted with a key that never leaves the TV's own key store. */
class CameraStore(context: Context) {
    private val saved = context.getSharedPreferences("cameras", Context.MODE_PRIVATE)

    fun save(all: List<Nvr>) {
        val text = JSONObject().put("devices", JSONArray(all.map { nvr ->
            val cameras = JSONArray(nvr.cameras.map { JSONObject().put("number", it.number).put("path", it.path).putOpt("light", it.light) })
            JSONObject().put("host", nvr.host).put("port", nvr.port).put("user", nvr.user).put("password", nvr.password).put("name", nvr.name).put("cameras", cameras)
        }))
        val cipher = Cipher.getInstance(AES).apply { init(Cipher.ENCRYPT_MODE, key()) }
        saved.edit().putString("nvr", encode(cipher.iv) + ":" + encode(cipher.doFinal(text.toString().toByteArray()))).apply()
    }

    /** Empty when nothing is saved, or when the TV has lost the key. Then the user sets it up again. */
    fun load(): List<Nvr> = try {
        saved.getString("nvr", null)?.split(":")?.map { Base64.decode(it, Base64.NO_WRAP) }?.let { (iv, data) ->
            val cipher = Cipher.getInstance(AES).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
            val saved = JSONObject(String(cipher.doFinal(data)))
            // Before there could be several, the recorder itself was saved.
            (saved.optJSONArray("devices") ?: JSONArray(listOf(saved))).objects().map {
                val cameras = it.getJSONArray("cameras").objects().map { c -> Camera(c.getInt("number"), c.getString("path"), c.optString("light").ifEmpty { null }) }
                Nvr(it.getString("host"), it.getInt("port"), it.getString("user"), it.getString("password"), cameras, it.optString("name"))
            }.filter { it.cameras.isNotEmpty() }
        }.orEmpty()
    } catch (e: Exception) { // Key stores fail in many ways, and none of them may stop the screen from opening.
        Log.w("TellySkin", "Cannot read the saved recorder: ${e.javaClass.simpleName}")
        emptyList()
    }

    private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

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
fun cameraNumbers(context: Context): List<Int> = numbers(numbersFile(context))

fun saveCameraNumbers(context: Context, cameras: List<Camera>) = saveNumbers(numbersFile(context), cameras.map { it.number })

private fun numbers(file: File): List<Int> = try {
    file.readText().split(",").mapNotNull(String::toIntOrNull)
} catch (e: IOException) { // Nothing saved yet.
    emptyList()
}

private fun saveNumbers(file: File, numbers: List<Int>) = try {
    file.writeText(numbers.joinToString(","))
} catch (e: IOException) {
    Log.w("TellySkin", "Cannot save ${file.name}", e)
    Unit
}

private fun numbersFile(context: Context) = File(context.filesDir, "cameras.txt")

/** The cameras that the Cameras icon opens, or empty for the first one. A file, because both processes use it. */
fun defaultView(context: Context): List<Int> = numbers(viewFile(context)).let { if (it.size > 1) multiCam(context) else it }

/** Several cameras stand for MultiCam, so the icon follows later changes to it. */
fun saveDefaultView(context: Context, numbers: List<Int>) {
    if (numbers.size > 1) saveMultiCam(context, numbers)
    saveNumbers(viewFile(context), numbers)
}

/** The cameras chosen for MultiCam, or empty when none were. An earlier version kept them only as the default view. */
fun multiCam(context: Context): List<Int> = numbers(multiFile(context)).ifEmpty { numbers(viewFile(context)).takeIf { it.size > 1 }.orEmpty() }

fun saveMultiCam(context: Context, numbers: List<Int>) = saveNumbers(multiFile(context), numbers)

private fun multiFile(context: Context) = File(context.filesDir, "camera-multi.txt")

private fun viewFile(context: Context) = File(context.filesDir, "camera-view.txt")

/** The names the user gave, by number. Both processes use this file, so it is read each time. */
fun cameraNames(context: Context): Map<Int, String> = try {
    JSONObject(namesFile(context).readText()).run { keys().asSequence().associate { it.toInt() to getString(it) } }
} catch (e: IOException) { // No names yet.
    emptyMap()
} catch (e: Exception) {
    Log.w("TellySkin", "Cannot read the names of the cameras", e)
    emptyMap()
}

/** An empty name brings back "Camera 1". */
fun nameCamera(context: Context, number: Int, name: String) = saveNames(context, cameraNames(context) - number + listOf(number to name.trim()).filter { it.second.isNotEmpty() })

/** Forgets the names of cameras that are gone, or a new one would get them. */
fun keepNames(context: Context, numbers: Set<Int>) = saveNames(context, cameraNames(context).filterKeys { it in numbers })

private fun saveNames(context: Context, names: Map<Int, String>) = try {
    namesFile(context).writeText(JSONObject(names.mapKeys { it.key.toString() }).toString())
} catch (e: IOException) {
    Log.w("TellySkin", "Cannot save the names of the cameras", e)
    Unit
}

private fun namesFile(context: Context) = File(context.filesDir, "camera-names.json")

fun cameraName(context: Context, numbers: List<Int>): String = cameraNames(context).let { names -> when {
    numbers.size == 1 -> names[numbers[0]] ?: if (numbers[0] == 0) context.getString(R.string.all_cameras) else context.getString(R.string.camera, numbers[0])
    numbers.any { it in names } -> numbers.joinToString(", ") { names[it] ?: context.getString(R.string.camera, it) }
    else -> context.getString(R.string.camera_group, numbers.joinToString(", "))
} }
