package com.pwnall.pwnger

import android.security.keystore.KeyGenParameterSpec
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey

/** The phone's key store: a computer has none, so the keys live in memory. */
@Suppress("DEPRECATION") // The compiler knows no other constructor here.
object Vault {
    val keys = mutableMapOf<String, SecretKey>()

    /** The phone has no fingerprint at all. */
    var empty = false

    fun install() {
        keys.clear()
        empty = false
        Security.removeProvider("AndroidKeyStore")
        Security.addProvider(object : Provider("AndroidKeyStore", 1.0, "for tests") {
            init {
                put("KeyStore.AndroidKeyStore", Shelf::class.java.name)
                put("KeyGenerator.AES", Forge::class.java.name)
            }
        })
    }

    class Forge : KeyGeneratorSpi() {
        override fun engineInit(random: SecureRandom?) = Unit
        override fun engineInit(size: Int, random: SecureRandom?) = Unit
        private var name = ""

        override fun engineInit(spec: AlgorithmParameterSpec?, random: SecureRandom?) {
            name = (spec as KeyGenParameterSpec).keystoreAlias
        }

        override fun engineGenerateKey(): SecretKey {
            check(!empty) { "no fingerprints" }
            val real = Security.getProviders("KeyGenerator.AES").first { it.name != "AndroidKeyStore" }
            return KeyGenerator.getInstance("AES", real).run { init(256); generateKey() }.also { keys[name] = it }
        }
    }

    class Shelf : KeyStoreSpi() {
        override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
        override fun engineGetKey(alias: String, password: CharArray?): Key? = keys[alias]
        override fun engineDeleteEntry(alias: String) = Unit.also { keys.remove(alias) }
        override fun engineContainsAlias(alias: String) = alias in keys
        override fun engineIsKeyEntry(alias: String) = alias in keys
        override fun engineIsCertificateEntry(alias: String) = false
        override fun engineSize() = keys.size
        override fun engineAliases() = Collections.enumeration(keys.keys)
        override fun engineGetCertificate(alias: String): Certificate? = null
        override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null
        override fun engineGetCertificateAlias(cert: Certificate?): String? = null
        override fun engineGetCreationDate(alias: String): Date? = null
        override fun engineSetKeyEntry(alias: String, key: Key?, password: CharArray?, chain: Array<out Certificate>?) = Unit
        override fun engineSetKeyEntry(alias: String, key: ByteArray?, chain: Array<out Certificate>?) = Unit
        override fun engineSetCertificateEntry(alias: String, cert: Certificate?) = Unit
        override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
    }
}
