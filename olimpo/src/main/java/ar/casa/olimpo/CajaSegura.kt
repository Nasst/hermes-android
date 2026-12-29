package ar.casa.olimpo

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Guarda el token cifrado con una clave AES-GCM del Android Keystore. Nunca lo escribe en claro ni en logs. */
class CajaSegura(context: Context) {
    private val prefs = context.getSharedPreferences("olimpo_seguro", Context.MODE_PRIVATE)
    private val alias = "olimpo_token"

    private fun clave(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore")
        ks.load(null)
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun guardar(token: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, clave())
        val cifrado = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        val datos = byteArrayOf(iv.size.toByte()) + iv + cifrado
        prefs.edit().putString("token", Base64.encodeToString(datos, Base64.NO_WRAP)).apply()
    }

    fun leer(): String? {
        val guardado = prefs.getString("token", null) ?: return null
        return try {
            val datos = Base64.decode(guardado, Base64.NO_WRAP)
            val n = datos[0].toInt()
            val iv = datos.copyOfRange(1, 1 + n)
            val cifrado = datos.copyOfRange(1 + n, datos.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, clave(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cifrado), Charsets.UTF_8)
        } catch (_: Exception) {
            borrar()
            null
        }
    }

    fun borrar() {
        prefs.edit().remove("token").apply()
    }
}
