package com.example.engine.assets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import com.example.engine.gltf.GltfImportResult
import com.example.engine.gltf.GltfLoader
import com.example.engine.math.Vec3
import com.example.engine.rig.RiggingEngine
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.AnimationInterpolation
import com.example.engine.scene.AnimationPath
import com.example.engine.scene.AnimationTrack
import com.example.engine.scene.MaterialData
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.PrimitiveGeometry
import com.example.engine.scene.PrimitiveKind
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.Transform
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

enum class AssetCategory(val label: String) {
  CHARACTER("Characters"),
  PROP("Props"),
  ENVIRONMENT("Environments"),
  MATERIAL("Materials"),
  ANIMATION("Animations"),
}

data class AssetEntry(
  val id: String = "asset_${UUID.randomUUID().toString().take(8)}",
  val name: String,
  val category: AssetCategory,
  val fileName: String? = null,
  val thumbnailFileName: String? = null,
  val builtInKey: String? = null,
  val triangleCount: Int = 0,
  val isFavorite: Boolean = false,
  val lastUsedAt: Long = 0L,
  val createdAt: Long = System.currentTimeMillis(),
  val baseColorHex: Int = 0xFF00D4E6.toInt(),
  val metallic: Float = 0.25f,
  val roughness: Float = 0.4f,
)

object AssetLibraryEngine {
  private const val DIR_NAME = "asset_library"
  private const val CATALOG_FILE = "catalog.json"

  private fun libraryDir(context: Context): File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

  fun loadCatalog(context: Context): List<AssetEntry> {
    val file = File(libraryDir(context), CATALOG_FILE)
    if (!file.exists()) {
      val defaults = createStarterAssets()
      generateMissingStarterThumbnails(context, defaults)
      saveCatalog(context, defaults)
      return defaults
    }
    return runCatching {
      val arr = JSONArray(file.readText())
      (0 until arr.length()).map { i -> parseEntry(arr.getJSONObject(i)) }
    }.getOrElse {
      createStarterAssets().also { saveCatalog(context, it) }
    }
  }

  fun saveCatalog(context: Context, entries: List<AssetEntry>) {
    val arr = JSONArray()
    entries.forEach { arr.put(serializeEntry(it)) }
    File(libraryDir(context), CATALOG_FILE).writeText(arr.toString(2))
  }

  fun serializeEntry(e: AssetEntry): JSONObject = JSONObject().apply {
    put("id", e.id)
    put("name", e.name)
    put("category", e.category.name)
    put("fileName", e.fileName ?: JSONObject.NULL)
    put("thumbnailFileName", e.thumbnailFileName ?: JSONObject.NULL)
    put("builtInKey", e.builtInKey ?: JSONObject.NULL)
    put("triangleCount", e.triangleCount)
    put("isFavorite", e.isFavorite)
    put("lastUsedAt", e.lastUsedAt)
    put("createdAt", e.createdAt)
    put("baseColorHex", e.baseColorHex)
    put("metallic", e.metallic.toDouble())
    put("roughness", e.roughness.toDouble())
  }

  fun parseEntry(o: JSONObject): AssetEntry = AssetEntry(
    id = o.getString("id"),
    name = o.getString("name"),
    category = runCatching { AssetCategory.valueOf(o.getString("category")) }.getOrDefault(AssetCategory.PROP),
    fileName = o.optString("fileName").takeIf { it.isNotBlank() && it != "null" },
    thumbnailFileName = o.optString("thumbnailFileName").takeIf { it.isNotBlank() && it != "null" },
    builtInKey = o.optString("builtInKey").takeIf { it.isNotBlank() && it != "null" },
    triangleCount = o.optInt("triangleCount", 0),
    isFavorite = o.optBoolean("isFavorite", false),
    lastUsedAt = o.optLong("lastUsedAt", 0L),
    createdAt = o.optLong("createdAt", 0L),
    baseColorHex = o.optInt("baseColorHex", 0xFF00D4E6.toInt()),
    metallic = o.optDouble("metallic", 0.25).toFloat(),
    roughness = o.optDouble("roughness", 0.4).toFloat(),
  )

  fun filterAssets(
    entries: List<AssetEntry>,
    query: String,
    category: AssetCategory?,
    favoritesOnly: Boolean,
    recentOnly: Boolean,
  ): List<AssetEntry> {
    val q = query.trim().lowercase()
    return entries
      .asSequence()
      .filter { category == null || it.category == category }
      .filter { !favoritesOnly || it.isFavorite }
      .filter { !recentOnly || it.lastUsedAt > 0L }
      .filter { q.isEmpty() || it.name.lowercase().contains(q) || it.category.label.lowercase().contains(q) }
      .let { seq ->
        if (recentOnly) seq.sortedByDescending { it.lastUsedAt }
        else seq.sortedWith(compareByDescending<AssetEntry> { it.isFavorite }.thenBy { it.name })
      }
      .toList()
  }

  fun importModelBytesIntoLibrary(
    context: Context,
    bytes: ByteArray,
    displayName: String,
    category: AssetCategory = AssetCategory.PROP,
  ): Result<AssetEntry> = runCatching {
    val imported = GltfLoader.loadFromBytes(bytes, displayName)
    if (imported is GltfImportResult.Error) error(imported.message)
    val ok = imported as GltfImportResult.Success

    val dir = libraryDir(context)
    val ext = displayName.substringAfterLast('.', "glb").lowercase().let { if (it == "gltf") "gltf" else "glb" }
    val assetId = "asset_${UUID.randomUUID().toString().take(8)}"
    val modelFileName = "$assetId.$ext"
    File(dir, modelFileName).writeBytes(bytes)

    val firstPrim = ok.objects.firstNotNullOfOrNull { it.primitives.firstOrNull() }
    val baseMat = ok.materials.values.firstOrNull()
    val rgb = baseMat?.baseColor ?: floatArrayOf(0f, 0.83f, 0.90f, 1f)
    val colorInt = Color.rgb((rgb[0] * 255).toInt().coerceIn(0, 255), (rgb[1] * 255).toInt().coerceIn(0, 255), (rgb[2] * 255).toInt().coerceIn(0, 255))

    val thumbName = "$assetId.png"
    val thumbBmp = if (firstPrim != null) {
      renderMeshThumbnail(listOf(firstPrim), colorInt, 192)
    } else {
      renderSwatchThumbnail(colorInt, 0.3f, 0.4f, 192)
    }
    FileOutputStream(File(dir, thumbName)).use { thumbBmp.compress(Bitmap.CompressFormat.PNG, 92, it) }
    thumbBmp.recycle()

    val entry = AssetEntry(
      id = assetId,
      name = displayName.substringBeforeLast('.').ifBlank { "Imported Model" },
      category = category,
      fileName = modelFileName,
      thumbnailFileName = thumbName,
      triangleCount = ok.triangleCount,
      baseColorHex = colorInt,
      metallic = baseMat?.metallic ?: 0.25f,
      roughness = baseMat?.roughness ?: 0.4f,
    )
    val existing = loadCatalog(context)
    saveCatalog(context, listOf(entry) + existing)
    entry
  }

  fun importModelUriIntoLibrary(context: Context, uri: Uri, category: AssetCategory = AssetCategory.PROP): Result<AssetEntry> = runCatching {
    val name = com.example.engine.video.VideoSequenceEngine.queryFileName(context, uri) ?: "model.glb"
    val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
      GltfLoader.readStreamBounded(stream, maxBytes = GltfLoader.DEFAULT_MAX_IMPORT_BYTES)
    } ?: error("Unable to read model file")
    importModelBytesIntoLibrary(context, bytes, name, category).getOrThrow()
  }

  fun loadThumbnail(context: Context, entry: AssetEntry): Bitmap? {
    val name = entry.thumbnailFileName ?: return null
    val f = File(libraryDir(context), name)
    if (!f.exists() || f.length() <= 0L || f.length() > 8L * 1024L * 1024L) return null
    return try {
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(f.absolutePath, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
      var sample = 1
      while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 512) sample *= 2
      BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    } catch (_: OutOfMemoryError) {
      null
    } catch (_: Exception) {
      null
    }
  }

  fun deleteAsset(context: Context, entryId: String, current: List<AssetEntry>): List<AssetEntry> {
    val dir = libraryDir(context)
    val target = current.firstOrNull { it.id == entryId }
    target?.fileName?.let { File(dir, it).delete() }
    target?.thumbnailFileName?.let { File(dir, it).delete() }
    val next = current.filterNot { it.id == entryId }
    saveCatalog(context, next)
    return next
  }

  fun renameAsset(context: Context, entryId: String, newName: String, current: List<AssetEntry>): List<AssetEntry> {
    val clean = newName.trim().ifBlank { return current }
    val next = current.map { if (it.id == entryId) it.copy(name = clean) else it }
    saveCatalog(context, next)
    return next
  }

  fun toggleFavorite(context: Context, entryId: String, current: List<AssetEntry>): List<AssetEntry> {
    val next = current.map { if (it.id == entryId) it.copy(isFavorite = !it.isFavorite) else it }
    saveCatalog(context, next)
    return next
  }

  fun markUsed(context: Context, entryId: String, current: List<AssetEntry>): List<AssetEntry> {
    val now = System.currentTimeMillis()
    val next = current.map { if (it.id == entryId) it.copy(lastUsedAt = now) else it }
    saveCatalog(context, next)
    return next
  }

  /**
   * Instantiates an asset directly into the active 3D scene (preserving original materials/animations for GLB/GLTF).
   */
  fun instantiateIntoScene(
    context: Context,
    entry: AssetEntry,
    scene: SceneData,
    selectedObjectId: String?,
  ): Pair<SceneData, String?> {
    if (entry.fileName != null) {
      val f = File(libraryDir(context), entry.fileName)
      if (f.exists() && f.length() in 1L..GltfLoader.DEFAULT_MAX_IMPORT_BYTES) {
        val bytes = try {
          f.inputStream().use { GltfLoader.readStreamBounded(it, GltfLoader.DEFAULT_MAX_IMPORT_BYTES, f.length()) }
        } catch (_: Throwable) {
          null
        }
        val loaded = bytes?.let { GltfLoader.loadFromBytes(it, entry.fileName) }
        if (loaded is GltfImportResult.Success) {
          val offsetScene = scene.copy(
            objects = scene.objects + loaded.objects,
            materials = scene.materials + loaded.materials,
            textures = scene.textures + loaded.textures,
            animations = scene.animations + loaded.animations,
            skins = scene.skins + loaded.skins,
          )
          return offsetScene to loaded.rootObjectId
        }
      }
      if (entry.fileName.lowercase().let { it.endsWith(".glb") || it.endsWith(".gltf") }) {
        return scene to null
      }
    }

    return when (entry.category) {
      AssetCategory.CHARACTER -> {
        val (bones, skin) = RiggingEngine.createHumanArmature(entry.name)
        val mesh = SceneObject(
          id = "obj_${UUID.randomUUID().toString().take(8)}",
          name = "${entry.name} Body",
          type = ObjectType.MESH,
          transform = Transform(position = Vec3(0f, 1.0f, 0f), scale = Vec3(0.55f, 1.25f, 0.35f)),
          primitives = listOf(PrimitiveGeometry.createPrimitive(PrimitiveKind.CYLINDER)),
        )
        val merged = scene.copy(objects = scene.objects + bones + mesh, skins = scene.skins + (skin.id to skin))
        val bound = RiggingEngine.bindMeshToArmature(mesh, merged, skin)
        val finalObjs = merged.objects.map { if (it.id == mesh.id) bound else it }
        merged.copy(objects = finalObjs) to bones.first().id
      }

      AssetCategory.PROP, AssetCategory.ENVIRONMENT -> {
        val kind = when (entry.builtInKey) {
          "env_stage", "env_plinth" -> PrimitiveKind.PLANE
          "prop_orb" -> PrimitiveKind.SPHERE
          "prop_pillar" -> PrimitiveKind.CYLINDER
          "prop_ring" -> PrimitiveKind.TORUS
          "prop_spire" -> PrimitiveKind.CONE
          else -> PrimitiveKind.CUBE
        }
        val scale = when (entry.builtInKey) {
          "env_stage" -> Vec3(10f, 1f, 10f)
          "env_plinth" -> Vec3(3.2f, 1f, 3.2f)
          "prop_pillar" -> Vec3(0.6f, 2.2f, 0.6f)
          else -> Vec3.ONE
        }
        val yPos = when (entry.builtInKey) {
          "env_stage", "env_plinth" -> 0f
          "prop_pillar" -> 1.1f
          else -> 0.6f
        }
        val matId = "mat_${UUID.randomUUID().toString().take(8)}"
        val r = Color.red(entry.baseColorHex) / 255f
        val g = Color.green(entry.baseColorHex) / 255f
        val b = Color.blue(entry.baseColorHex) / 255f
        val mat = MaterialData(
          id = matId,
          name = "${entry.name} Mat",
          baseColor = floatArrayOf(r, g, b, 1f),
          metallic = entry.metallic,
          roughness = entry.roughness,
        )
        val obj = SceneObject(
          id = "obj_${UUID.randomUUID().toString().take(8)}",
          name = entry.name,
          type = ObjectType.MESH,
          transform = Transform(position = Vec3(0f, yPos, 0f), scale = scale),
          primitives = listOf(PrimitiveGeometry.createPrimitive(kind, matId)),
          primitiveKind = kind,
          materialId = matId,
        )
        scene.copy(objects = scene.objects + obj, materials = scene.materials + (matId to mat)) to obj.id
      }

      AssetCategory.MATERIAL -> {
        val matId = "mat_${UUID.randomUUID().toString().take(8)}"
        val r = Color.red(entry.baseColorHex) / 255f
        val g = Color.green(entry.baseColorHex) / 255f
        val b = Color.blue(entry.baseColorHex) / 255f
        val mat = MaterialData(
          id = matId,
          name = entry.name,
          baseColor = floatArrayOf(r, g, b, 1f),
          metallic = entry.metallic,
          roughness = entry.roughness,
        )
        val nextObjs = if (selectedObjectId != null) {
          scene.objects.map { o ->
            if (o.id == selectedObjectId && o.type == ObjectType.MESH) {
              o.copy(materialId = matId, primitives = o.primitives.map { it.copy(materialId = matId) })
            } else o
          }
        } else scene.objects
        scene.copy(objects = nextObjs, materials = scene.materials + (matId to mat)) to selectedObjectId
      }

      AssetCategory.ANIMATION -> {
        val targetId = selectedObjectId ?: scene.objects.firstOrNull { it.type == ObjectType.MESH }?.id ?: return scene to null
        val target = scene.findObject(targetId) ?: return scene to null
        val clip = buildPresetAnimationClip(entry.builtInKey ?: "anim_turntable", entry.name, target)
        scene.copy(animations = scene.animations + clip) to targetId
      }
    }
  }

  private fun buildPresetAnimationClip(key: String, name: String, target: SceneObject): AnimationClip {
    val p = target.transform.position
    val tracks = when (key) {
      "anim_bounce" -> listOf(
        AnimationTrack(
          targetObjectId = target.id,
          path = AnimationPath.TRANSLATION,
          interpolation = AnimationInterpolation.LINEAR,
          times = floatArrayOf(0f, 0.5f, 1.0f, 1.5f, 2.0f),
          values = floatArrayOf(
            p.x, p.y, p.z,
            p.x, p.y + 1.2f, p.z,
            p.x, p.y, p.z,
            p.x, p.y + 0.5f, p.z,
            p.x, p.y, p.z,
          ),
        )
      )
      else -> listOf(
        AnimationTrack(
          targetObjectId = target.id,
          path = AnimationPath.ROTATION,
          interpolation = AnimationInterpolation.LINEAR,
          times = floatArrayOf(0f, 1.0f, 2.0f, 3.0f, 4.0f),
          values = floatArrayOf(
            0f, 0f, 0f, 1f,
            0f, 0.7071f, 0f, 0.7071f,
            0f, 1f, 0f, 0f,
            0f, 0.7071f, 0f, -0.7071f,
            0f, 0f, 0f, 1f,
          ),
        )
      )
    }
    return AnimationClip(name = name, durationSec = if (key == "anim_bounce") 2.0f else 4.0f, tracks = tracks, isUserClip = true)
  }

  private fun createStarterAssets(): List<AssetEntry> = listOf(
    AssetEntry(id = "starter_hero", name = "Humanoid Rig", category = AssetCategory.CHARACTER, builtInKey = "char_human", thumbnailFileName = "starter_hero.png", triangleCount = 96, baseColorHex = 0xFF1EC8B8.toInt()),
    AssetEntry(id = "starter_orb", name = "Chrome Sphere", category = AssetCategory.PROP, builtInKey = "prop_orb", thumbnailFileName = "starter_orb.png", triangleCount = 768, baseColorHex = 0xFF00D4E6.toInt(), metallic = 0.9f, roughness = 0.15f),
    AssetEntry(id = "starter_ring", name = "Energy Torus", category = AssetCategory.PROP, builtInKey = "prop_ring", thumbnailFileName = "starter_ring.png", triangleCount = 768, baseColorHex = 0xFF22E5D3.toInt(), metallic = 0.6f, roughness = 0.28f),
    AssetEntry(id = "starter_pillar", name = "Studio Pillar", category = AssetCategory.PROP, builtInKey = "prop_pillar", thumbnailFileName = "starter_pillar.png", triangleCount = 128, baseColorHex = 0xFF8AA0B0.toInt(), metallic = 0.1f, roughness = 0.65f),
    AssetEntry(id = "starter_spire", name = "Prism Spire", category = AssetCategory.PROP, builtInKey = "prop_spire", thumbnailFileName = "starter_spire.png", triangleCount = 64, baseColorHex = 0xFF4CA8D8.toInt(), metallic = 0.5f, roughness = 0.3f),
    AssetEntry(id = "starter_stage", name = "Studio Floor", category = AssetCategory.ENVIRONMENT, builtInKey = "env_stage", thumbnailFileName = "starter_stage.png", triangleCount = 2, baseColorHex = 0xFF2B323C.toInt(), metallic = 0.05f, roughness = 0.85f),
    AssetEntry(id = "starter_plinth", name = "Display Plinth", category = AssetCategory.ENVIRONMENT, builtInKey = "env_plinth", thumbnailFileName = "starter_plinth.png", triangleCount = 2, baseColorHex = 0xFF1B3A42.toInt(), metallic = 0.2f, roughness = 0.45f),
    AssetEntry(id = "starter_mat_cyan", name = "Anodized Cyan", category = AssetCategory.MATERIAL, builtInKey = "mat_cyan", thumbnailFileName = "starter_mat_cyan.png", baseColorHex = 0xFF00D4E6.toInt(), metallic = 0.85f, roughness = 0.22f),
    AssetEntry(id = "starter_mat_teal", name = "Ceramic Teal", category = AssetCategory.MATERIAL, builtInKey = "mat_teal", thumbnailFileName = "starter_mat_teal.png", baseColorHex = 0xFF1EC8B8.toInt(), metallic = 0.08f, roughness = 0.25f),
    AssetEntry(id = "starter_mat_gold", name = "Brushed Gold", category = AssetCategory.MATERIAL, builtInKey = "mat_gold", thumbnailFileName = "starter_mat_gold.png", baseColorHex = 0xFFFFC94D.toInt(), metallic = 0.95f, roughness = 0.28f),
    AssetEntry(id = "starter_anim_spin", name = "Turntable 360°", category = AssetCategory.ANIMATION, builtInKey = "anim_turntable", thumbnailFileName = "starter_anim_spin.png", baseColorHex = 0xFF00D4E6.toInt()),
    AssetEntry(id = "starter_anim_bounce", name = "Bounce Loop", category = AssetCategory.ANIMATION, builtInKey = "anim_bounce", thumbnailFileName = "starter_anim_bounce.png", baseColorHex = 0xFF1EC8B8.toInt()),
  )

  private fun generateMissingStarterThumbnails(context: Context, entries: List<AssetEntry>) {
    val dir = libraryDir(context)
    for (e in entries) {
      val name = e.thumbnailFileName ?: continue
      val out = File(dir, name)
      if (out.exists()) continue
      val bmp = when (e.category) {
        AssetCategory.MATERIAL -> renderSwatchThumbnail(e.baseColorHex, e.metallic, e.roughness, 160)
        AssetCategory.ANIMATION -> renderSwatchThumbnail(e.baseColorHex, 0.5f, 0.25f, 160)
        else -> {
          val kind = when (e.builtInKey) {
            "prop_orb" -> PrimitiveKind.SPHERE
            "prop_ring" -> PrimitiveKind.TORUS
            "prop_pillar", "char_human" -> PrimitiveKind.CYLINDER
            "prop_spire" -> PrimitiveKind.CONE
            "env_stage", "env_plinth" -> PrimitiveKind.PLANE
            else -> PrimitiveKind.CUBE
          }
          renderMeshThumbnail(listOf(PrimitiveGeometry.createPrimitive(kind)), e.baseColorHex, 160)
        }
      }
      runCatching {
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
      }
      bmp.recycle()
    }
  }

  /**
   * Real software-shaded 3D isometric thumbnail renderer for MeshPrimitives.
   */
  fun renderMeshThumbnail(primitives: List<MeshPrimitive>, baseColorHex: Int, sizePx: Int = 192): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.rgb(18, 22, 28))

    val prim = primitives.firstOrNull() ?: return bmp
    val b = prim.bounds
    if (!b.isValid) return bmp
    val center = b.center
    val scale = (sizePx * 0.62f) / max(0.001f, b.maxExtent)
    val cx = sizePx * 0.5f
    val cy = sizePx * 0.52f

    val yaw = Math.toRadians(36.0)
    val pitch = Math.toRadians(24.0)
    val cosY = cos(yaw).toFloat(); val sinY = sin(yaw).toFloat()
    val cosP = cos(pitch).toFloat(); val sinP = sin(pitch).toFloat()

    val pos = prim.positions
    val idx = prim.indices
    data class Tri(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val x2: Float, val y2: Float, val z: Float, val shade: Float)
    val tris = ArrayList<Tri>(minOf(600, idx.size / 3))
    val step = max(1, (idx.size / 3) / 600)

    val light = Vec3(0.45f, 0.78f, 0.43f).normalized()
    val baseR = Color.red(baseColorHex)
    val baseG = Color.green(baseColorHex)
    val baseB = Color.blue(baseColorHex)

    fun proj(vi: Int): FloatArray? {
      if (vi < 0 || vi * 3 + 2 >= pos.size) return null
      val x = pos[vi * 3] - center.x
      val y = pos[vi * 3 + 1] - center.y
      val z = pos[vi * 3 + 2] - center.z
      val rx = x * cosY + z * sinY
      val rz1 = -x * sinY + z * cosY
      val ry = y * cosP - rz1 * sinP
      val rz = y * sinP + rz1 * cosP
      return floatArrayOf(cx + rx * scale, cy - ry * scale, rz, rx, ry)
    }

    var t = 0
    while (t + 2 < idx.size) {
      val p0 = proj(idx[t])
      val p1 = proj(idx[t + 1])
      val p2 = proj(idx[t + 2])
      if (p0 == null || p1 == null || p2 == null) {
        t += 3 * step
        continue
      }
      val ux = p1[3] - p0[3]; val uy = p1[4] - p0[4]; val uz = p1[2] - p0[2]
      val vx = p2[3] - p0[3]; val vy = p2[4] - p0[4]; val vz = p2[2] - p0[2]
      val nx = uy * vz - uz * vy
      val ny = uz * vx - ux * vz
      val nz = ux * vy - uy * vx
      val n = Vec3(nx, ny, nz).normalized()
      val ndotl = kotlin.math.abs(n.dot(light))
      val shade = (0.28f + 0.72f * ndotl).coerceIn(0.2f, 1.0f)
      tris.add(Tri(p0[0], p0[1], p1[0], p1[1], p2[0], p2[1], (p0[2] + p1[2] + p2[2]) / 3f, shade))
      t += 3 * step
    }
    tris.sortBy { it.z }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val path = Path()
    for (tri in tris) {
      paint.color = Color.rgb(
        (baseR * tri.shade).toInt().coerceIn(0, 255),
        (baseG * tri.shade).toInt().coerceIn(0, 255),
        (baseB * tri.shade).toInt().coerceIn(0, 255),
      )
      path.reset()
      path.moveTo(tri.x0, tri.y0)
      path.lineTo(tri.x1, tri.y1)
      path.lineTo(tri.x2, tri.y2)
      path.close()
      canvas.drawPath(path, paint)
    }
    return bmp
  }

  private fun renderSwatchThumbnail(baseColorHex: Int, metallic: Float, roughness: Float, sizePx: Int): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.rgb(18, 22, 28))
    val r = sizePx * 0.34f
    val cx = sizePx * 0.5f; val cy = sizePx * 0.5f
    val cr = Color.red(baseColorHex); val cg = Color.green(baseColorHex); val cb = Color.blue(baseColorHex)
    val spec = (1f - roughness).coerceIn(0.15f, 0.95f)
    val grad = android.graphics.RadialGradient(
      cx - r * 0.32f, cy - r * 0.34f, r * 1.15f,
      intArrayOf(
        Color.rgb(minOf(255, (cr + 130 * spec).toInt()), minOf(255, (cg + 130 * spec).toInt()), minOf(255, (cb + 130 * spec).toInt())),
        baseColorHex,
        Color.rgb((cr * 0.25f * (1f + metallic * 0.2f)).toInt(), (cg * 0.25f).toInt(), (cb * 0.25f).toInt()),
      ),
      floatArrayOf(0f, 0.52f, 1f),
      android.graphics.Shader.TileMode.CLAMP,
    )
    canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = grad })
    return bmp
  }
}
