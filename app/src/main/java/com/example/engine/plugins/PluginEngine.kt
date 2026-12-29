package com.example.engine.plugins

import android.content.Context
import com.example.engine.math.Vec3
import com.example.engine.scene.LightSettings
import com.example.engine.scene.LightType
import com.example.engine.scene.MaterialData
import com.example.engine.scene.ObjectType
import com.example.engine.scene.PrimitiveGeometry
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.Transform
import com.example.engine.vfx.VfxPreset
import com.example.engine.vfx.VfxSettings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/**
 * Step 49 – Secure Declarative Plugin / Add-on System.
 *
 * Security & Google Play Policy Compliance:
 * - ZERO dynamic code loading (no .dex, .jar, .so, DexClassLoader, reflection, or shell execution).
 * - Plugins are strictly validated, checksummed JSON action manifests (.pfplugin.json) executed
 *   by a pure-Kotlin sandboxed interpreter ONLY after explicit user permission approval.
 * - Cannot write/delete arbitrary files on disk; scene mutations return a new immutable SceneData
 *   copy so the Studio Undo stack can always roll back.
 */
const val POLYFORGE_PLUGIN_API_VERSION = 1
const val MAX_PLUGIN_JSON_BYTES = 512 * 1024

enum class PluginCategory(val label: String) {
  MODELING("Modeling"),
  MATERIALS("Materials"),
  LIGHTING("Lighting"),
  CAMERA("Camera"),
  VFX("VFX"),
  UTILITY("Utility"),
}

enum class PluginPermission(val label: String, val riskNote: String) {
  SCENE_READ("Read Scene", "Inspect object names and counts"),
  SCENE_CREATE_OBJECT("Create Objects", "Add meshes, lights, or cameras to the scene"),
  MATERIAL_WRITE("Create Materials", "Add PBR materials to the scene palette"),
  VFX_CONFIGURE("Configure VFX", "Update particle emitter presets and parameters"),
  CAMERA_PRESET("Camera Rig", "Add camera setups and framing"),
}

sealed class PluginAction {
  data class AddPrimitive(
    val name: String,
    val primitive: String,
    val pos: Vec3,
    val scale: Vec3,
    val materialKey: String? = null,
  ) : PluginAction()

  data class AddMaterial(
    val key: String,
    val name: String,
    val r: Float,
    val g: Float,
    val b: Float,
    val metallic: Float,
    val roughness: Float,
  ) : PluginAction()

  data class AddLight(
    val name: String,
    val lightType: LightType,
    val pos: Vec3,
    val intensity: Float,
    val r: Float,
    val g: Float,
    val b: Float,
  ) : PluginAction()

  data class ConfigureVfx(
    val preset: VfxPreset,
    val particleCount: Int,
    val intensity: Float,
  ) : PluginAction()
}

data class PluginManifest(
  val id: String,
  val name: String,
  val version: String,
  val versionCode: Int,
  val author: String,
  val description: String,
  val category: PluginCategory,
  val minApiVersion: Int = 1,
  val maxApiVersion: Int = POLYFORGE_PLUGIN_API_VERSION,
  val permissions: Set<PluginPermission> = emptySet(),
  val actions: List<PluginAction> = emptyList(),
  val settingsDefaults: Map<String, String> = emptyMap(),
  val sha256: String = "",
)

data class InstalledPlugin(
  val manifest: PluginManifest,
  val enabled: Boolean = false,
  val approvedPermissions: Set<PluginPermission> = emptySet(),
  val customSettings: Map<String, String> = emptyMap(),
  val installedAt: Long = System.currentTimeMillis(),
  val lastError: String? = null,
)

data class PluginValidationResult(
  val isValid: Boolean,
  val manifest: PluginManifest? = null,
  val errors: List<String> = emptyList(),
)

data class PluginExecutionResult(
  val success: Boolean,
  val updatedScene: SceneData,
  val updatedVfx: VfxSettings?,
  val summary: String,
  val error: String? = null,
)

data class PluginErrorLog(
  val pluginId: String,
  val message: String,
  val timestamp: Long = System.currentTimeMillis(),
)

object PluginEngine {

  private const val STORE_FILE = "installed_plugins.json"
  private const val ERROR_LOG_FILE = "plugin_errors.json"
  private val ID_REGEX = Regex("^[a-zA-Z0-9._-]{3,64}$")
  private val FORBIDDEN_TOKENS = listOf("dexclassloader", "runtime.getruntime", "processbuilder", "<script", ".so", ".dex", ".jar")

  fun sha256Hex(content: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
  }

  /** Strictly validates an untrusted plugin JSON package before installation or execution. */
  fun validatePackage(rawJson: String): PluginValidationResult {
    val errors = mutableListOf<String>()
    if (rawJson.toByteArray(Charsets.UTF_8).size > MAX_PLUGIN_JSON_BYTES) {
      return PluginValidationResult(false, errors = listOf("Package exceeds 512 KB sandbox limit."))
    }
    val lower = rawJson.lowercase()
    FORBIDDEN_TOKENS.firstOrNull { lower.contains(it) }?.let { bad ->
      return PluginValidationResult(false, errors = listOf("Blocked unsafe executable payload token: '$bad'. Only declarative JSON actions are permitted."))
    }
    return runCatching {
      val root = JSONObject(rawJson)
      val id = root.optString("id", "").trim()
      if (!ID_REGEX.matches(id)) errors.add("Invalid plugin id (must match a-zA-Z0-9._-, 3-64 chars).")
      val name = root.optString("name", "").trim()
      if (name.length !in 2..60) errors.add("Plugin name must be 2–60 characters.")
      val version = root.optString("version", "1.0.0").trim()
      val versionCode = root.optInt("versionCode", 1)
      if (versionCode < 1) errors.add("versionCode must be >= 1.")
      val author = root.optString("author", "Unknown").take(60)
      val description = root.optString("description", "").take(300)
      val minApi = root.optInt("minApiVersion", 1)
      val maxApi = root.optInt("maxApiVersion", POLYFORGE_PLUGIN_API_VERSION)
      if (POLYFORGE_PLUGIN_API_VERSION !in minApi..maxApi) {
        errors.add("Incompatible API version ($minApi..$maxApi); host supports API $POLYFORGE_PLUGIN_API_VERSION.")
      }
      val cat = PluginCategory.entries.firstOrNull { it.name == root.optString("category") } ?: PluginCategory.UTILITY

      val permsArr = root.optJSONArray("permissions") ?: JSONArray()
      val perms = linkedSetOf<PluginPermission>()
      for (i in 0 until permsArr.length()) {
        val raw = permsArr.optString(i)
        val p = PluginPermission.entries.firstOrNull { it.name == raw }
        if (p == null) errors.add("Unknown permission '$raw'.") else perms.add(p)
      }

      val actionsArr = root.optJSONArray("actions") ?: JSONArray()
      if (actionsArr.length() > 32) errors.add("Too many actions (max 32 per plugin).")
      val actions = mutableListOf<PluginAction>()
      for (i in 0 until minOf(actionsArr.length(), 32)) {
        val ao = actionsArr.optJSONObject(i) ?: continue
        when (val kind = ao.optString("type")) {
          "ADD_PRIMITIVE" -> actions.add(
            PluginAction.AddPrimitive(
              name = ao.optString("name", "Plugin Mesh").take(50),
              primitive = ao.optString("primitive", "CUBE").uppercase(),
              pos = Vec3(ao.optDouble("x", 0.0).toFloat(), ao.optDouble("y", 0.5).toFloat(), ao.optDouble("z", 0.0).toFloat()),
              scale = Vec3(ao.optDouble("sx", 1.0).toFloat().coerceIn(0.05f, 20f), ao.optDouble("sy", 1.0).toFloat().coerceIn(0.05f, 20f), ao.optDouble("sz", 1.0).toFloat().coerceIn(0.05f, 20f)),
              materialKey = ao.optString("materialKey", "").ifBlank { null },
            ),
          )
          "ADD_MATERIAL" -> actions.add(
            PluginAction.AddMaterial(
              key = ao.optString("key", "mat_$i").take(40),
              name = ao.optString("name", "Plugin Material").take(50),
              r = ao.optDouble("r", 0.7).toFloat().coerceIn(0f, 1f),
              g = ao.optDouble("g", 0.7).toFloat().coerceIn(0f, 1f),
              b = ao.optDouble("b", 0.7).toFloat().coerceIn(0f, 1f),
              metallic = ao.optDouble("metallic", 0.2).toFloat().coerceIn(0f, 1f),
              roughness = ao.optDouble("roughness", 0.4).toFloat().coerceIn(0.04f, 1f),
            ),
          )
          "ADD_LIGHT" -> actions.add(
            PluginAction.AddLight(
              name = ao.optString("name", "Plugin Light").take(50),
              lightType = LightType.entries.firstOrNull { it.name == ao.optString("lightType") } ?: LightType.POINT,
              pos = Vec3(ao.optDouble("x", 3.0).toFloat(), ao.optDouble("y", 4.0).toFloat(), ao.optDouble("z", 3.0).toFloat()),
              intensity = ao.optDouble("intensity", 1.5).toFloat().coerceIn(0.1f, 8f),
              r = ao.optDouble("r", 1.0).toFloat().coerceIn(0f, 1f),
              g = ao.optDouble("g", 0.96).toFloat().coerceIn(0f, 1f),
              b = ao.optDouble("b", 0.9).toFloat().coerceIn(0f, 1f),
            ),
          )
          "CONFIGURE_VFX" -> actions.add(
            PluginAction.ConfigureVfx(
              preset = VfxPreset.entries.firstOrNull { it.name == ao.optString("preset") } ?: VfxPreset.MAGIC,
              particleCount = ao.optInt("count", 180).coerceIn(32, 600),
              intensity = ao.optDouble("intensity", 1.0).toFloat().coerceIn(0.2f, 2f),
            ),
          )
          else -> errors.add("Unsupported action type '$kind'.")
        }
      }

      val settingsObj = root.optJSONObject("settingsDefaults")
      val settingsMap = linkedMapOf<String, String>()
      if (settingsObj != null) {
        val keys = settingsObj.keys()
        while (keys.hasNext()) {
          val k = keys.next().take(40)
          settingsMap[k] = settingsObj.optString(k, "").take(80)
        }
      }

      if (errors.isNotEmpty()) {
        PluginValidationResult(false, errors = errors)
      } else {
        PluginValidationResult(
          isValid = true,
          manifest = PluginManifest(
            id = id,
            name = name,
            version = version,
            versionCode = versionCode,
            author = author,
            description = description,
            category = cat,
            minApiVersion = minApi,
            maxApiVersion = maxApi,
            permissions = perms,
            actions = actions,
            settingsDefaults = settingsMap,
            sha256 = sha256Hex(rawJson),
          ),
        )
      }
    }.getOrElse {
      PluginValidationResult(false, errors = listOf("Invalid JSON manifest: ${it.message}"))
    }
  }

  /**
   * Executes a validated, enabled plugin in a pure-Kotlin sandbox enforcing explicit permission grants.
   */
  fun executePlugin(
    plugin: InstalledPlugin,
    scene: SceneData,
    currentVfx: VfxSettings,
  ): PluginExecutionResult {
    if (!plugin.enabled) {
      return PluginExecutionResult(false, scene, null, "", "Plugin is disabled. Enable it first.")
    }
    val required = plugin.manifest.permissions
    val missing = required - plugin.approvedPermissions
    if (missing.isNotEmpty()) {
      return PluginExecutionResult(
        false, scene, null, "",
        "Missing user-approved permissions: ${missing.joinToString { it.label }}",
      )
    }
    return try {
      var nextScene = scene
      var nextVfx: VfxSettings? = null
      val matMap = mutableMapOf<String, String>()
      var createdCount = 0

      for (action in plugin.manifest.actions) {
        when (action) {
          is PluginAction.AddMaterial -> {
            if (PluginPermission.MATERIAL_WRITE !in plugin.approvedPermissions) {
              return PluginExecutionResult(false, scene, null, "", "Action requires MATERIAL_WRITE permission.")
            }
            val matId = "mat_plg_${UUID.randomUUID().toString().take(8)}"
            val mat = MaterialData(
              id = matId,
              name = action.name,
              baseColor = floatArrayOf(action.r, action.g, action.b, 1f),
              metallic = action.metallic,
              roughness = action.roughness,
              category = "Plugin",
            )
            nextScene = nextScene.copy(materials = nextScene.materials + (matId to mat))
            matMap[action.key] = matId
            createdCount++
          }
          is PluginAction.AddPrimitive -> {
            if (PluginPermission.SCENE_CREATE_OBJECT !in plugin.approvedPermissions) {
              return PluginExecutionResult(false, scene, null, "", "Action requires SCENE_CREATE_OBJECT permission.")
            }
            val matId = action.materialKey?.let { matMap[it] } ?: nextScene.materials.keys.firstOrNull() ?: "mat_default_cube"
            val prim = when (action.primitive) {
              "SPHERE" -> PrimitiveGeometry.createSphere(0.75f, 20, 14, matId)
              "CYLINDER" -> PrimitiveGeometry.createCylinder(0.55f, 2.0f, 20, matId)
              "CONE" -> PrimitiveGeometry.createCone(0.65f, 1.8f, 20, matId)
              "TORUS" -> PrimitiveGeometry.createTorus(0.75f, 0.25f, 24, 14, matId)
              "PLANE" -> PrimitiveGeometry.createPlane(2.0f, 2.0f, matId)
              else -> PrimitiveGeometry.createCube(1.0f, matId)
            }
            val obj = SceneObject(
              id = "obj_plg_${UUID.randomUUID().toString().take(8)}",
              name = action.name,
              type = ObjectType.MESH,
              transform = Transform(position = action.pos, scale = action.scale),
              primitives = listOf(prim),
              materialId = matId,
            )
            nextScene = nextScene.copy(objects = nextScene.objects + obj)
            createdCount++
          }
          is PluginAction.AddLight -> {
            if (PluginPermission.SCENE_CREATE_OBJECT !in plugin.approvedPermissions) {
              return PluginExecutionResult(false, scene, null, "", "Action requires SCENE_CREATE_OBJECT permission.")
            }
            val obj = SceneObject(
              id = "lgt_plg_${UUID.randomUUID().toString().take(8)}",
              name = action.name,
              type = ObjectType.LIGHT,
              transform = Transform(position = action.pos),
              lightSettings = LightSettings(
                type = action.lightType,
                colorRgb = floatArrayOf(action.r, action.g, action.b),
                intensity = action.intensity,
              ),
            )
            nextScene = nextScene.copy(objects = nextScene.objects + obj)
            createdCount++
          }
          is PluginAction.ConfigureVfx -> {
            if (PluginPermission.VFX_CONFIGURE !in plugin.approvedPermissions) {
              return PluginExecutionResult(false, scene, null, "", "Action requires VFX_CONFIGURE permission.")
            }
            nextVfx = currentVfx.copy(
              enabled = true,
              playing = true,
              preset = action.preset,
              particleCount = action.particleCount,
              fireIntensity = action.intensity,
              smokeDensity = action.intensity,
            )
            createdCount++
          }
        }
      }
      PluginExecutionResult(true, nextScene, nextVfx, "Ran ${plugin.manifest.name}: applied $createdCount action(s).")
    } catch (t: Throwable) {
      PluginExecutionResult(false, scene, null, "", "Plugin runtime isolated error: ${t.message}")
    }
  }

  /** Curated, verified built-in example plugin JSON packages demonstrating the SDK. */
  fun builtInExamplePackages(): List<String> = listOf(
    """
    {
      "id": "com.polyforge.scifi_pillars",
      "name": "Sci-Fi Pillar Kit",
      "version": "1.0.0",
      "versionCode": 1,
      "author": "POLYFORGE SDK",
      "description": "Adds a brushed titanium material and twin sci-fi energy pillars.",
      "category": "MODELING",
      "minApiVersion": 1,
      "maxApiVersion": 1,
      "permissions": ["MATERIAL_WRITE", "SCENE_CREATE_OBJECT"],
      "settingsDefaults": { "spacing": "3.2" },
      "actions": [
        { "type": "ADD_MATERIAL", "key": "titanium", "name": "Brushed Titanium", "r": 0.68, "g": 0.72, "b": 0.78, "metallic": 0.92, "roughness": 0.28 },
        { "type": "ADD_PRIMITIVE", "name": "Pillar Left", "primitive": "CYLINDER", "x": -1.6, "y": 1.0, "z": 0.0, "sx": 0.6, "sy": 1.4, "sz": 0.6, "materialKey": "titanium" },
        { "type": "ADD_PRIMITIVE", "name": "Pillar Right", "primitive": "CYLINDER", "x": 1.6, "y": 1.0, "z": 0.0, "sx": 0.6, "sy": 1.4, "sz": 0.6, "materialKey": "titanium" }
      ]
    }
    """.trimIndent(),
    """
    {
      "id": "com.polyforge.three_point_rig",
      "name": "Studio 3-Point Lights",
      "version": "1.1.0",
      "versionCode": 2,
      "author": "POLYFORGE SDK",
      "description": "Creates a classic warm key, cool fill, and crisp rim lighting setup.",
      "category": "LIGHTING",
      "minApiVersion": 1,
      "maxApiVersion": 1,
      "permissions": ["SCENE_CREATE_OBJECT"],
      "settingsDefaults": { "intensityScale": "1.0" },
      "actions": [
        { "type": "ADD_LIGHT", "name": "Warm Key", "lightType": "SPOT", "x": 4.2, "y": 5.0, "z": 4.2, "intensity": 2.4, "r": 1.0, "g": 0.92, "b": 0.80 },
        { "type": "ADD_LIGHT", "name": "Cool Fill", "lightType": "AREA", "x": -4.5, "y": 3.0, "z": 3.5, "intensity": 1.1, "r": 0.72, "g": 0.86, "b": 1.0 },
        { "type": "ADD_LIGHT", "name": "Rim Back", "lightType": "POINT", "x": 0.0, "y": 3.8, "z": -5.0, "intensity": 1.9, "r": 0.9, "g": 0.95, "b": 1.0 }
      ]
    }
    """.trimIndent(),
    """
    {
      "id": "com.polyforge.arcane_vfx",
      "name": "Arcane Energy VFX",
      "version": "1.0.0",
      "versionCode": 1,
      "author": "POLYFORGE SDK",
      "description": "Configures swirling arcane magic particles and glowing core ring.",
      "category": "VFX",
      "minApiVersion": 1,
      "maxApiVersion": 1,
      "permissions": ["MATERIAL_WRITE", "SCENE_CREATE_OBJECT", "VFX_CONFIGURE"],
      "settingsDefaults": { "particles": "220" },
      "actions": [
        { "type": "ADD_MATERIAL", "key": "arcane", "name": "Arcane Core", "r": 0.35, "g": 0.85, "b": 1.0, "metallic": 0.4, "roughness": 0.18 },
        { "type": "ADD_PRIMITIVE", "name": "Runic Ring", "primitive": "TORUS", "x": 0.0, "y": 0.9, "z": 0.0, "sx": 1.2, "sy": 1.2, "sz": 1.2, "materialKey": "arcane" },
        { "type": "CONFIGURE_VFX", "preset": "MAGIC", "count": 220, "intensity": 1.35 }
      ]
    }
    """.trimIndent(),
  )

  /** Checks whether a newer version of an installed plugin is available from a candidate manifest. */
  fun isUpdateAvailable(installed: InstalledPlugin, candidate: PluginManifest): Boolean =
    installed.manifest.id == candidate.id && candidate.versionCode > installed.manifest.versionCode

  fun saveInstalledPlugins(context: Context, plugins: List<InstalledPlugin>, rawManifests: Map<String, String>) {
    runCatching {
      val arr = JSONArray()
      plugins.forEach { p ->
        arr.put(
          JSONObject().apply {
            put("id", p.manifest.id)
            put("enabled", p.enabled)
            put("installedAt", p.installedAt)
            put("rawJson", rawManifests[p.manifest.id] ?: "")
            put("approvedPermissions", JSONArray(p.approvedPermissions.map { it.name }))
            val sObj = JSONObject()
            p.customSettings.forEach { (k, v) -> sObj.put(k, v) }
            put("customSettings", sObj)
            put("lastError", p.lastError ?: JSONObject.NULL)
          },
        )
      }
      File(context.filesDir, STORE_FILE).writeText(arr.toString(2))
    }
  }

  fun loadInstalledPlugins(context: Context): Pair<List<InstalledPlugin>, Map<String, String>> {
    val file = File(context.filesDir, STORE_FILE)
    if (!file.exists()) return emptyList<InstalledPlugin>() to emptyMap()
    return runCatching {
      val arr = JSONArray(file.readText())
      val list = mutableListOf<InstalledPlugin>()
      val raws = mutableMapOf<String, String>()
      for (i in 0 until arr.length()) {
        val o = arr.getJSONObject(i)
        val raw = o.optString("rawJson", "")
        if (raw.isBlank()) continue
        val valRes = validatePackage(raw)
        val manifest = valRes.manifest ?: continue
        val permsArr = o.optJSONArray("approvedPermissions") ?: JSONArray()
        val approved = (0 until permsArr.length()).mapNotNull { pi ->
          PluginPermission.entries.firstOrNull { it.name == permsArr.optString(pi) }
        }.toSet()
        val sObj = o.optJSONObject("customSettings")
        val settings = linkedMapOf<String, String>()
        if (sObj != null) {
          val keys = sObj.keys()
          while (keys.hasNext()) {
            val k = keys.next()
            settings[k] = sObj.optString(k, "")
          }
        }
        list.add(
          InstalledPlugin(
            manifest = manifest,
            enabled = o.optBoolean("enabled", false),
            approvedPermissions = approved,
            customSettings = settings,
            installedAt = o.optLong("installedAt", System.currentTimeMillis()),
            lastError = if (o.isNull("lastError")) null else o.optString("lastError"),
          ),
        )
        raws[manifest.id] = raw
      }
      list to raws
    }.getOrDefault(emptyList<InstalledPlugin>() to emptyMap())
  }

  fun appendErrorLog(context: Context, entry: PluginErrorLog) {
    runCatching {
      val existing = loadErrorLogs(context).toMutableList()
      existing.add(0, entry)
      val arr = JSONArray()
      existing.take(50).forEach { e ->
        arr.put(JSONObject().apply { put("pluginId", e.pluginId); put("message", e.message); put("timestamp", e.timestamp) })
      }
      File(context.filesDir, ERROR_LOG_FILE).writeText(arr.toString(2))
    }
  }

  fun loadErrorLogs(context: Context): List<PluginErrorLog> {
    val file = File(context.filesDir, ERROR_LOG_FILE)
    if (!file.exists()) return emptyList()
    return runCatching {
      val arr = JSONArray(file.readText())
      (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        PluginErrorLog(
          pluginId = o.optString("pluginId", ""),
          message = o.optString("message", ""),
          timestamp = o.optLong("timestamp", 0L),
        )
      }
    }.getOrDefault(emptyList())
  }
}
