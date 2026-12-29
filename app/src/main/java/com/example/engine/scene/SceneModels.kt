package com.example.engine.scene

import android.graphics.Bitmap
import com.example.engine.math.AABB
import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import java.util.UUID
import kotlin.math.atan
import kotlin.math.tan

enum class ObjectType {
  MESH,
  CAMERA,
  LIGHT,
  EMPTY,
  IMPORTED_ROOT,
  BONE,
}

enum class SelectionMode {
  OBJECT,
  VERTEX,
  EDGE,
  FACE,
}

data class EdgeKey(val a: Int, val b: Int) {
  companion object {
    fun of(v0: Int, v1: Int): EdgeKey = if (v0 <= v1) EdgeKey(v0, v1) else EdgeKey(v1, v0)
  }
}

enum class PrimitiveKind {
  CUBE,
  SPHERE,
  CYLINDER,
  CONE,
  TORUS,
  PLANE,
}

enum class TransformTool {
  SELECT,
  MOVE,
  ROTATE,
  SCALE,
}

enum class GizmoAxis {
  NONE,
  X,
  Y,
  Z,
  XY,
  YZ,
  XZ,
  FREE,
}

enum class ShadingMode {
  SOLID,
  MATERIAL,
  WIREFRAME,
  RENDERED,
}

enum class CameraPreset {
  PERSPECTIVE,
  FRONT,
  BACK,
  LEFT,
  RIGHT,
  TOP,
  BOTTOM,
}

enum class AlphaMode {
  OPAQUE,
  MASK,
  BLEND,
}

enum class InterfaceMode(val label: String) {
  AUTO("Automatic"),
  MOBILE("Mobile"),
  DESKTOP("Desktop"),
}

enum class TransformSpace(val label: String) {
  GLOBAL("Global"),
  LOCAL("Local"),
}

enum class SnapMode(val label: String) {
  OFF("Off"),
  GRID("Grid"),
  INCREMENT("Incr"),
  VERTEX("Vert"),
  EDGE("Edge"),
  FACE("Face"),
}

enum class ViewportProjectionMode(val label: String) {
  PERSPECTIVE("Persp"),
  ORTHOGRAPHIC("Ortho"),
}

enum class ImageImportMode(val label: String) {
  PLANE("Image Plane"),
  REFERENCE("Reference"),
}

data class ImagePlaneSettings(
  val mode: ImageImportMode = ImageImportMode.PLANE,
  val sourceName: String = "",
  val mimeType: String = "image/png",
  val originalWidth: Int = 1,
  val originalHeight: Int = 1,
  val decodedWidth: Int = 1,
  val decodedHeight: Int = 1,
  val maxResolution: Int = 2048,
  val sourceUriString: String? = null,
  val opacity: Float = 1.0f,
  val preserveAspectRatio: Boolean = true,
  val doubleSided: Boolean = true,
  val hasAlpha: Boolean = false,
)

// STEP 7: Professional Camera & Cinematic Lighting Models

enum class CameraProjectionType {
  PERSPECTIVE,
  ORTHOGRAPHIC,
}

data class CameraSettings(
  val projection: CameraProjectionType = CameraProjectionType.PERSPECTIVE,
  val focalLengthMm: Float = 35f,
  val fovDeg: Float = 37.8f,
  val orthoScale: Float = 5.0f,
  val dofEnabled: Boolean = false,
  val focusDistance: Float = 5.5f,
  val apertureFStop: Float = 2.8f,
  val nearClip: Float = 0.08f,
  val farClip: Float = 500f,
) {
  companion object {
    /** Full-frame 36x24mm vertical FOV conversion from focal length in mm. */
    const val SENSOR_HEIGHT_MM = 24f

    fun fovFromFocalLength(focalMm: Float): Float {
      val clamped = focalMm.coerceIn(12f, 200f)
      return Math.toDegrees(2.0 * atan((SENSOR_HEIGHT_MM / (2.0 * clamped)))).toFloat().coerceIn(8f, 110f)
    }

    fun focalLengthFromFov(fovDeg: Float): Float {
      val clamped = fovDeg.coerceIn(8f, 110f)
      val halfRad = Math.toRadians((clamped * 0.5f).toDouble())
      return (SENSOR_HEIGHT_MM / (2.0 * tan(halfRad))).toFloat().coerceIn(12f, 200f)
    }
  }
}

enum class LightType(val label: String) {
  POINT("Point"),
  DIRECTIONAL("Sun"),
  SPOT("Spot"),
  AREA("Area"),
}

data class LightSettings(
  val type: LightType = LightType.POINT,
  val colorRgb: FloatArray = floatArrayOf(1.0f, 0.96f, 0.90f),
  val intensity: Float = 1.25f,
  val range: Float = 18f,
  val spotAngleDeg: Float = 42f,
  val spotSoftness: Float = 0.35f,
  val areaWidth: Float = 2.2f,
  val areaHeight: Float = 2.2f,
  val castShadows: Boolean = true,
  val shadowBias: Float = 0.004f,
  val shadowSoftness: Float = 1.0f,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is LightSettings) return false
    return type == other.type &&
      colorRgb.contentEquals(other.colorRgb) &&
      intensity == other.intensity &&
      range == other.range &&
      spotAngleDeg == other.spotAngleDeg &&
      spotSoftness == other.spotSoftness &&
      areaWidth == other.areaWidth &&
      areaHeight == other.areaHeight &&
      castShadows == other.castShadows &&
      shadowBias == other.shadowBias &&
      shadowSoftness == other.shadowSoftness
  }

  override fun hashCode(): Int {
    var result = type.hashCode()
    result = 31 * result + colorRgb.contentHashCode()
    result = 31 * result + intensity.hashCode()
    return result
  }
}

enum class ShadowQuality(val label: String, val mapSize: Int, val pcfRadius: Int) {
  LOW("Low", 512, 0),
  MEDIUM("Med", 1024, 1),
  HIGH("High", 2048, 2),
}

enum class HdriEnvironment(
  val label: String,
  val skyZenith: FloatArray,
  val horizon: FloatArray,
  val ground: FloatArray,
  val sunTint: FloatArray,
) {
  STUDIO_GRAPHITE(
    label = "Studio",
    skyZenith = floatArrayOf(0.18f, 0.21f, 0.26f),
    horizon = floatArrayOf(0.12f, 0.14f, 0.17f),
    ground = floatArrayOf(0.06f, 0.07f, 0.085f),
    sunTint = floatArrayOf(1.0f, 0.96f, 0.90f),
  ),
  SUNSET_GOLDEN(
    label = "Sunset",
    skyZenith = floatArrayOf(0.17f, 0.22f, 0.42f),
    horizon = floatArrayOf(0.86f, 0.44f, 0.24f),
    ground = floatArrayOf(0.16f, 0.10f, 0.09f),
    sunTint = floatArrayOf(1.0f, 0.68f, 0.40f),
  ),
  OVERCAST_DAY(
    label = "Overcast",
    skyZenith = floatArrayOf(0.42f, 0.48f, 0.56f),
    horizon = floatArrayOf(0.62f, 0.65f, 0.70f),
    ground = floatArrayOf(0.18f, 0.19f, 0.20f),
    sunTint = floatArrayOf(0.92f, 0.95f, 1.0f),
  ),
  NEON_CYBER(
    label = "Neon",
    skyZenith = floatArrayOf(0.08f, 0.04f, 0.20f),
    horizon = floatArrayOf(0.28f, 0.12f, 0.44f),
    ground = floatArrayOf(0.03f, 0.08f, 0.14f),
    sunTint = floatArrayOf(0.32f, 0.92f, 1.0f),
  ),
  NIGHT_MOON(
    label = "Night",
    skyZenith = floatArrayOf(0.025f, 0.04f, 0.10f),
    horizon = floatArrayOf(0.07f, 0.10f, 0.19f),
    ground = floatArrayOf(0.02f, 0.025f, 0.04f),
    sunTint = floatArrayOf(0.66f, 0.78f, 1.0f),
  ),
  SOFT_CYCLORAMA(
    label = "Cyclorama",
    skyZenith = floatArrayOf(0.56f, 0.58f, 0.62f),
    horizon = floatArrayOf(0.76f, 0.77f, 0.79f),
    ground = floatArrayOf(0.32f, 0.33f, 0.35f),
    sunTint = floatArrayOf(1.0f, 0.99f, 0.96f),
  ),
}

data class Transform(
  val position: Vec3 = Vec3.ZERO,
  val rotationDeg: Vec3 = Vec3.ZERO,
  val scale: Vec3 = Vec3.ONE,
) {
  fun toMatrix(): FloatArray = Mat4.fromTRS(position, rotationDeg, scale)
}

data class TextureAsset(
  val id: String = UUID.randomUUID().toString(),
  val name: String,
  val bitmap: Bitmap,
  val version: Int = 0,
  val isEditableCopy: Boolean = false,
)

data class MaterialData(
  val id: String = UUID.randomUUID().toString(),
  val name: String = "Material",
  val baseColor: FloatArray = floatArrayOf(0.76f, 0.78f, 0.82f, 1.0f),
  val metallic: Float = 0.15f,
  val roughness: Float = 0.45f,
  val emissive: FloatArray = floatArrayOf(0f, 0f, 0f),
  val baseColorTextureId: String? = null,
  val normalTextureId: String? = null,
  val normalScale: Float = 1.0f,
  val doubleSided: Boolean = false,
  val alphaMode: AlphaMode = AlphaMode.OPAQUE,
  val alphaCutoff: Float = 0.5f,
  val unlit: Boolean = false,
  val specular: Float = 0.5f,
  val heightScale: Float = 0f,
  val heightTextureId: String? = null,
  val aoStrength: Float = 1.0f,
  val aoTextureId: String? = null,
  val category: String = "Custom",
) {
  val opacity: Float get() = baseColor.getOrElse(3) { 1f }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is MaterialData) return false
    return id == other.id &&
      name == other.name &&
      baseColor.contentEquals(other.baseColor) &&
      metallic == other.metallic &&
      roughness == other.roughness &&
      emissive.contentEquals(other.emissive) &&
      baseColorTextureId == other.baseColorTextureId &&
      normalTextureId == other.normalTextureId &&
      normalScale == other.normalScale &&
      doubleSided == other.doubleSided &&
      alphaMode == other.alphaMode &&
      alphaCutoff == other.alphaCutoff &&
      unlit == other.unlit &&
      specular == other.specular &&
      heightScale == other.heightScale &&
      heightTextureId == other.heightTextureId &&
      aoStrength == other.aoStrength &&
      aoTextureId == other.aoTextureId &&
      category == other.category
  }

  override fun hashCode(): Int = id.hashCode()
}

data class MeshPrimitive(
  val id: String = UUID.randomUUID().toString(),
  val positions: FloatArray,
  val normals: FloatArray,
  val uvs: FloatArray?,
  val indices: IntArray,
  val materialId: String? = null,
  val bounds: AABB = AABB.fromPositions(positions),
  val jointIndices: IntArray? = null,
  val jointWeights: FloatArray? = null,
) {
  val vertexCount: Int get() = positions.size / 3
  val triangleCount: Int get() = indices.size / 3
  val isSkinned: Boolean get() = jointIndices != null && jointWeights != null

  fun uniqueEdges(maxEdges: Int = MAX_UNIQUE_EDGES): List<EdgeKey> {
    val vCount = vertexCount
    if (vCount <= 0 || indices.size < 3) return emptyList()
    val set = LinkedHashSet<EdgeKey>(minOf(indices.size, maxEdges))
    var i = 0
    while (i + 2 < indices.size && set.size < maxEdges) {
      val a = indices[i]
      val b = indices[i + 1]
      val c = indices[i + 2]
      if (a in 0 until vCount && b in 0 until vCount && c in 0 until vCount) {
        if (a != b) set.add(EdgeKey.of(a, b))
        if (b != c && set.size < maxEdges) set.add(EdgeKey.of(b, c))
        if (c != a && set.size < maxEdges) set.add(EdgeKey.of(c, a))
      }
      i += 3
    }
    return set.toList()
  }

  companion object {
    const val MAX_UNIQUE_EDGES = 60_000
  }

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is MeshPrimitive) return false
    return id == other.id
  }

  override fun hashCode(): Int = id.hashCode()
}

data class SkinData(
  val id: String = UUID.randomUUID().toString(),
  val name: String = "Armature",
  val jointObjectIds: List<String>,
  val inverseBindMatrices: List<FloatArray>,
)

enum class AnimationPath {
  TRANSLATION,
  ROTATION,
  SCALE,
}

enum class AnimationInterpolation {
  LINEAR,
  STEP,
  CUBICSPLINE,
  BEZIER,
}

enum class EasingType(val label: String) {
  AUTO("Auto"),
  EASE_IN("Ease In"),
  EASE_OUT("Ease Out"),
  EASE_IN_OUT("In-Out"),
}

data class AnimationTrack(
  val targetObjectId: String,
  val path: AnimationPath,
  val interpolation: AnimationInterpolation,
  val times: FloatArray,
  val values: FloatArray,
  val easing: EasingType = EasingType.AUTO,
  val tangentIn: Float = 0f,
  val tangentOut: Float = 0f,
)

data class AnimationClip(
  val id: String = UUID.randomUUID().toString(),
  val name: String,
  val durationSec: Float,
  val tracks: List<AnimationTrack>,
  val isUserClip: Boolean = false,
)

data class SceneObject(
  val id: String = UUID.randomUUID().toString(),
  val name: String,
  val type: ObjectType,
  val parentId: String? = null,
  val transform: Transform = Transform(),
  val primitives: List<MeshPrimitive> = emptyList(),
  val visible: Boolean = true,
  val locked: Boolean = false,
  val hideFromRender: Boolean = false,
  val isImported: Boolean = false,
  val sourceFileName: String? = null,
  val primitiveKind: PrimitiveKind? = null,
  val materialId: String? = null,
  val skinId: String? = null,
  val cameraSettings: CameraSettings? = null,
  val lightSettings: LightSettings? = null,
  val imagePlaneSettings: ImagePlaneSettings? = null,
) {
  val effectiveCamera: CameraSettings
    get() = cameraSettings ?: CameraSettings()

  val effectiveLight: LightSettings
    get() = lightSettings ?: LightSettings()

  val localBounds: AABB
    get() {
      var out = AABB.EMPTY
      for (p in primitives) {
        out = out.union(p.bounds)
      }
      if (!out.isValid && (type == ObjectType.CAMERA || type == ObjectType.LIGHT)) {
        return AABB(Vec3(-0.35f, -0.35f, -0.35f), Vec3(0.35f, 0.35f, 0.35f))
      }
      if (!out.isValid && type == ObjectType.BONE) {
        return AABB(Vec3(-0.12f, -0.12f, -0.12f), Vec3(0.12f, 0.12f, 0.12f))
      }
      return out
    }

  val vertexCount: Int get() = primitives.sumOf { it.vertexCount }
  val triangleCount: Int get() = primitives.sumOf { it.triangleCount }
}

data class SceneData(
  val objects: List<SceneObject> = emptyList(),
  val materials: Map<String, MaterialData> = emptyMap(),
  val textures: Map<String, TextureAsset> = emptyMap(),
  val animations: List<AnimationClip> = emptyList(),
  val skins: Map<String, SkinData> = emptyMap(),
) {
  fun findObject(id: String?): SceneObject? = id?.let { target -> objects.firstOrNull { it.id == target } }

  fun cameras(): List<SceneObject> = objects.filter { it.type == ObjectType.CAMERA }
  fun lights(): List<SceneObject> = objects.filter { it.type == ObjectType.LIGHT }

  fun worldMatrix(
    objectId: String,
    cache: MutableMap<String, FloatArray> = mutableMapOf(),
    visiting: MutableSet<String> = mutableSetOf(),
    depth: Int = 0,
  ): FloatArray {
    cache[objectId]?.let { return it }
    if (depth > 128 || !visiting.add(objectId)) return Mat4.identity()
    val obj = findObject(objectId) ?: run {
      visiting.remove(objectId)
      return Mat4.identity()
    }
    val local = obj.transform.toMatrix()
    val world = if (obj.parentId != null && findObject(obj.parentId) != null) {
      Mat4.multiply(worldMatrix(obj.parentId, cache, visiting, depth + 1), local)
    } else {
      local
    }
    visiting.remove(objectId)
    cache[objectId] = world
    return world
  }

  fun isEffectivelyVisible(objectId: String): Boolean {
    var cur = findObject(objectId) ?: return false
    var guard = 0
    while (guard++ < 100) {
      if (!cur.visible) return false
      cur = findObject(cur.parentId) ?: return true
    }
    return true
  }

  fun subtreeIds(rootId: String): Set<String> {
    val result = linkedSetOf(rootId)
    val queue = ArrayDeque<String>()
    queue.add(rootId)
    while (queue.isNotEmpty()) {
      val current = queue.removeFirst()
      for (obj in objects) {
        if (obj.parentId == current && result.add(obj.id)) {
          queue.add(obj.id)
        }
      }
    }
    return result
  }

  fun worldBounds(objectId: String): AABB {
    val cache = mutableMapOf<String, FloatArray>()
    var out = AABB.EMPTY
    for (id in subtreeIds(objectId)) {
      val obj = findObject(id) ?: continue
      val local = obj.localBounds
      if (local.isValid) {
        out = out.union(local.transformed(worldMatrix(id, cache)))
      }
    }
    return out
  }

  fun totalVertices(): Int = objects.sumOf { it.vertexCount }
  fun totalTriangles(): Int = objects.sumOf { it.triangleCount }
}

data class ViewportSettings(
  val showGrid: Boolean = true,
  val showAxes: Boolean = true,
  val showFloor: Boolean = true,
  val showCursor3D: Boolean = true,
  val cursor3DPos: Vec3 = Vec3.ZERO,
  val showObjectOrigin: Boolean = true,
  val showSelectionOutline: Boolean = true,
  val showCameraGuides: Boolean = true,
  val showLightGuides: Boolean = true,
  val showMeasurements: Boolean = false,
  val showHelpers: Boolean = true,
  val showBones: Boolean = true,
  val showWireframeOverlay: Boolean = false,
  val showStats: Boolean = true,
  val snapToGrid: Boolean = false,
  val snapMode: SnapMode = SnapMode.OFF,
  val snapIncrement: Float = 0.25f,
  val transformSpace: TransformSpace = TransformSpace.GLOBAL,
  val viewportProjection: ViewportProjectionMode = ViewportProjectionMode.PERSPECTIVE,
  val interfaceMode: InterfaceMode = InterfaceMode.AUTO,
  val autoRotateLandscapeInDesktop: Boolean = false,
  val autoFrameImports: Boolean = true,
  val shadingMode: ShadingMode = ShadingMode.MATERIAL,
  val ambientStrength: Float = 0.42f,
  val keyLightIntensity: Float = 1.15f,
  // Step 7 cinematic camera & lighting settings
  val activeCameraId: String? = "obj_default_camera",
  val useSceneCamera: Boolean = false,
  val shadowsEnabled: Boolean = true,
  val shadowQuality: ShadowQuality = ShadowQuality.MEDIUM,
  val hdriEnvironment: HdriEnvironment = HdriEnvironment.STUDIO_GRAPHITE,
  val hdriStrength: Float = 0.85f,
  val hdriRotationDeg: Float = 0f,
  val aoEnabled: Boolean = true,
  val aoStrength: Float = 0.45f,
  val exposure: Float = 1.0f,
  val antiAliasing: Boolean = true,
  val dofPreview: Boolean = true,
  val qualityPreset: com.example.engine.device.QualityPreset = com.example.engine.device.QualityPreset.AUTO,
  val adaptivePerformanceEnabled: Boolean = true,
)

data class OrbitCameraState(
  val target: Vec3 = Vec3(0f, 0.5f, 0f),
  val yawDeg: Float = 38f,
  val pitchDeg: Float = 26f,
  val distance: Float = 6.2f,
  val fovDeg: Float = 42f,
) {
  fun eyePosition(): Vec3 {
    val yaw = Math.toRadians(yawDeg.toDouble())
    val pitch = Math.toRadians(pitchDeg.toDouble())
    val cosPitch = kotlin.math.cos(pitch).toFloat()
    return Vec3(
      x = target.x + distance * cosPitch * kotlin.math.sin(yaw).toFloat(),
      y = target.y + distance * kotlin.math.sin(pitch).toFloat(),
      z = target.z + distance * cosPitch * kotlin.math.cos(yaw).toFloat(),
    )
  }

  companion object {
    val DEFAULT = OrbitCameraState()
  }
}
