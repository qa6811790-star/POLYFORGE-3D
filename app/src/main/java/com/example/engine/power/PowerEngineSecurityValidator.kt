package com.example.engine.power

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * Security verification result before POLYFORGE binds to an external Power Engine service.
 */
sealed interface PowerEngineVerificationResult {
  data class Verified(
    val componentName: ComponentName,
    val matchedCertSha256: String,
  ) : PowerEngineVerificationResult

  data class NotConfigured(val reason: String) : PowerEngineVerificationResult
  data class NotInstalled(val reason: String) : PowerEngineVerificationResult
  data class Rejected(val reason: String) : PowerEngineVerificationResult
}

/**
 * Enforces explicit component targeting, package presence checks, exported service checks,
 * and constant-time SHA-256 signing certificate verification before any bindService() call.
 *
 * Does not request root privileges or bypass Android sandboxing.
 */
object PowerEngineSecurityValidator {

  private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
  private val CLASS_NAME_REGEX = Regex("^[a-zA-Z_$][a-zA-Z0-9_$]*(\\.[a-zA-Z_$][a-zA-Z0-9_$]*)+$")
  private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")

  fun normalizeSha256(raw: String): String {
    return raw.trim()
      .replace(":", "")
      .replace(" ", "")
      .lowercase()
  }

  fun computeSha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    val sb = StringBuilder(digest.size * 2)
    for (b in digest) {
      val v = b.toInt() and 0xFF
      sb.append(HEX_CHARS[v ushr 4])
      sb.append(HEX_CHARS[v and 0x0F])
    }
    return sb.toString()
  }

  fun isValidPackageName(packageName: String): Boolean =
    PACKAGE_NAME_REGEX.matches(packageName.trim())

  fun isValidServiceClassName(className: String): Boolean =
    CLASS_NAME_REGEX.matches(className.trim())

  fun buildExplicitBindIntent(componentName: ComponentName): Intent {
    return Intent().apply {
      component = componentName
    }
  }

  fun verifyCertificateMatch(
    installedCertDigests: Collection<String>,
    allowedCertDigestsRaw: Collection<String>,
  ): String? {
    val normalizedAllowed = allowedCertDigestsRaw
      .map { normalizeSha256(it) }
      .filter { SHA256_HEX_REGEX.matches(it) }
    if (normalizedAllowed.isEmpty() || installedCertDigests.isEmpty()) return null

    for (installedRaw in installedCertDigests) {
      val installed = normalizeSha256(installedRaw)
      if (!SHA256_HEX_REGEX.matches(installed)) continue
      val installedBytes = installed.toByteArray(Charsets.US_ASCII)
      for (allowed in normalizedAllowed) {
        val allowedBytes = allowed.toByteArray(Charsets.US_ASCII)
        if (MessageDigest.isEqual(installedBytes, allowedBytes)) {
          return installed
        }
      }
    }
    return null
  }

  fun verifyEndpoint(
    context: Context,
    config: PowerEngineEndpointConfig,
  ): PowerEngineVerificationResult {
    if (!config.isConfigured) {
      return PowerEngineVerificationResult.NotConfigured(
        "Power Engine package, service class, and signing certificate SHA-256 are not configured yet.",
      )
    }

    val pkg = config.packageName.trim()
    val cls = config.serviceClassName.trim()
    if (!isValidPackageName(pkg)) {
      return PowerEngineVerificationResult.Rejected("Invalid Power Engine package name format.")
    }
    if (!isValidServiceClassName(cls)) {
      return PowerEngineVerificationResult.Rejected("Invalid Power Engine service class name format.")
    }
    if (pkg == context.packageName) {
      return PowerEngineVerificationResult.Rejected("Refusing to bind to self package.")
    }

    val validAllowedCerts = config.allowedSigningCertSha256
      .map { normalizeSha256(it) }
      .filter { SHA256_HEX_REGEX.matches(it) }
    if (validAllowedCerts.isEmpty()) {
      return PowerEngineVerificationResult.Rejected("No valid SHA-256 signing certificate fingerprint configured.")
    }

    val pm = context.packageManager
    val pkgInfo = try {
      getPackageInfoWithSignatures(pm, pkg)
    } catch (_: PackageManager.NameNotFoundException) {
      return PowerEngineVerificationResult.NotInstalled("POLYFORGE POWER ENGINE is not installed.")
    } catch (se: SecurityException) {
      return PowerEngineVerificationResult.Rejected(
        "Package visibility denied (${se.message ?: "check <queries> manifest entry"}).",
      )
    }

    val installedCerts = extractCertSha256Digests(pkgInfo)
    val matchedCert = verifyCertificateMatch(installedCerts, validAllowedCerts)
      ?: return PowerEngineVerificationResult.Rejected(
        "Power Engine signing certificate verification failed.",
      )

    val component = ComponentName(pkg, cls)
    val explicitIntent = buildExplicitBindIntent(component)
    val resolved = try {
      resolveExplicitService(pm, explicitIntent)
    } catch (se: SecurityException) {
      return PowerEngineVerificationResult.Rejected(
        "Service lookup denied (${se.message ?: "security exception"}).",
      )
    } ?: return PowerEngineVerificationResult.NotInstalled(
      "Target Power Engine service component was not found.",
    )

    val serviceInfo = resolved.serviceInfo
      ?: return PowerEngineVerificationResult.Rejected("Resolved component has no service metadata.")
    if (serviceInfo.packageName != pkg || serviceInfo.name != cls) {
      return PowerEngineVerificationResult.Rejected("Resolved service component mismatch.")
    }
    if (!serviceInfo.exported) {
      return PowerEngineVerificationResult.Rejected("Target Power Engine service is not exported.")
    }

    return PowerEngineVerificationResult.Verified(
      componentName = component,
      matchedCertSha256 = matchedCert,
    )
  }

  @Suppress("DEPRECATION")
  private fun getPackageInfoWithSignatures(pm: PackageManager, packageName: String): PackageInfo {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      pm.getPackageInfo(
        packageName,
        PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
      )
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
    } else {
      pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
    }
  }

  @Suppress("DEPRECATION")
  private fun resolveExplicitService(pm: PackageManager, intent: Intent) =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      pm.resolveService(intent, PackageManager.ResolveInfoFlags.of(0L))
    } else {
      pm.resolveService(intent, 0)
    }

  @Suppress("DEPRECATION")
  private fun extractCertSha256Digests(pkgInfo: PackageInfo): List<String> {
    val certBytesList: List<ByteArray> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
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
    return certBytesList.map { computeSha256Hex(it) }
  }

  private const val HEX_CHARS = "0123456789abcdef"
}
