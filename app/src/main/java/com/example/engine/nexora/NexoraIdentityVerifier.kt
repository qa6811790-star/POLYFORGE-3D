package com.example.engine.nexora

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographic identity and handshake verification for NEXORA @CONNECT.
 *
 * The official connection code `AQZ2AQR5R-POLYFORGE` is NEVER accepted as a secret.
 * Authentication uses:
 *  1. Real Android Binder UID -> PackageManager package ownership check.
 *  2. SHA-256 signing certificate digest extraction (API 28+ signingInfo, API 24-27 fallback).
 *  3. CSPRNG short-lived pairing token + per-challenge nonce.
 *  4. Constant-time HMAC-SHA256 challenge-response proof verification.
 */
object NexoraIdentityVerifier {

  private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
  private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")
  private val HEX_CHARS = "0123456789abcdef"
  private val secureRandom = SecureRandom()

  fun isValidPackageName(pkg: String): Boolean = PACKAGE_NAME_REGEX.matches(pkg.trim())

  fun normalizeSha256(raw: String): String =
    raw.trim().replace(":", "").replace(" ", "").lowercase()

  fun isValidSha256Hex(raw: String): Boolean = SHA256_HEX_REGEX.matches(normalizeSha256(raw))

  fun randomHex(byteCount: Int): String {
    val bytes = ByteArray(byteCount)
    secureRandom.nextBytes(bytes)
    return bytesToHex(bytes)
  }

  fun sha256Hex(bytes: ByteArray): String =
    bytesToHex(MessageDigest.getInstance("SHA-256").digest(bytes))

  fun bytesToHex(bytes: ByteArray): String {
    val sb = StringBuilder(bytes.size * 2)
    for (b in bytes) {
      val v = b.toInt() and 0xFF
      sb.append(HEX_CHARS[v ushr 4])
      sb.append(HEX_CHARS[v and 0x0F])
    }
    return sb.toString()
  }

  /**
   * Computes HMAC-SHA256(keyHexUtf8, "$challengeId|$nonceHex|$clientPackage|$clientCertSha256").
   * Shared algorithm documented in docs/NEXORA_CONNECT_PROTOCOL.md for CHAT LUFASH and future clients.
   */
  fun computeChallengeProofHex(
    proofKeyHex: String,
    challengeId: String,
    nonceHex: String,
    clientPackage: String,
    clientCertSha256: String,
  ): String {
    val message = "$challengeId|$nonceHex|${clientPackage.trim()}|${normalizeSha256(clientCertSha256)}"
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(proofKeyHex.toByteArray(Charsets.UTF_8), "HmacSHA256"))
    return bytesToHex(mac.doFinal(message.toByteArray(Charsets.UTF_8)))
  }

  fun verifyChallengeProofConstantTime(expectedHex: String, providedHex: String): Boolean {
    val exp = expectedHex.trim().lowercase().toByteArray(Charsets.US_ASCII)
    val prov = providedHex.trim().lowercase().toByteArray(Charsets.US_ASCII)
    if (exp.isEmpty() || prov.isEmpty()) return false
    return MessageDigest.isEqual(exp, prov)
  }

  fun verifyCertMatchConstantTime(
    installedCerts: Collection<String>,
    pinnedCertSha256: String,
  ): Boolean {
    val pinned = normalizeSha256(pinnedCertSha256)
    if (!SHA256_HEX_REGEX.matches(pinned)) return false
    val pinnedBytes = pinned.toByteArray(Charsets.US_ASCII)
    for (raw in installedCerts) {
      val candidate = normalizeSha256(raw)
      if (!SHA256_HEX_REGEX.matches(candidate)) continue
      if (MessageDigest.isEqual(candidate.toByteArray(Charsets.US_ASCII), pinnedBytes)) {
        return true
      }
    }
    return false
  }

  /**
   * Resolves the real Android Binder caller UID, packages, and SHA-256 signing certificates.
   */
  fun resolveBinderCaller(context: Context): NexoraCallerIdentity {
    val uid = Binder.getCallingUid()
    val pm = context.packageManager
    val pkgs = try {
      pm.getPackagesForUid(uid)?.toList().orEmpty()
    } catch (_: SecurityException) {
      emptyList()
    }
    val certsByPkg = LinkedHashMap<String, List<String>>()
    for (pkg in pkgs) {
      val digests = getSigningCertSha256List(pm, pkg)
      if (digests.isNotEmpty()) {
        certsByPkg[pkg] = digests
      }
    }
    return NexoraCallerIdentity(
      uid = uid,
      packageNames = pkgs,
      certSha256ByPackage = certsByPkg,
      isTrustedSelfCall = uid == android.os.Process.myUid(),
    )
  }

  @Suppress("DEPRECATION")
  fun getSigningCertSha256List(pm: PackageManager, packageName: String): List<String> {
    return try {
      val pkgInfo: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageInfo(
          packageName,
          PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
        )
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
      } else {
        pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
      }
      val certBytes: List<ByteArray> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val signingInfo = pkgInfo.signingInfo ?: return emptyList()
        val sigs = if (signingInfo.hasMultipleSigners()) {
          signingInfo.apkContentsSigners
        } else {
          signingInfo.signingCertificateHistory
        }
        sigs?.map { it.toByteArray() } ?: emptyList()
      } else {
        pkgInfo.signatures?.map { it.toByteArray() } ?: emptyList()
      }
      certBytes.map { sha256Hex(it) }
    } catch (_: Exception) {
      emptyList()
    }
  }
}
