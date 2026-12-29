package com.example.engine.materials

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.nodes.ProceduralTextureBaker
import com.example.engine.scene.AlphaMode
import com.example.engine.scene.MaterialData
import com.example.engine.scene.TextureAsset
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class MaterialCategory(val label: String) {
  ALL("All"),
  FAVORITES("Favorites"),
  METAL("Metal"),
  WOOD("Wood"),
  GLASS("Glass"),
  PLASTIC("Plastic"),
  STONE("Stone"),
  CONCRETE("Concrete"),
  FABRIC("Fabric"),
  SKIN("Skin"),
  CUSTOM("Custom"),
}

enum class ProceduralMapPattern {
  NONE,
  NOISE,
  VORONOI,
  WOOD_GRAIN,
  GRADIENT,
  FABRIC_WEAVE,
}

data class MaterialPresetEntry(
  val id: String,
  val name: String,
  val category: MaterialCategory,
  val baseColor: FloatArray,
  val metallic: Float,
  val roughness: Float,
  val specular: Float = 0.5f,
  val opacity: Float = 1.0f,
  val emissive: FloatArray = floatArrayOf(0f, 0f, 0f),
  val normalScale: Float = 0.8f,
  val heightScale: Float = 0.0f,
  val aoStrength: Float = 1.0f,
  val pattern: ProceduralMapPattern = ProceduralMapPattern.NONE,
  val secondaryColor: FloatArray = floatArrayOf(0.25f, 0.25f, 0.28f),
  val patternScale: Float = 6f,
  val isBuiltIn: Boolean = true,
) {
  fun toMaterialData(
    baseTexId: String? = null,
    normalTexId: String? = null,
    heightTexId: String? = null,
    aoTexId: String? = null,
  ): MaterialData = MaterialData(
    id = "mat_${id}",
    name = name,
    baseColor = floatArrayOf(baseColor[0], baseColor[1], baseColor[2], opacity.coerceIn(0.05f, 1f)),
    metallic = metallic.coerceIn(0f, 1f),
    roughness = roughness.coerceIn(0.05f, 1f),
    emissive = emissive.copyOf(),
    baseColorTextureId = baseTexId,
    normalTextureId = normalTexId,
    normalScale = normalScale,
    doubleSided = category == MaterialCategory.GLASS || category == MaterialCategory.FABRIC,
    alphaMode = if (opacity < 0.98f) AlphaMode.BLEND else AlphaMode.OPAQUE,
    specular = specular.coerceIn(0f, 1f),
    heightScale = heightScale.coerceIn(0f, 1f),
    heightTextureId = heightTexId,
    aoStrength = aoStrength.coerceIn(0f, 1f),
    aoTextureId = aoTexId,
    category = category.label,
  )

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is MaterialPresetEntry) return false
    return id == other.id && name == other.name && category == other.category &&
      baseColor.contentEquals(other.baseColor) && metallic == other.metallic &&
      roughness == other.roughness && specular == other.specular && opacity == other.opacity
  }

  override fun hashCode(): Int = id.hashCode()
}

data class BakedMaterialBundle(
  val material: MaterialData,
  val textures: Map<String, TextureAsset>,
)

/**
 * Step 38: Complete PBR Material Library with 24 built-in presets across 8 material families,
 * lazy procedural PBR map baking (Albedo, Normal, Height, AO), sphere preview thumbnails,
 * favorites, search, custom creation, local persistence, and JSON import/export.
 */
object MaterialLibraryEngine {
  private const val LIB_DIR = "material_library"
  private const val CUSTOM_FILE = "custom_materials.json"
  private const val FAV_FILE = "favorites.json"

  val builtInPresets: List<MaterialPresetEntry> = listOf(
    // Metal (3)
    MaterialPresetEntry("metal_brushed_steel", "Brushed Steel", MaterialCategory.METAL, floatArrayOf(0.76f, 0.78f, 0.82f), 0.96f, 0.24f, 0.8f, normalScale = 0.45f, pattern = ProceduralMapPattern.NOISE, secondaryColor = floatArrayOf(0.58f, 0.60f, 0.64f), patternScale = 12f),
    MaterialPresetEntry("metal_polished_gold", "Polished Gold", MaterialCategory.METAL, floatArrayOf(0.95f, 0.76f, 0.34f), 0.98f, 0.14f, 0.95f, normalScale = 0.2f),
    MaterialPresetEntry("metal_oxidized_copper", "Oxidized Copper", MaterialCategory.METAL, floatArrayOf(0.72f, 0.42f, 0.28f), 0.82f, 0.42f, 0.65f, normalScale = 0.75f, heightScale = 0.25f, pattern = ProceduralMapPattern.NOISE, secondaryColor = floatArrayOf(0.28f, 0.56f, 0.48f), patternScale = 5f),
    // Wood (3)
    MaterialPresetEntry("wood_oak", "Natural Oak", MaterialCategory.WOOD, floatArrayOf(0.62f, 0.44f, 0.26f), 0.0f, 0.62f, 0.35f, normalScale = 0.7f, heightScale = 0.2f, pattern = ProceduralMapPattern.WOOD_GRAIN, secondaryColor = floatArrayOf(0.38f, 0.24f, 0.13f), patternScale = 8f),
    MaterialPresetEntry("wood_walnut", "Dark Walnut", MaterialCategory.WOOD, floatArrayOf(0.34f, 0.22f, 0.14f), 0.0f, 0.52f, 0.42f, normalScale = 0.6f, pattern = ProceduralMapPattern.WOOD_GRAIN, secondaryColor = floatArrayOf(0.18f, 0.11f, 0.07f), patternScale = 10f),
    MaterialPresetEntry("wood_birch", "Pale Birch", MaterialCategory.WOOD, floatArrayOf(0.82f, 0.72f, 0.56f), 0.0f, 0.68f, 0.30f, normalScale = 0.4f, pattern = ProceduralMapPattern.WOOD_GRAIN, secondaryColor = floatArrayOf(0.66f, 0.56f, 0.42f), patternScale = 9f),
    // Glass (3)
    MaterialPresetEntry("glass_clear", "Clear Glass", MaterialCategory.GLASS, floatArrayOf(0.86f, 0.94f, 0.98f), 0.08f, 0.06f, 0.95f, opacity = 0.26f, normalScale = 0.1f),
    MaterialPresetEntry("glass_frosted", "Frosted Glass", MaterialCategory.GLASS, floatArrayOf(0.82f, 0.88f, 0.92f), 0.05f, 0.38f, 0.7f, opacity = 0.48f, normalScale = 0.35f, pattern = ProceduralMapPattern.NOISE, secondaryColor = floatArrayOf(0.70f, 0.78f, 0.84f), patternScale = 14f),
    MaterialPresetEntry("glass_amber", "Tinted Amber", MaterialCategory.GLASS, floatArrayOf(0.92f, 0.60f, 0.22f), 0.08f, 0.08f, 0.9f, opacity = 0.36f, normalScale = 0.1f),
    // Plastic (3)
    MaterialPresetEntry("plastic_gloss_abs", "Glossy ABS Red", MaterialCategory.PLASTIC, floatArrayOf(0.82f, 0.18f, 0.16f), 0.02f, 0.18f, 0.75f),
    MaterialPresetEntry("plastic_matte_pvc", "Matte PVC Slate", MaterialCategory.PLASTIC, floatArrayOf(0.32f, 0.36f, 0.42f), 0.0f, 0.68f, 0.35f),
    MaterialPresetEntry("plastic_soft_rubber", "Soft Rubber", MaterialCategory.PLASTIC, floatArrayOf(0.14f, 0.15f, 0.17f), 0.0f, 0.86f, 0.22f, normalScale = 0.5f, pattern = ProceduralMapPattern.NOISE, secondaryColor = floatArrayOf(0.10f, 0.11f, 0.13f), patternScale = 18f),
    // Stone (3)
    MaterialPresetEntry("stone_granite", "Speckled Granite", MaterialCategory.STONE, floatArrayOf(0.56f, 0.55f, 0.54f), 0.0f, 0.74f, 0.38f, normalScale = 0.9f, heightScale = 0.35f, pattern = ProceduralMapPattern.VORONOI, secondaryColor = floatArrayOf(0.28f, 0.27f, 0.28f), patternScale = 12f),
    MaterialPresetEntry("stone_marble", "White Marble", MaterialCategory.STONE, floatArrayOf(0.90f, 0.89f, 0.87f), 0.0f, 0.22f, 0.68f, normalScale = 0.35f, pattern = ProceduralMapPattern.NOISE, secondaryColor = floatArrayOf(0.58f, 0.60f, 0.64f), patternScale = 4f),
    MaterialPresetEntry("stone_slate", "Dark Slate", MaterialCategory.STONE, floatArrayOf(0.24f, 0.26f, 0.29f), 0.02f, 0.82f, 0.32f, normalScale = 1.0f, heightScale = 0.4f, pattern = ProceduralMapPattern.VORONOI, secondaryColor = floatArrayOf(0.14f, 0.15f, 0.18f), patternScale = 7f),
    // Concrete (3)
    MaterialPresetEntry("concrete_raw", "Raw Concrete", MaterialCategory.CONCRETE, floatArrayOf(0.60f, 0.60f, 0.58f), 0.0f, 0.88f, 0.24f, normalScale = 0.9f, heightScale = 0.3f, aoStrength = 0.9f, pattern = ProceduralMapPattern.NOISE, secondaryColor = floatArrayOf(0.42f, 0.42f, 0.40f), patternScale = 9f),
    MaterialPresetEntry("concrete_polished", "Polished Concrete", MaterialCategory.CONCRETE, floatArrayOf(0.54f, 0.55f, 0.56f), 0.04f, 0.34f, 0.55f, normalScale = 0.45f, pattern = ProceduralMapPattern.NOISE, secondaryColor = floatArrayOf(0.44f, 0.44f, 0.45f), patternScale = 6f),
    MaterialPresetEntry("concrete_weathered", "Weathered Block", MaterialCategory.CONCRETE, floatArrayOf(0.48f, 0.46f, 0.43f), 0.0f, 0.94f, 0.18f, normalScale = 1.2f, heightScale = 0.45f, aoStrength = 0.85f, pattern = ProceduralMapPattern.VORONOI, secondaryColor = floatArrayOf(0.28f, 0.27f, 0.25f), patternScale = 5f),
    // Fabric (3)
    MaterialPresetEntry("fabric_canvas", "Cotton Canvas", MaterialCategory.FABRIC, floatArrayOf(0.76f, 0.72f, 0.64f), 0.0f, 0.92f, 0.18f, normalScale = 0.75f, heightScale = 0.2f, pattern = ProceduralMapPattern.FABRIC_WEAVE, secondaryColor = floatArrayOf(0.58f, 0.54f, 0.48f), patternScale = 14f),
    MaterialPresetEntry("fabric_denim", "Indigo Denim", MaterialCategory.FABRIC, floatArrayOf(0.20f, 0.30f, 0.48f), 0.0f, 0.88f, 0.22f, normalScale = 0.85f, pattern = ProceduralMapPattern.FABRIC_WEAVE, secondaryColor = floatArrayOf(0.12f, 0.18f, 0.32f), patternScale = 16f),
    MaterialPresetEntry("fabric_velvet", "Crimson Velvet", MaterialCategory.FABRIC, floatArrayOf(0.56f, 0.10f, 0.16f), 0.0f, 0.78f, 0.40f, normalScale = 0.55f, pattern = ProceduralMapPattern.NOISE, secondaryColor = floatArrayOf(0.32f, 0.05f, 0.09f), patternScale = 10f),
    // Skin (3)
    MaterialPresetEntry("skin_fair", "Fair Skin", MaterialCategory.SKIN, floatArrayOf(0.92f, 0.76f, 0.66f), 0.0f, 0.54f, 0.38f, normalScale = 0.3f, pattern = ProceduralMapPattern.NOISE, secondaryColor = floatArrayOf(0.84f, 0.66f, 0.56f), patternScale = 16f),
    MaterialPresetEntry("skin_medium", "Medium Warm", MaterialCategory.SKIN, floatArrayOf(0.78f, 0.58f, 0.44f), 0.0f, 0.52f, 0.40f, normalScale = 0.3f, pattern = ProceduralMapPattern.NOISE, secondaryColor = floatArrayOf(0.70f, 0.50f, 0.38f), patternScale = 16f),
    MaterialPresetEntry("skin_deep", "Deep Espresso", MaterialCategory.SKIN, floatArrayOf(0.42f, 0.27f, 0.19f), 0.0f, 0.48f, 0.44f, normalScale = 0.3f, pattern = ProceduralMapPattern.NOISE, secondaryColor = floatArrayOf(0.35f, 0.22f, 0.15f), patternScale = 16f),
  )

  fun filter(
    entries: List<MaterialPresetEntry>,
    query: String,
    category: MaterialCategory,
    favoriteIds: Set<String>,
  ): List<MaterialPresetEntry> {
    val q = query.trim().lowercase()
    return entries.filter { e ->
      val catOk = when (category) {
        MaterialCategory.ALL -> true
        MaterialCategory.FAVORITES -> e.id in favoriteIds
        else -> e.category == category
      }
      val qOk = q.isEmpty() || e.name.lowercase().contains(q) || e.category.label.lowercase().contains(q)
      catOk && qOk
    }
  }

  /**
   * Lazily bakes real procedural PBR maps (Base Color, Normal, Height, AO) for a preset entry.
   */
  fun bakePreset(entry: MaterialPresetEntry, mapSize: Int = 96): BakedMaterialBundle {
    val textures = LinkedHashMap<String, TextureAsset>()
    if (entry.pattern == ProceduralMapPattern.NONE) {
      return BakedMaterialBundle(entry.toMaterialData(), textures)
    }
    val s = mapSize.coerceIn(32, 192)
    val albedoBmp = when (entry.pattern) {
      ProceduralMapPattern.NOISE -> ProceduralTextureBaker.bakeNoise(s, entry.patternScale, 3, entry.secondaryColor, entry.baseColor)
      ProceduralMapPattern.VORONOI -> ProceduralTextureBaker.bakeVoronoi(s, entry.patternScale, entry.secondaryColor, entry.baseColor)
      ProceduralMapPattern.GRADIENT -> ProceduralTextureBaker.bakeGradient(s, entry.secondaryColor, entry.baseColor)
      ProceduralMapPattern.WOOD_GRAIN -> bakeWoodGrain(s, entry.patternScale, entry.secondaryColor, entry.baseColor)
      ProceduralMapPattern.FABRIC_WEAVE -> bakeFabricWeave(s, entry.patternScale, entry.secondaryColor, entry.baseColor)
      ProceduralMapPattern.NONE -> null
    }
    var baseId: String? = null
    var normId: String? = null
    var heightId: String? = null
    var aoId: String? = null
    if (albedoBmp != null) {
      baseId = "tex_lib_${entry.id}_albedo"
      textures[baseId] = TextureAsset(baseId, "${entry.name} Albedo", albedoBmp)
      val normBmp = ProceduralTextureBaker.bakeBumpNormalMap(albedoBmp, entry.normalScale.coerceAtLeast(0.25f))
      normId = "tex_lib_${entry.id}_normal"
      textures[normId] = TextureAsset(normId, "${entry.name} Normal", normBmp)
      if (entry.heightScale > 0.01f) {
        heightId = "tex_lib_${entry.id}_height"
        textures[heightId] = TextureAsset(heightId, "${entry.name} Height", albedoBmp)
      }
      if (entry.aoStrength < 0.99f) {
        aoId = "tex_lib_${entry.id}_ao"
        textures[aoId] = TextureAsset(aoId, "${entry.name} AO", bakeAoFromHeight(albedoBmp, entry.aoStrength))
      }
    }
    return BakedMaterialBundle(entry.toMaterialData(baseId, normId, heightId, aoId), textures)
  }

  /** Renders a crisp shaded PBR sphere preview thumbnail bitmap for material library cards. */
  fun renderPreviewSphere(entry: MaterialPresetEntry, size: Int = 64): Bitmap {
    val s = size.coerceIn(32, 128)
    val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(s * s)
    val rCol = entry.baseColor[0]; val gCol = entry.baseColor[1]; val bCol = entry.baseColor[2]
    val metal = entry.metallic.coerceIn(0f, 1f)
    val rough = entry.roughness.coerceIn(0.06f, 1f)
    val specPow = (2f / (rough * rough).coerceAtLeast(0.02f)).coerceIn(4f, 96f)
    val lx = -0.45f; val ly = -0.55f; val lz = 0.70f

    for (y in 0 until s) {
      val ny = (y.toFloat() / (s - 1) - 0.5f) * 2.15f
      for (x in 0 until s) {
        val nx = (x.toFloat() / (s - 1) - 0.5f) * 2.15f
        val d2 = nx * nx + ny * ny
        if (d2 > 1f) {
          pixels[y * s + x] = Color.TRANSPARENT
          continue
        }
        val nz = sqrt(max(0f, 1f - d2))
        val ndotl = max(0f, nx * lx + ny * ly + nz * lz)
        val hx = lx; val hy = ly; val hz = lz + 1f
        val hLen = sqrt(hx * hx + hy * hy + hz * hz).coerceAtLeast(1e-5f)
        val ndoth = max(0f, (nx * hx + ny * hy + nz * hz) / hLen)
        val spec = ndoth.toDouble().pow(specPow.toDouble()).toFloat() * (0.25f + entry.specular * 0.85f)
        val fresnel = (1f - nz).pow(3f) * (0.18f + metal * 0.45f)
        val patternMod = if (entry.pattern == ProceduralMapPattern.NONE) 1f else {
          0.86f + 0.14f * ((kotlin.math.sin((nx * 6f + ny * 4f).toDouble()) * kotlin.math.cos((ny * 6f).toDouble())).toFloat())
        }
        val diff = (0.20f + ndotl * 0.85f) * (1f - metal * 0.65f) * patternMod
        val sr = rCol * metal + (1f - metal)
        val sg = gCol * metal + (1f - metal)
        val sb = bCol * metal + (1f - metal)
        val cr = (rCol * diff + sr * spec + fresnel * sr + entry.emissive[0] * 0.5f).coerceIn(0f, 1f)
        val cg = (gCol * diff + sg * spec + fresnel * sg + entry.emissive[1] * 0.5f).coerceIn(0f, 1f)
        val cb = (bCol * diff + sb * spec + fresnel * sb + entry.emissive[2] * 0.5f).coerceIn(0f, 1f)
        val a = (entry.opacity.coerceIn(0.35f, 1f) * 255f).roundToInt().coerceIn(80, 255)
        pixels[y * s + x] = Color.argb(a, (cr * 255f).roundToInt(), (cg * 255f).roundToInt(), (cb * 255f).roundToInt())
      }
    }
    bmp.setPixels(pixels, 0, s, 0, 0, s, s)
    return bmp
  }

  private fun bakeWoodGrain(size: Int, scale: Float, a: FloatArray, b: FloatArray): Bitmap {
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val px = IntArray(size * size)
    for (y in 0 until size) {
      val v = y.toFloat() / size
      for (x in 0 until size) {
        val u = x.toFloat() / size
        val warp = kotlin.math.sin((v * 6.283f * 2f).toDouble()).toFloat() * 0.14f
        val ring = kotlin.math.sin(((u * scale + warp) * 6.283f).toDouble()).toFloat() * 0.5f + 0.5f
        val t = ring.coerceIn(0f, 1f)
        val r = ((a[0] + (b[0] - a[0]) * t) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((a[1] + (b[1] - a[1]) * t) * 255f).roundToInt().coerceIn(0, 255)
        val bl = ((a[2] + (b[2] - a[2]) * t) * 255f).roundToInt().coerceIn(0, 255)
        px[y * size + x] = Color.rgb(r, g, bl)
      }
    }
    bmp.setPixels(px, 0, size, 0, 0, size, size)
    return bmp
  }

  private fun bakeFabricWeave(size: Int, scale: Float, a: FloatArray, b: FloatArray): Bitmap {
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val px = IntArray(size * size)
    val freq = scale.coerceIn(4f, 24f)
    for (y in 0 until size) {
      val v = y.toFloat() / size
      for (x in 0 until size) {
        val u = x.toFloat() / size
        val wu = kotlin.math.sin((u * freq * 6.283f).toDouble()).toFloat()
        val wv = kotlin.math.sin((v * freq * 6.283f).toDouble()).toFloat()
        val t = (((wu * wv) * 0.5f) + 0.5f).coerceIn(0f, 1f)
        val r = ((a[0] + (b[0] - a[0]) * t) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((a[1] + (b[1] - a[1]) * t) * 255f).roundToInt().coerceIn(0, 255)
        val bl = ((a[2] + (b[2] - a[2]) * t) * 255f).roundToInt().coerceIn(0, 255)
        px[y * size + x] = Color.rgb(r, g, bl)
      }
    }
    bmp.setPixels(px, 0, size, 0, 0, size, size)
    return bmp
  }

  private fun bakeAoFromHeight(src: Bitmap, strength: Float): Bitmap {
    val w = src.width; val h = src.height
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val px = IntArray(w * h)
    for (y in 0 until h) {
      for (x in 0 until w) {
        val c = src.getPixel(x, y)
        val luma = (Color.red(c) * 0.299f + Color.green(c) * 0.587f + Color.blue(c) * 0.114f) / 255f
        val ao = (1f - (1f - luma) * (1f - strength.coerceIn(0f, 1f) * 0.5f)).coerceIn(0.2f, 1f)
        val v = (ao * 255f).roundToInt().coerceIn(0, 255)
        px[y * w + x] = Color.rgb(v, v, v)
      }
    }
    out.setPixels(px, 0, w, 0, 0, w, h)
    return out
  }

  fun fromMaterialData(mat: MaterialData, nameOverride: String? = null): MaterialPresetEntry {
    val cat = MaterialCategory.entries.firstOrNull { it.label.equals(mat.category, ignoreCase = true) }
      ?: MaterialCategory.CUSTOM
    return MaterialPresetEntry(
      id = "custom_${UUID.randomUUID().toString().take(8)}",
      name = nameOverride?.trim()?.ifBlank { mat.name } ?: mat.name,
      category = cat,
      baseColor = floatArrayOf(mat.baseColor[0], mat.baseColor[1], mat.baseColor[2]),
      metallic = mat.metallic,
      roughness = mat.roughness,
      specular = mat.specular,
      opacity = mat.opacity,
      emissive = mat.emissive.copyOf(),
      normalScale = mat.normalScale,
      heightScale = mat.heightScale,
      aoStrength = mat.aoStrength,
      pattern = ProceduralMapPattern.NONE,
      isBuiltIn = false,
    )
  }

  fun serializeEntries(entries: List<MaterialPresetEntry>): String {
    val root = JSONObject()
    root.put("format", "polyforge_material_library_v1")
    val arr = JSONArray()
    for (e in entries) {
      arr.put(
        JSONObject().apply {
          put("id", e.id)
          put("name", e.name)
          put("category", e.category.name)
          put("baseColor", JSONArray(listOf(e.baseColor[0], e.baseColor[1], e.baseColor[2])))
          put("secondaryColor", JSONArray(listOf(e.secondaryColor[0], e.secondaryColor[1], e.secondaryColor[2])))
          put("metallic", e.metallic.toDouble())
          put("roughness", e.roughness.toDouble())
          put("specular", e.specular.toDouble())
          put("opacity", e.opacity.toDouble())
          put("emissive", JSONArray(listOf(e.emissive[0], e.emissive[1], e.emissive[2])))
          put("normalScale", e.normalScale.toDouble())
          put("heightScale", e.heightScale.toDouble())
          put("aoStrength", e.aoStrength.toDouble())
          put("pattern", e.pattern.name)
          put("patternScale", e.patternScale.toDouble())
          put("isBuiltIn", e.isBuiltIn)
        }
      )
    }
    root.put("materials", arr)
    return root.toString(2)
  }

  fun deserializeEntries(jsonStr: String): List<MaterialPresetEntry> = runCatching {
    val root = JSONObject(jsonStr)
    val arr = root.getJSONArray("materials")
    (0 until arr.length()).mapNotNull { i ->
      runCatching {
        val o = arr.getJSONObject(i)
        val bc = o.getJSONArray("baseColor")
        val sc = o.optJSONArray("secondaryColor")
        val em = o.optJSONArray("emissive")
        MaterialPresetEntry(
          id = o.optString("id", "imp_${UUID.randomUUID().toString().take(8)}"),
          name = o.optString("name", "Imported Material"),
          category = runCatching { MaterialCategory.valueOf(o.optString("category", "CUSTOM")) }.getOrDefault(MaterialCategory.CUSTOM),
          baseColor = floatArrayOf(bc.getDouble(0).toFloat(), bc.getDouble(1).toFloat(), bc.getDouble(2).toFloat()),
          secondaryColor = if (sc != null && sc.length() >= 3) floatArrayOf(sc.getDouble(0).toFloat(), sc.getDouble(1).toFloat(), sc.getDouble(2).toFloat()) else floatArrayOf(0.25f, 0.25f, 0.28f),
          metallic = o.optDouble("metallic", 0.0).toFloat(),
          roughness = o.optDouble("roughness", 0.5).toFloat(),
          specular = o.optDouble("specular", 0.5).toFloat(),
          opacity = o.optDouble("opacity", 1.0).toFloat(),
          emissive = if (em != null && em.length() >= 3) floatArrayOf(em.getDouble(0).toFloat(), em.getDouble(1).toFloat(), em.getDouble(2).toFloat()) else floatArrayOf(0f, 0f, 0f),
          normalScale = o.optDouble("normalScale", 0.8).toFloat(),
          heightScale = o.optDouble("heightScale", 0.0).toFloat(),
          aoStrength = o.optDouble("aoStrength", 1.0).toFloat(),
          pattern = runCatching { ProceduralMapPattern.valueOf(o.optString("pattern", "NONE")) }.getOrDefault(ProceduralMapPattern.NONE),
          patternScale = o.optDouble("patternScale", 6.0).toFloat(),
          isBuiltIn = false,
        )
      }.getOrNull()
    }
  }.getOrDefault(emptyList())

  private fun dir(context: Context): File = File(context.filesDir, LIB_DIR).apply { mkdirs() }

  fun saveCustomMaterials(context: Context, entries: List<MaterialPresetEntry>) {
    runCatching { File(dir(context), CUSTOM_FILE).writeText(serializeEntries(entries)) }
  }

  fun loadCustomMaterials(context: Context): List<MaterialPresetEntry> = runCatching {
    val f = File(dir(context), CUSTOM_FILE)
    if (!f.exists()) emptyList() else deserializeEntries(f.readText())
  }.getOrDefault(emptyList())

  fun saveFavorites(context: Context, ids: Set<String>) {
    runCatching {
      File(dir(context), FAV_FILE).writeText(JSONArray(ids.toList()).toString())
    }
  }

  fun loadFavorites(context: Context): Set<String> = runCatching {
    val f = File(dir(context), FAV_FILE)
    if (!f.exists()) return emptySet()
    val arr = JSONArray(f.readText())
    (0 until arr.length()).map { arr.getString(it) }.toSet()
  }.getOrDefault(emptySet())
}
