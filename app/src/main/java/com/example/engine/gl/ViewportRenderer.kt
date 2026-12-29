package com.example.engine.gl

import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import com.example.engine.math.Mat4
import com.example.engine.math.Quat
import com.example.engine.math.Ray
import com.example.engine.math.Vec3
import com.example.engine.modeling.MeshEditor
import com.example.engine.scene.AlphaMode
import com.example.engine.scene.CameraProjectionType
import com.example.engine.scene.EdgeKey
import com.example.engine.scene.GizmoAxis
import com.example.engine.scene.LightSettings
import com.example.engine.scene.LightType
import com.example.engine.scene.MaterialData
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.OrbitCameraState
import com.example.engine.scene.SceneData
import com.example.engine.scene.SelectionMode
import com.example.engine.scene.ShadingMode
import com.example.engine.scene.SnapMode
import com.example.engine.scene.TransformTool
import com.example.engine.scene.ViewportProjectionMode
import com.example.engine.scene.ViewportSettings
import com.example.engine.vfx.VfxRenderBuffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class ViewportRenderer(
  private val onCameraChanged: (OrbitCameraState) -> Unit,
  private val onFpsUpdated: (Int) -> Unit,
) : GLSurfaceView.Renderer {

  private class GpuMesh(
    val vertexCount: Int,
    val posBuf: FloatBuffer,
    val normBuf: FloatBuffer,
    val uvBuf: FloatBuffer,
    val idxBufShort: ShortBuffer?,
    val idxBufInt: IntBuffer?,
    val indexCount: Int,
    val wireBuf: FloatBuffer,
    val wireVertCount: Int,
  )

  private data class CachedTex(val glId: Int, val version: Int)

  // Shared volatile state read on GL thread
  @Volatile var sceneData: SceneData = SceneData()
  @Volatile var selectedObjectId: String? = null
  @Volatile var selectedObjectIds: Set<String> = emptySet()
  @Volatile var selectionMode: SelectionMode = SelectionMode.OBJECT
  @Volatile var selectedVertices: Set<Int> = emptySet()
  @Volatile var selectedEdges: Set<EdgeKey> = emptySet()
  @Volatile var selectedFaces: Set<Int> = emptySet()
  @Volatile var activeTool: TransformTool = TransformTool.MOVE
  @Volatile var activeGizmoAxis: GizmoAxis = GizmoAxis.NONE
  @Volatile var settings: ViewportSettings = ViewportSettings()
  @Volatile var vfxBuffer: VfxRenderBuffer? = null
  @Volatile var sculptModeEnabled: Boolean = false
  @Volatile var weightPaintEnabled: Boolean = false
  @Volatile var brushPreviewWorldPos: Vec3? = null
  @Volatile var brushPreviewRadius: Float = 0.55f

  // Camera with smooth target interpolation
  @Volatile var currentCamera: OrbitCameraState = OrbitCameraState.DEFAULT
  @Volatile var targetCamera: OrbitCameraState = OrbitCameraState.DEFAULT
  @Volatile private var cameraTransitionActive = false

  // Cached matrices for touch raycasting
  @Volatile private var lastViewProj = Mat4.identity()
  @Volatile private var lastInvViewProj = Mat4.identity()
  @Volatile var viewportWidth = 1
  @Volatile var viewportHeight = 1
  @Volatile var maxTextureSize = 2048

  // Universal Adaptive Performance limits (never mutate user scene geometry)
  @Volatile var adaptiveRenderScale: Float = 1.0f
  @Volatile var adaptiveTargetFrameNs: Long = 16_666_666L
  @Volatile var adaptiveMaxTextureRes: Int = 2048
  @Volatile var adaptiveAoAllowed: Boolean = true
  @Volatile var adaptiveShadowsAllowed: Boolean = true
  @Volatile var adaptiveShadowCap: com.example.engine.scene.ShadowQuality = com.example.engine.scene.ShadowQuality.HIGH
  @Volatile var adaptiveLodFactor: Float = 1.0f

  private var supportsUintIndices = false

  // GL programs
  private var programsReady = false
  private var backdropProgram = 0
  private var shadowProgram = 0
  private var meshProgram = 0
  private var lineProgram = 0
  private var particleProgram = 0
  private val gizmoRenderer = GizmoRenderer()

  // Shadow map FBO
  private var shadowFbo = 0
  private var shadowColorTex = 0
  private var shadowDepthRb = 0
  private var allocatedShadowSize = 0
  private var shadowFallbackTex = 0

  // Backdrop quad & uniforms
  private lateinit var backdropBuf: FloatBuffer
  private var bgPosLoc = 0
  private var bgSkyZenithLoc = 0
  private var bgSkyHorizonLoc = 0
  private var bgSkyGroundLoc = 0
  private var bgSunTintLoc = 0
  private var bgHdriStrengthLoc = 0
  private var bgHdriRotLoc = 0
  private var bgExposureLoc = 0

  // Shadow shader locations
  private var sLightMvpLoc = 0
  private var sPosLoc = 0

  // Mesh shader locations
  private var mMvpLoc = 0
  private var mModelLoc = 0
  private var mNormalMatLoc = 0
  private var mLightSpaceMatLoc = 0
  private var mPosLoc = 0
  private var mNormLoc = 0
  private var mUvLoc = 0
  private var mBaseColorLoc = 0
  private var mMetallicLoc = 0
  private var mRoughnessLoc = 0
  private var mEmissiveLoc = 0
  private var mHasTexLoc = 0
  private var mBaseTexLoc = 0
  private var mHasNormalMapLoc = 0
  private var mNormalMapLoc = 0
  private var mNormalScaleLoc = 0
  private var mCamPosLoc = 0
  private var mLightCountLoc = 0
  private var mLightPosLoc = 0
  private var mLightDirLoc = 0
  private var mLightColorLoc = 0
  private var mLightParamsLoc = 0
  private var mLightAreaLoc = 0
  private var mSkyZenithLoc = 0
  private var mSkyHorizonLoc = 0
  private var mSkyGroundLoc = 0
  private var mHdriStrengthLoc = 0
  private var mHdriRotLoc = 0
  private var mAmbientLoc = 0
  private var mShadowsEnabledLoc = 0
  private var mShadowMapLoc = 0
  private var mShadowMapSizeLoc = 0
  private var mShadowBiasLoc = 0
  private var mShadowPcfRadiusLoc = 0
  private var mAoEnabledLoc = 0
  private var mAoStrengthLoc = 0
  private var mExposureLoc = 0
  private var mUnlitLoc = 0
  private var mAlphaCutoffLoc = 0
  private var mSelectedLoc = 0
  private var mSolidModeLoc = 0
  private var mIsWireTintLoc = 0
  private var mWireColorLoc = 0

  // Line shader locations
  private var lMvpLoc = 0
  private var lAlphaLoc = 0
  private var lPointSizeLoc = 0
  private var lPosLoc = 0
  private var lColorLoc = 0

  // Particle shader locations
  private var pMvpLoc = 0
  private var pPosLoc = 0
  private var pColLoc = 0
  private var pSizeLoc = 0

  // Static grid & axis buffers
  private lateinit var gridPosBuf: FloatBuffer
  private lateinit var gridColBuf: FloatBuffer
  private var gridVertCount = 0

  private lateinit var axisPosBuf: FloatBuffer
  private lateinit var axisColBuf: FloatBuffer
  private var axisVertCount = 0

  private lateinit var cameraHelperPosBuf: FloatBuffer
  private lateinit var cameraHelperColBuf: FloatBuffer
  private var cameraHelperVertCount = 0

  private lateinit var pointLightHelperPosBuf: FloatBuffer
  private lateinit var pointLightHelperColBuf: FloatBuffer
  private var pointLightHelperVertCount = 0

  private lateinit var spotLightHelperPosBuf: FloatBuffer
  private lateinit var spotLightHelperColBuf: FloatBuffer
  private var spotLightHelperVertCount = 0

  private lateinit var areaLightHelperPosBuf: FloatBuffer
  private lateinit var areaLightHelperColBuf: FloatBuffer
  private var areaLightHelperVertCount = 0

  private lateinit var sunLightHelperPosBuf: FloatBuffer
  private lateinit var sunLightHelperColBuf: FloatBuffer
  private var sunLightHelperVertCount = 0

  // GPU caches
  private val meshCache = HashMap<String, GpuMesh>()
  private val textureCache = HashMap<String, CachedTex>()
  private val edgeCache = HashMap<String, List<EdgeKey>>()
  private val defaultMaterial = MaterialData(id = "__default", name = "Default")

  // Reusable math arrays
  private val viewMat = FloatArray(16)
  private val projMat = FloatArray(16)
  private val viewProjMat = FloatArray(16)
  private val lightViewMat = FloatArray(16)
  private val lightProjMat = FloatArray(16)
  private val lightSpaceMat = FloatArray(16)
  private val mvpMat = FloatArray(16)
  private val normalMat = FloatArray(9)

  // Light uniform staging buffers (max 4 lights)
  private val lightPosArr = FloatArray(12)
  private val lightDirArr = FloatArray(12)
  private val lightColArr = FloatArray(12)
  private val lightParamArr = FloatArray(16)
  private val lightAreaArr = FloatArray(8)

  // Reusable staging buffers & temp matrix (avoid per-frame direct allocations)
  private val invNormalTmp = FloatArray(16)
  private var posStagingBuf: FloatBuffer? = null
  private var normStagingBuf: FloatBuffer? = null
  private var colStagingBuf: FloatBuffer? = null
  private var sizeStagingBuf: FloatBuffer? = null
  private var linePosStagingBuf: FloatBuffer? = null
  private var lineColStagingBuf: FloatBuffer? = null

  // Reusable per-frame collections & overlay scratch arrays (eliminates 60fps GC churn)
  private class DrawEntry(
    val world: FloatArray,
    val prim: MeshPrimitive,
    val objMaterialId: String?,
    val isSel: Boolean,
    val overridePos: FloatArray?,
    val overrideNorm: FloatArray?,
  )
  private val frameWorldMatrices = HashMap<String, FloatArray>(32)
  private val frameSelectedSubtree = HashSet<String>(16)
  private val frameOpaqueDraws = ArrayList<DrawEntry>(32)
  private val frameBlendDraws = ArrayList<DrawEntry>(16)
  private var overlayPosScratch = FloatArray(0)
  private var overlayColScratch = FloatArray(0)
  private val pendingMemoryTrim = java.util.concurrent.atomic.AtomicBoolean(false)
  private val trimCritical = java.util.concurrent.atomic.AtomicBoolean(false)

  // FPS tracking
  private var frameCount = 0
  private var lastFpsTimestamp = System.nanoTime()
  private var lastCameraNotify = 0L

  fun requestMemoryTrim(critical: Boolean) {
    if (critical) trimCritical.set(true)
    pendingMemoryTrim.set(true)
  }

  override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
    GLES20.glClearColor(0.08f, 0.09f, 0.11f, 1.0f)
    GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    GLES20.glEnable(GLES20.GL_CULL_FACE)
    GLES20.glCullFace(GLES20.GL_BACK)

    val ext = GLES20.glGetString(GLES20.GL_EXTENSIONS) ?: ""
    supportsUintIndices = ext.contains("GL_OES_element_index_uint")

    val maxTex = IntArray(1)
    GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTex, 0)
    maxTextureSize = maxTex[0].coerceAtLeast(1024)

    val glRendererStr = GLES20.glGetString(GLES20.GL_RENDERER) ?: "OpenGL ES GPU"
    val glVendorStr = GLES20.glGetString(GLES20.GL_VENDOR) ?: "Unknown"
    val glVersionStr = GLES20.glGetString(GLES20.GL_VERSION) ?: "OpenGL ES 2.0"
    com.example.engine.device.DeviceCapabilityEngine.updateGpuInfo(
      renderer = glRendererStr,
      vendor = glVendorStr,
      version = glVersionStr,
      maxTextureSize = maxTextureSize,
      supportsUintIndices = supportsUintIndices,
      extensions = ext,
    )

    // On GL context loss/recreation, handles from the previous context are already invalid;
    // reset them instead of calling glDelete* on stale IDs that could collide in the new context.
    shadowFallbackTex = 0
    meshCache.clear()
    textureCache.clear()
    synchronized(edgeCache) { edgeCache.clear() }
    shadowFbo = 0
    shadowColorTex = 0
    shadowDepthRb = 0
    allocatedShadowSize = 0
    backdropProgram = 0
    shadowProgram = 0
    meshProgram = 0
    lineProgram = 0
    particleProgram = 0
    shadowFallbackTex = createWhiteShadowFallbackTex()

    programsReady = false
    try {
      // Backdrop program
      backdropProgram = ShaderLibrary.compileProgram(ShaderLibrary.BACKDROP_VERTEX, ShaderLibrary.BACKDROP_FRAGMENT)
    bgPosLoc = GLES20.glGetAttribLocation(backdropProgram, "aPosition")
    bgSkyZenithLoc = GLES20.glGetUniformLocation(backdropProgram, "uSkyZenith")
    bgSkyHorizonLoc = GLES20.glGetUniformLocation(backdropProgram, "uSkyHorizon")
    bgSkyGroundLoc = GLES20.glGetUniformLocation(backdropProgram, "uSkyGround")
    bgSunTintLoc = GLES20.glGetUniformLocation(backdropProgram, "uSunTint")
    bgHdriStrengthLoc = GLES20.glGetUniformLocation(backdropProgram, "uHdriStrength")
    bgHdriRotLoc = GLES20.glGetUniformLocation(backdropProgram, "uHdriRotRad")
    bgExposureLoc = GLES20.glGetUniformLocation(backdropProgram, "uExposure")
    backdropBuf = floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))

    // Shadow map program
    shadowProgram = ShaderLibrary.compileProgram(ShaderLibrary.SHADOW_VERTEX, ShaderLibrary.SHADOW_FRAGMENT)
    sLightMvpLoc = GLES20.glGetUniformLocation(shadowProgram, "uLightMvp")
    sPosLoc = GLES20.glGetAttribLocation(shadowProgram, "aPosition")

    // Mesh PBR program
    meshProgram = ShaderLibrary.compileProgram(ShaderLibrary.MESH_VERTEX, ShaderLibrary.MESH_FRAGMENT)
    mMvpLoc = GLES20.glGetUniformLocation(meshProgram, "uMvp")
    mModelLoc = GLES20.glGetUniformLocation(meshProgram, "uModel")
    mNormalMatLoc = GLES20.glGetUniformLocation(meshProgram, "uNormalMatrix")
    mLightSpaceMatLoc = GLES20.glGetUniformLocation(meshProgram, "uLightSpaceMatrix")
    mPosLoc = GLES20.glGetAttribLocation(meshProgram, "aPosition")
    mNormLoc = GLES20.glGetAttribLocation(meshProgram, "aNormal")
    mUvLoc = GLES20.glGetAttribLocation(meshProgram, "aTexCoord")
    mBaseColorLoc = GLES20.glGetUniformLocation(meshProgram, "uBaseColor")
    mMetallicLoc = GLES20.glGetUniformLocation(meshProgram, "uMetallic")
    mRoughnessLoc = GLES20.glGetUniformLocation(meshProgram, "uRoughness")
    mEmissiveLoc = GLES20.glGetUniformLocation(meshProgram, "uEmissive")
    mHasTexLoc = GLES20.glGetUniformLocation(meshProgram, "uHasTexture")
    mBaseTexLoc = GLES20.glGetUniformLocation(meshProgram, "uBaseTexture")
    mHasNormalMapLoc = GLES20.glGetUniformLocation(meshProgram, "uHasNormalMap")
    mNormalMapLoc = GLES20.glGetUniformLocation(meshProgram, "uNormalMap")
    mNormalScaleLoc = GLES20.glGetUniformLocation(meshProgram, "uNormalScale")
    mCamPosLoc = GLES20.glGetUniformLocation(meshProgram, "uCameraPos")
    mLightCountLoc = GLES20.glGetUniformLocation(meshProgram, "uLightCount")
    mLightPosLoc = GLES20.glGetUniformLocation(meshProgram, "uLightPos")
    mLightDirLoc = GLES20.glGetUniformLocation(meshProgram, "uLightDir")
    mLightColorLoc = GLES20.glGetUniformLocation(meshProgram, "uLightColor")
    mLightParamsLoc = GLES20.glGetUniformLocation(meshProgram, "uLightParams")
    mLightAreaLoc = GLES20.glGetUniformLocation(meshProgram, "uLightArea")
    mSkyZenithLoc = GLES20.glGetUniformLocation(meshProgram, "uSkyZenith")
    mSkyHorizonLoc = GLES20.glGetUniformLocation(meshProgram, "uSkyHorizon")
    mSkyGroundLoc = GLES20.glGetUniformLocation(meshProgram, "uSkyGround")
    mHdriStrengthLoc = GLES20.glGetUniformLocation(meshProgram, "uHdriStrength")
    mHdriRotLoc = GLES20.glGetUniformLocation(meshProgram, "uHdriRotRad")
    mAmbientLoc = GLES20.glGetUniformLocation(meshProgram, "uAmbientStrength")
    mShadowsEnabledLoc = GLES20.glGetUniformLocation(meshProgram, "uShadowsEnabled")
    mShadowMapLoc = GLES20.glGetUniformLocation(meshProgram, "uShadowMap")
    mShadowMapSizeLoc = GLES20.glGetUniformLocation(meshProgram, "uShadowMapSize")
    mShadowBiasLoc = GLES20.glGetUniformLocation(meshProgram, "uShadowBias")
    mShadowPcfRadiusLoc = GLES20.glGetUniformLocation(meshProgram, "uShadowPcfRadius")
    mAoEnabledLoc = GLES20.glGetUniformLocation(meshProgram, "uAoEnabled")
    mAoStrengthLoc = GLES20.glGetUniformLocation(meshProgram, "uAoStrength")
    mExposureLoc = GLES20.glGetUniformLocation(meshProgram, "uExposure")
    mUnlitLoc = GLES20.glGetUniformLocation(meshProgram, "uUnlit")
    mAlphaCutoffLoc = GLES20.glGetUniformLocation(meshProgram, "uAlphaCutoff")
    mSelectedLoc = GLES20.glGetUniformLocation(meshProgram, "uSelected")
    mSolidModeLoc = GLES20.glGetUniformLocation(meshProgram, "uSolidMode")
    mIsWireTintLoc = GLES20.glGetUniformLocation(meshProgram, "uIsWireTint")
    mWireColorLoc = GLES20.glGetUniformLocation(meshProgram, "uWireColor")

    // Line shader
    lineProgram = ShaderLibrary.compileProgram(ShaderLibrary.LINE_VERTEX, ShaderLibrary.LINE_FRAGMENT)
    lMvpLoc = GLES20.glGetUniformLocation(lineProgram, "uMvp")
    lAlphaLoc = GLES20.glGetUniformLocation(lineProgram, "uAlphaMultiplier")
    lPointSizeLoc = GLES20.glGetUniformLocation(lineProgram, "uPointSize")
    lPosLoc = GLES20.glGetAttribLocation(lineProgram, "aPosition")
    lColorLoc = GLES20.glGetAttribLocation(lineProgram, "aColor")

    // Particle shader for VFX
    particleProgram = ShaderLibrary.compileProgram(ShaderLibrary.PARTICLE_VERTEX, ShaderLibrary.PARTICLE_FRAGMENT)
    pMvpLoc = GLES20.glGetUniformLocation(particleProgram, "uMvp")
    pPosLoc = GLES20.glGetAttribLocation(particleProgram, "aPosition")
    pColLoc = GLES20.glGetAttribLocation(particleProgram, "aColor")
    pSizeLoc = GLES20.glGetAttribLocation(particleProgram, "aSize")

    gizmoRenderer.init()
    buildFloorGridAndAxes()
    buildHelpers()
    checkGlError("onSurfaceCreated")
    programsReady = true
    } catch (t: Throwable) {
      android.util.Log.e("ViewportRenderer", "GL program initialization failed", t)
      com.example.engine.diagnostics.CrashLogger.recordNonFatal("ViewportRenderer.onSurfaceCreated", t)
      programsReady = false
    }
  }

  override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
    viewportWidth = width.coerceAtLeast(1)
    viewportHeight = height.coerceAtLeast(1)
    GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
  }

  override fun onDrawFrame(gl: GL10?) {
    frameCount++
    val now = System.nanoTime()
    if (now - lastFpsTimestamp >= 500_000_000L) {
      val fps = ((frameCount * 1_000_000_000.0) / (now - lastFpsTimestamp)).toInt().coerceIn(0, 120)
      frameCount = 0
      lastFpsTimestamp = now
      onFpsUpdated(fps)
    }

    if (cameraTransitionActive) {
      val c = currentCamera
      val t = targetCamera
      val k = 0.2f
      val nextYaw = lerpAngle(c.yawDeg, t.yawDeg, k)
      val nextPitch = c.pitchDeg + (t.pitchDeg - c.pitchDeg) * k
      val nextDist = c.distance + (t.distance - c.distance) * k
      val nextTarget = Vec3.lerp(c.target, t.target, k)
      currentCamera = OrbitCameraState(nextTarget, nextYaw, nextPitch, nextDist, c.fovDeg)

      val done = abs(angleDiff(nextYaw, t.yawDeg)) < 0.08f &&
        abs(nextPitch - t.pitchDeg) < 0.08f &&
        abs(nextDist - t.distance) < 0.01f &&
        nextTarget.distanceTo(t.target) < 0.008f
      if (done) {
        currentCamera = t
        cameraTransitionActive = false
      }
      val nowMs = now / 1_000_000L
      if (nowMs - lastCameraNotify > 32L || done) {
        lastCameraNotify = nowMs
        onCameraChanged(currentCamera)
      }
    }

    try {
      renderFrameInternal(
        targetW = viewportWidth,
        targetH = viewportHeight,
        includeOverlays = true,
        forceSceneCamera = settings.useSceneCamera,
        jitterX = 0f,
        jitterY = 0f,
      )
    } catch (t: Throwable) {
      android.util.Log.e("ViewportRenderer", "Frame render error", t)
      com.example.engine.diagnostics.CrashLogger.recordNonFatal("ViewportRenderer.onDrawFrame", t)
    }
  }

  /**
   * Renders a clean, production frame (no grid/gizmos/selection highlights) directly into
   * the currently bound framebuffer (used by OffscreenRenderEngine & VideoExportEngine).
   */
  fun renderCleanFrame(
    targetW: Int,
    targetH: Int,
    sceneOverride: SceneData,
    settingsOverride: ViewportSettings,
    orbitCamera: OrbitCameraState,
    useActiveSceneCamera: Boolean,
    jitterX: Float = 0f,
    jitterY: Float = 0f,
  ) {
    sceneData = sceneOverride
    settings = settingsOverride
    currentCamera = orbitCamera
    selectedObjectId = null
    selectedObjectIds = emptySet()
    renderFrameInternal(
      targetW = targetW,
      targetH = targetH,
      includeOverlays = false,
      forceSceneCamera = useActiveSceneCamera,
      jitterX = jitterX,
      jitterY = jitterY,
    )
  }

  private fun renderFrameInternal(
    targetW: Int,
    targetH: Int,
    includeOverlays: Boolean,
    forceSceneCamera: Boolean,
    jitterX: Float,
    jitterY: Float,
  ) {
    if (!programsReady) {
      GLES20.glViewport(0, 0, targetW, targetH)
      GLES20.glClearColor(0.08f, 0.09f, 0.11f, 1.0f)
      GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
      return
    }
    if (pendingMemoryTrim.getAndSet(false)) {
      performMemoryTrim(sceneData, critical = trimCritical.getAndSet(false))
    }
    val currentScene = sceneData
    val currentSettings = settings
    val worldMatrices = frameWorldMatrices
    worldMatrices.clear()
    val aspect = targetW.toFloat() / targetH.coerceAtLeast(1).toFloat()

    // Determine active view/projection (Orbit vs Scene Camera Perspective/Orthographic)
    val sceneCamObj = if (forceSceneCamera) {
      currentScene.findObject(currentSettings.activeCameraId)?.takeIf { it.type == ObjectType.CAMERA }
        ?: currentScene.cameras().firstOrNull()
    } else null

    val eye: Vec3
    if (sceneCamObj != null) {
      val camWorld = currentScene.worldMatrix(sceneCamObj.id, worldMatrices)
      val cs = sceneCamObj.effectiveCamera
      eye = Mat4.decomposeTranslation(camWorld)
      val fwd = Mat4.transformDirection(camWorld, Vec3(0f, 0f, -1f)).normalized()
      val up = Mat4.transformDirection(camWorld, Vec3(0f, 1f, 0f)).normalized().let {
        if (it.lengthSq() < 1e-4f) Vec3.UP else it
      }
      val lookTarget = eye + fwd * 5f
      Matrix.setLookAtM(viewMat, 0, eye.x, eye.y, eye.z, lookTarget.x, lookTarget.y, lookTarget.z, up.x, up.y, up.z)
      if (cs.projection == CameraProjectionType.ORTHOGRAPHIC) {
        val halfH = cs.orthoScale.coerceIn(0.5f, 40f) * 0.5f
        val halfW = halfH * aspect
        Matrix.orthoM(projMat, 0, -halfW, halfW, -halfH, halfH, cs.nearClip.coerceIn(0.01f, 5f), cs.farClip.coerceIn(20f, 5000f))
      } else {
        Matrix.perspectiveM(projMat, 0, cs.fovDeg.coerceIn(8f, 110f), aspect, cs.nearClip.coerceIn(0.01f, 5f), cs.farClip.coerceIn(20f, 5000f))
      }
    } else {
      val cam = currentCamera
      eye = cam.eyePosition()
      val near = (cam.distance * 0.02f).coerceIn(0.05f, 1.0f)
      val far = (cam.distance * 60f).coerceIn(120f, 5000f)
      Matrix.setLookAtM(viewMat, 0, eye.x, eye.y, eye.z, cam.target.x, cam.target.y, cam.target.z, 0f, 1f, 0f)
      if (currentSettings.viewportProjection == ViewportProjectionMode.ORTHOGRAPHIC) {
        val halfH = (cam.distance * kotlin.math.tan(Math.toRadians((cam.fovDeg * 0.5f).toDouble())).toFloat()).coerceIn(0.3f, 180f)
        val halfW = halfH * aspect
        Matrix.orthoM(projMat, 0, -halfW, halfW, -halfH, halfH, -far * 0.5f, far)
      } else {
        Matrix.perspectiveM(projMat, 0, cam.fovDeg, aspect, near, far)
      }
    }

    // Apply sub-pixel AA jitter when accumulating samples in offscreen high-quality render
    if (jitterX != 0f || jitterY != 0f) {
      projMat[8] += (jitterX * 2f) / targetW.coerceAtLeast(1)
      projMat[9] += (jitterY * 2f) / targetH.coerceAtLeast(1)
    }

    Matrix.multiplyMM(viewProjMat, 0, projMat, 0, viewMat, 0)
    if (includeOverlays) {
      lastViewProj = viewProjMat.copyOf()
      Mat4.invert(viewProjMat)?.let { lastInvViewProj = it }
    }

    // Gather up to 4 active lights
    val activeLights = currentScene.objects.filter { it.type == ObjectType.LIGHT && currentScene.isEffectivelyVisible(it.id) }.take(4)
    val lightCount = if (activeLights.isNotEmpty()) activeLights.size else 1
    var shadowCasterIdx = -1
    var shadowBias = 0.004f
    var shadowSoftness = 1.0f

    if (activeLights.isEmpty()) {
      // Studio fallback light if all lights hidden/deleted
      lightPosArr[0] = 3.4f; lightPosArr[1] = 4.8f; lightPosArr[2] = 2.8f
      lightDirArr[0] = -0.52f; lightDirArr[1] = -0.74f; lightDirArr[2] = -0.43f
      lightColArr[0] = 1.0f; lightColArr[1] = 0.96f; lightColArr[2] = 0.90f
      lightParamArr[0] = 1f; lightParamArr[1] = currentSettings.keyLightIntensity; lightParamArr[2] = 24f; lightParamArr[3] = 0.7f
      lightAreaArr[0] = 1.5f; lightAreaArr[1] = 1.5f
    } else {
      activeLights.forEachIndexed { idx, lObj ->
        val ls = lObj.effectiveLight
        val wMat = currentScene.worldMatrix(lObj.id, worldMatrices)
        val pos = Mat4.decomposeTranslation(wMat)
        val dir = Mat4.transformDirection(wMat, Vec3(0f, 0f, -1f)).normalized().let {
          if (it.lengthSq() < 1e-4f) Vec3(-0.4f, -0.8f, -0.4f).normalized() else it
        }
        val b3 = idx * 3
        val b4 = idx * 4
        val b2 = idx * 2
        lightPosArr[b3] = pos.x; lightPosArr[b3 + 1] = pos.y; lightPosArr[b3 + 2] = pos.z
        lightDirArr[b3] = dir.x; lightDirArr[b3 + 1] = dir.y; lightDirArr[b3 + 2] = dir.z
        lightColArr[b3] = ls.colorRgb.getOrElse(0) { 1f }
        lightColArr[b3 + 1] = ls.colorRgb.getOrElse(1) { 1f }
        lightColArr[b3 + 2] = ls.colorRgb.getOrElse(2) { 1f }
        val typeCode = when (ls.type) {
          LightType.POINT -> 0f
          LightType.DIRECTIONAL -> 1f
          LightType.SPOT -> 2f
          LightType.AREA -> 3f
        }
        lightParamArr[b4] = typeCode
        lightParamArr[b4 + 1] = ls.intensity * (if (idx == 0) currentSettings.keyLightIntensity / 1.15f else 1f)
        lightParamArr[b4 + 2] = ls.range
        lightParamArr[b4 + 3] = cos(Math.toRadians(ls.spotAngleDeg.coerceIn(5f, 89f).toDouble())).toFloat()
        lightAreaArr[b2] = if (ls.type == LightType.SPOT) ls.spotSoftness else ls.areaWidth
        lightAreaArr[b2 + 1] = ls.areaHeight
        if (shadowCasterIdx < 0 && ls.castShadows) {
          shadowCasterIdx = idx
          shadowBias = ls.shadowBias
          shadowSoftness = ls.shadowSoftness
        }
      }
    }

    // Build draw lists with CPU skeletal skinning (reusing per-frame lists to avoid GC churn)
    val primarySel = selectedObjectId
    val allSelectedIds = if (selectedObjectIds.isNotEmpty()) selectedObjectIds else setOfNotNull(primarySel)
    val selectedSubtree = frameSelectedSubtree
    selectedSubtree.clear()
    if (includeOverlays) {
      for (id in allSelectedIds) selectedSubtree.addAll(currentScene.subtreeIds(id))
    }

    val opaqueDrawList = frameOpaqueDraws
    val blendDrawList = frameBlendDraws
    opaqueDrawList.clear()
    blendDrawList.clear()
    for (obj in currentScene.objects) {
      if (obj.type != ObjectType.MESH || obj.primitives.isEmpty()) continue
      if (!currentScene.isEffectivelyVisible(obj.id)) continue
      if (!includeOverlays && obj.hideFromRender) continue
      val world = currentScene.worldMatrix(obj.id, worldMatrices)
      val worldInv = if (obj.skinId != null) Mat4.invert(world) else null
      val skin = obj.skinId?.let { currentScene.skins[it] }
      val isSel = obj.id in selectedSubtree
      for (prim in obj.primitives) {
        val mat = currentScene.materials[prim.materialId ?: obj.materialId] ?: defaultMaterial
        var skPos: FloatArray? = null
        var skNorm: FloatArray? = null
        if (skin != null && worldInv != null && prim.isSkinned) {
          MeshEditor.computeSkinnedArrays(prim, skin, worldInv, currentScene, worldMatrices)?.let {
            skPos = it.first; skNorm = it.second
          }
        }
        val entry = DrawEntry(world, prim, obj.materialId, isSel, skPos, skNorm)
        if (mat.alphaMode == AlphaMode.BLEND || mat.opacity < 0.99f) {
          blendDrawList.add(entry)
        } else {
          opaqueDrawList.add(entry)
        }
      }
    }

    // 0. Optional Shadow Map Pass (capped by adaptive performance/thermal profile)
    val effectiveShadowQuality = if (currentSettings.shadowQuality.ordinal <= adaptiveShadowCap.ordinal) {
      currentSettings.shadowQuality
    } else {
      adaptiveShadowCap
    }
    val activeShadowActive = currentSettings.shadowsEnabled &&
      adaptiveShadowsAllowed &&
      currentSettings.shadingMode != ShadingMode.WIREFRAME &&
      shadowCasterIdx >= 0
    val desiredShadowSize = effectiveShadowQuality.mapSize.coerceIn(256, maxTextureSize)
    var shadowMapTexToBind = shadowFallbackTex
    if (activeShadowActive && ensureShadowFbo(desiredShadowSize)) {
      val b3 = shadowCasterIdx * 3
      val lPos = Vec3(lightPosArr[b3], lightPosArr[b3 + 1], lightPosArr[b3 + 2])
      val lDir = Vec3(lightDirArr[b3], lightDirArr[b3 + 1], lightDirArr[b3 + 2]).normalized()
      val focus = Vec3(0f, 0.5f, 0f)
      val casterType = lightParamArr[shadowCasterIdx * 4]
      if (casterType > 0.5f && casterType < 1.5f) {
        // Directional shadow frustum
        val sunEye = focus - lDir * 12f
        Matrix.setLookAtM(lightViewMat, 0, sunEye.x, sunEye.y, sunEye.z, focus.x, focus.y, focus.z, 0f, 1f, 0f)
        Matrix.orthoM(lightProjMat, 0, -7.5f, 7.5f, -7.5f, 7.5f, 1f, 32f)
      } else {
        // Spot/Point/Area shadow frustum
        val lookAt = lPos + lDir * 5f
        Matrix.setLookAtM(lightViewMat, 0, lPos.x, lPos.y, lPos.z, lookAt.x, lookAt.y, lookAt.z, 0f, 1f, 0f)
        Matrix.perspectiveM(lightProjMat, 0, 72f, 1f, 0.5f, 28f)
      }
      Matrix.multiplyMM(lightSpaceMat, 0, lightProjMat, 0, lightViewMat, 0)

      GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, shadowFbo)
      GLES20.glViewport(0, 0, allocatedShadowSize, allocatedShadowSize)
      GLES20.glClearColor(1f, 1f, 1f, 1f)
      GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
      GLES20.glUseProgram(shadowProgram)
      if (sPosLoc >= 0) GLES20.glEnableVertexAttribArray(sPosLoc)
      GLES20.glEnable(GLES20.GL_CULL_FACE)
      GLES20.glCullFace(GLES20.GL_FRONT)
      for (entry in opaqueDrawList) {
        val gpuMesh = getOrUploadMesh(entry.prim) ?: continue
        val drawCount = (gpuMesh.indexCount / 3) * 3
        if (drawCount <= 0 || sPosLoc < 0) continue
        Matrix.multiplyMM(mvpMat, 0, lightSpaceMat, 0, entry.world, 0)
        GLES20.glUniformMatrix4fv(sLightMvpLoc, 1, false, mvpMat, 0)
        val requiredPosFloats = gpuMesh.vertexCount * 3
        val pBuf = if (entry.overridePos != null && entry.overridePos.size >= requiredPosFloats) {
          writePosStaging(entry.overridePos, requiredPosFloats)
        } else {
          gpuMesh.posBuf
        }
        pBuf.position(0)
        GLES20.glVertexAttribPointer(sPosLoc, 3, GLES20.GL_FLOAT, false, 0, pBuf)
        if (gpuMesh.idxBufShort != null) {
          gpuMesh.idxBufShort.position(0)
          GLES20.glDrawElements(GLES20.GL_TRIANGLES, drawCount, GLES20.GL_UNSIGNED_SHORT, gpuMesh.idxBufShort)
        } else if (gpuMesh.idxBufInt != null && supportsUintIndices) {
          gpuMesh.idxBufInt.position(0)
          GLES20.glDrawElements(GLES20.GL_TRIANGLES, drawCount, GLES20.GL_UNSIGNED_INT, gpuMesh.idxBufInt)
        }
      }
      GLES20.glCullFace(GLES20.GL_BACK)
      if (sPosLoc >= 0) GLES20.glDisableVertexAttribArray(sPosLoc)
      GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
      shadowMapTexToBind = shadowColorTex
    } else {
      Matrix.setIdentityM(lightSpaceMat, 0)
    }

    GLES20.glViewport(0, 0, targetW, targetH)
    GLES20.glClearColor(0.08f, 0.09f, 0.11f, 1.0f)
    GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

    // 1. HDRI Backdrop
    val hdri = currentSettings.hdriEnvironment
    val hdriRotRad = Math.toRadians(currentSettings.hdriRotationDeg.toDouble()).toFloat()
    drawBackdrop(hdri.skyZenith, hdri.horizon, hdri.ground, hdri.sunTint, currentSettings.hdriStrength, hdriRotRad, currentSettings.exposure)

    // 2. Floor plane frame, grid & axes (only in interactive viewport)
    if (includeOverlays && (currentSettings.showGrid || currentSettings.showAxes || currentSettings.showFloor)) {
      drawGridAndAxes(currentSettings.showGrid, currentSettings.showAxes)
      if (currentSettings.showFloor) {
        drawFloorBoundary()
      }
    }

    // 3. PBR Meshes
    fun renderList(entries: List<DrawEntry>, isBlend: Boolean) {
      if (entries.isEmpty()) return
      GLES20.glUseProgram(meshProgram)
      GLES20.glUniform3f(mCamPosLoc, eye.x, eye.y, eye.z)
      GLES20.glUniformMatrix4fv(mLightSpaceMatLoc, 1, false, lightSpaceMat, 0)
      GLES20.glUniform1i(mLightCountLoc, lightCount)
      GLES20.glUniform3fv(mLightPosLoc, 4, lightPosArr, 0)
      GLES20.glUniform3fv(mLightDirLoc, 4, lightDirArr, 0)
      GLES20.glUniform3fv(mLightColorLoc, 4, lightColArr, 0)
      GLES20.glUniform4fv(mLightParamsLoc, 4, lightParamArr, 0)
      GLES20.glUniform2fv(mLightAreaLoc, 4, lightAreaArr, 0)

      GLES20.glUniform3f(mSkyZenithLoc, hdri.skyZenith[0], hdri.skyZenith[1], hdri.skyZenith[2])
      GLES20.glUniform3f(mSkyHorizonLoc, hdri.horizon[0], hdri.horizon[1], hdri.horizon[2])
      GLES20.glUniform3f(mSkyGroundLoc, hdri.ground[0], hdri.ground[1], hdri.ground[2])
      GLES20.glUniform1f(mHdriStrengthLoc, currentSettings.hdriStrength)
      GLES20.glUniform1f(mHdriRotLoc, hdriRotRad)
      GLES20.glUniform1f(mAmbientLoc, currentSettings.ambientStrength)

      GLES20.glUniform1f(mShadowsEnabledLoc, if (activeShadowActive && shadowMapTexToBind == shadowColorTex) 1f else 0f)
      GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
      GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, shadowMapTexToBind)
      GLES20.glUniform1i(mShadowMapLoc, 2)
      GLES20.glUniform1f(mShadowMapSizeLoc, allocatedShadowSize.coerceAtLeast(512).toFloat())
      GLES20.glUniform1f(mShadowBiasLoc, shadowBias)
      GLES20.glUniform1f(mShadowPcfRadiusLoc, effectiveShadowQuality.pcfRadius * shadowSoftness)

      GLES20.glUniform1f(mAoEnabledLoc, if (currentSettings.aoEnabled && adaptiveAoAllowed) 1f else 0f)
      GLES20.glUniform1f(mAoStrengthLoc, currentSettings.aoStrength)
      GLES20.glUniform1f(mExposureLoc, currentSettings.exposure)
      GLES20.glUniform1f(mSolidModeLoc, if (currentSettings.shadingMode == ShadingMode.SOLID) 1f else 0f)

      if (mPosLoc >= 0) GLES20.glEnableVertexAttribArray(mPosLoc)
      if (mNormLoc >= 0) GLES20.glEnableVertexAttribArray(mNormLoc)
      if (mUvLoc >= 0) GLES20.glEnableVertexAttribArray(mUvLoc)

      if (isBlend) {
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
      } else {
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDepthMask(true)
      }

      for (entry in entries) {
        val gpuMesh = getOrUploadMesh(entry.prim) ?: continue
        val mat = currentScene.materials[entry.prim.materialId ?: entry.objMaterialId] ?: defaultMaterial

        if (mat.doubleSided || currentSettings.shadingMode == ShadingMode.WIREFRAME || isBlend) {
          GLES20.glDisable(GLES20.GL_CULL_FACE)
        } else {
          GLES20.glEnable(GLES20.GL_CULL_FACE)
        }

        Matrix.multiplyMM(mvpMat, 0, viewProjMat, 0, entry.world, 0)
        computeNormalMatrix(entry.world, normalMat)

        GLES20.glUniformMatrix4fv(mMvpLoc, 1, false, mvpMat, 0)
        GLES20.glUniformMatrix4fv(mModelLoc, 1, false, entry.world, 0)
        GLES20.glUniformMatrix3fv(mNormalMatLoc, 1, false, normalMat, 0)
        GLES20.glUniform4f(
          mBaseColorLoc,
          mat.baseColor.getOrElse(0) { 0.76f },
          mat.baseColor.getOrElse(1) { 0.78f },
          mat.baseColor.getOrElse(2) { 0.82f },
          mat.opacity,
        )
        GLES20.glUniform1f(mMetallicLoc, mat.metallic)
        GLES20.glUniform1f(mRoughnessLoc, mat.roughness)
        GLES20.glUniform3f(
          mEmissiveLoc,
          mat.emissive.getOrElse(0) { 0f },
          mat.emissive.getOrElse(1) { 0f },
          mat.emissive.getOrElse(2) { 0f },
        )
        GLES20.glUniform1f(mUnlitLoc, if (mat.unlit) 1f else 0f)
        GLES20.glUniform1f(mAlphaCutoffLoc, if (mat.alphaMode == AlphaMode.MASK) mat.alphaCutoff else 0f)
        GLES20.glUniform1f(mSelectedLoc, if (includeOverlays && currentSettings.showSelectionOutline && entry.isSel && selectionMode == SelectionMode.OBJECT) 1f else 0f)

        val useTextures = currentSettings.shadingMode == ShadingMode.MATERIAL || currentSettings.shadingMode == ShadingMode.RENDERED
        val baseTexAsset = mat.baseColorTextureId?.let { currentScene.textures[it] }
        val baseGlTex = baseTexAsset?.let { getOrUploadTexture(it.id, it.bitmap, it.version) }
        if (baseGlTex != null && useTextures) {
          GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
          GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, baseGlTex)
          GLES20.glUniform1i(mBaseTexLoc, 0)
          GLES20.glUniform1f(mHasTexLoc, 1f)
        } else {
          GLES20.glUniform1f(mHasTexLoc, 0f)
        }

        val normalTexAsset = mat.normalTextureId?.let { currentScene.textures[it] }
        val normalGlTex = normalTexAsset?.let { getOrUploadTexture(it.id, it.bitmap, it.version) }
        if (normalGlTex != null && useTextures) {
          GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
          GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, normalGlTex)
          GLES20.glUniform1i(mNormalMapLoc, 1)
          GLES20.glUniform1f(mHasNormalMapLoc, 1f)
          GLES20.glUniform1f(mNormalScaleLoc, mat.normalScale)
        } else {
          GLES20.glUniform1f(mHasNormalMapLoc, 0f)
        }

        val requiredPosFloats = gpuMesh.vertexCount * 3
        val pBuf = if (entry.overridePos != null && entry.overridePos.size >= requiredPosFloats) {
          writePosStaging(entry.overridePos, requiredPosFloats)
        } else {
          gpuMesh.posBuf
        }
        val nBuf = if (entry.overrideNorm != null && entry.overrideNorm.size >= requiredPosFloats) {
          writeNormStaging(entry.overrideNorm, requiredPosFloats)
        } else {
          gpuMesh.normBuf
        }

        if (currentSettings.shadingMode != ShadingMode.WIREFRAME) {
          pBuf.position(0)
          nBuf.position(0)
          gpuMesh.uvBuf.position(0)
          if (mPosLoc >= 0) GLES20.glVertexAttribPointer(mPosLoc, 3, GLES20.GL_FLOAT, false, 0, pBuf)
          if (mNormLoc >= 0) {
            GLES20.glEnableVertexAttribArray(mNormLoc)
            GLES20.glVertexAttribPointer(mNormLoc, 3, GLES20.GL_FLOAT, false, 0, nBuf)
          }
          if (mUvLoc >= 0) {
            GLES20.glEnableVertexAttribArray(mUvLoc)
            GLES20.glVertexAttribPointer(mUvLoc, 2, GLES20.GL_FLOAT, false, 0, gpuMesh.uvBuf)
          }
          GLES20.glUniform1f(mIsWireTintLoc, 0f)
          val drawCount = (gpuMesh.indexCount / 3) * 3
          if (drawCount > 0 && mPosLoc >= 0) {
            if (gpuMesh.idxBufShort != null) {
              gpuMesh.idxBufShort.position(0)
              GLES20.glDrawElements(GLES20.GL_TRIANGLES, drawCount, GLES20.GL_UNSIGNED_SHORT, gpuMesh.idxBufShort)
            } else if (gpuMesh.idxBufInt != null && supportsUintIndices) {
              gpuMesh.idxBufInt.position(0)
              GLES20.glDrawElements(GLES20.GL_TRIANGLES, drawCount, GLES20.GL_UNSIGNED_INT, gpuMesh.idxBufInt)
            }
          }
        }

        val drawWire = currentSettings.shadingMode == ShadingMode.WIREFRAME ||
          (includeOverlays && (currentSettings.showWireframeOverlay || (currentSettings.showSelectionOutline && entry.isSel)))
        if (drawWire) {
          GLES20.glUniform1f(mIsWireTintLoc, 1f)
          if (includeOverlays && currentSettings.showSelectionOutline && entry.isSel && currentSettings.shadingMode != ShadingMode.WIREFRAME) {
            GLES20.glUniform3f(mWireColorLoc, 0.96f, 0.49f, 0.20f)
            GLES20.glLineWidth(2.1f)
          } else if (currentSettings.shadingMode == ShadingMode.WIREFRAME) {
            GLES20.glUniform3f(mWireColorLoc, 0.72f, 0.78f, 0.88f)
            GLES20.glLineWidth(1.4f)
          } else {
            GLES20.glUniform3f(mWireColorLoc, 0.22f, 0.26f, 0.34f)
            GLES20.glLineWidth(1.2f)
          }
          val safeWireVerts = minOf(gpuMesh.wireVertCount, gpuMesh.wireBuf.capacity() / 3)
          if (safeWireVerts > 0 && mPosLoc >= 0) {
            // CRITICAL: Disable normal and UV attribute arrays before drawing wireBuf.
            // wireVertCount is 3x-6x larger than vertexCount; leaving normBuf/uvBuf enabled
            // causes the native GLES driver to read past their direct ByteBuffers (SIGSEGV / SEGV_ACCERR).
            if (mNormLoc >= 0) GLES20.glDisableVertexAttribArray(mNormLoc)
            if (mUvLoc >= 0) GLES20.glDisableVertexAttribArray(mUvLoc)
            gpuMesh.wireBuf.position(0)
            GLES20.glVertexAttribPointer(mPosLoc, 3, GLES20.GL_FLOAT, false, 0, gpuMesh.wireBuf)
            GLES20.glDrawArrays(GLES20.GL_LINES, 0, safeWireVerts)
          }
        }
      }

      GLES20.glDepthMask(true)
      GLES20.glDisable(GLES20.GL_BLEND)
      GLES20.glEnable(GLES20.GL_CULL_FACE)
      if (mPosLoc >= 0) GLES20.glDisableVertexAttribArray(mPosLoc)
      if (mNormLoc >= 0) GLES20.glDisableVertexAttribArray(mNormLoc)
      if (mUvLoc >= 0) GLES20.glDisableVertexAttribArray(mUvLoc)
    }

    renderList(opaqueDrawList, false)
    if (blendDrawList.isNotEmpty()) {
      blendDrawList.sortByDescending { eye.distanceTo(Mat4.decomposeTranslation(it.world)) }
      renderList(blendDrawList, true)
    }

    // Render live GPU VFX particles (smoke, fire, water, fluid swirl, explosions)
    vfxBuffer?.let { vfx ->
      if (vfx.count > 0) drawVfxParticles(vfx)
    }

    if (includeOverlays) {
      if (currentSettings.showHelpers && (currentSettings.showCameraGuides || currentSettings.showLightGuides)) {
        drawSceneHelpers(
          currentScene,
          worldMatrices,
          primarySel,
          sceneCamObj?.id,
          showCameras = currentSettings.showCameraGuides,
          showLights = currentSettings.showLightGuides,
        )
      }

      if (currentSettings.showCursor3D) {
        drawCursor3DOverlay(currentSettings.cursor3DPos)
      }

      brushPreviewWorldPos?.let { center ->
        if (sculptModeEnabled || weightPaintEnabled) {
          drawBrushCursor(center, brushPreviewRadius, if (weightPaintEnabled) floatArrayOf(0.28f, 0.85f, 1.0f, 0.9f) else floatArrayOf(1.0f, 0.56f, 0.16f, 0.9f))
        }
      }

      val selObj = currentScene.findObject(primarySel)
      if (selObj != null && currentSettings.showObjectOrigin) {
        val origin = computeSelectionPivot(currentScene, selObj.id, worldMatrices)
        drawObjectOriginOverlay(origin)
      }
      if (selObj != null && currentSettings.showMeasurements) {
        val bounds = currentScene.worldBounds(selObj.id)
        if (bounds.isValid) drawBoundsOverlay(bounds.min, bounds.max)
      }

      if (selObj != null && selObj.type == ObjectType.MESH && selObj.primitives.isNotEmpty() && selectionMode != SelectionMode.OBJECT && !sculptModeEnabled && !weightPaintEnabled) {
        drawSubObjectOverlay(selObj.primitives.first(), currentScene.worldMatrix(selObj.id, worldMatrices))
      }

      if (currentSettings.showBones && currentScene.objects.any { it.type == ObjectType.BONE }) {
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)
        drawBonesOverlay(currentScene, worldMatrices, allSelectedIds)
      }

      if (selObj != null && activeTool != TransformTool.SELECT && selectionMode == SelectionMode.OBJECT && !sculptModeEnabled && !weightPaintEnabled) {
        val origin = computeSelectionPivot(currentScene, selObj.id, worldMatrices)
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)
        gizmoRenderer.draw(viewProjMat, origin, eye, activeTool, activeGizmoAxis)
      }

      pruneUnusedCaches(currentScene)
    }
  }

  private fun drawVfxParticles(vfx: VfxRenderBuffer) {
    GLES20.glUseProgram(particleProgram)
    GLES20.glUniformMatrix4fv(pMvpLoc, 1, false, viewProjMat, 0)
    GLES20.glEnable(GLES20.GL_BLEND)
    if (vfx.additiveBlend) {
      GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
    } else {
      GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }
    GLES20.glDepthMask(false)
    GLES20.glDisable(GLES20.GL_CULL_FACE)
    val safeCount = minOf(
      vfx.count,
      vfx.positions.size / 3,
      vfx.colors.size / 4,
      vfx.sizes.size,
    )
    if (safeCount <= 0) {
      GLES20.glDepthMask(true)
      GLES20.glDisable(GLES20.GL_BLEND)
      GLES20.glEnable(GLES20.GL_CULL_FACE)
      return
    }
    val pb = writePosStaging(vfx.positions)
    val cb = writeColStaging(vfx.colors)
    val sb = writeSizeStaging(vfx.sizes)
    GLES20.glEnableVertexAttribArray(pPosLoc)
    GLES20.glEnableVertexAttribArray(pColLoc)
    GLES20.glEnableVertexAttribArray(pSizeLoc)
    GLES20.glVertexAttribPointer(pPosLoc, 3, GLES20.GL_FLOAT, false, 0, pb)
    GLES20.glVertexAttribPointer(pColLoc, 4, GLES20.GL_FLOAT, false, 0, cb)
    GLES20.glVertexAttribPointer(pSizeLoc, 1, GLES20.GL_FLOAT, false, 0, sb)
    GLES20.glDrawArrays(GLES20.GL_POINTS, 0, safeCount)
    GLES20.glDisableVertexAttribArray(pPosLoc)
    GLES20.glDisableVertexAttribArray(pColLoc)
    GLES20.glDisableVertexAttribArray(pSizeLoc)
    GLES20.glDepthMask(true)
    GLES20.glDisable(GLES20.GL_BLEND)
    GLES20.glEnable(GLES20.GL_CULL_FACE)
  }

  private fun drawBrushCursor(center: Vec3, radius: Float, rgba: FloatArray) {
    val segs = 28
    val pos = FloatArray(segs * 6)
    val col = FloatArray(segs * 8)
    for (i in 0 until segs) {
      val a0 = (i.toFloat() / segs) * 2f * PI.toFloat()
      val a1 = ((i + 1).toFloat() / segs) * 2f * PI.toFloat()
      val b6 = i * 6
      pos[b6] = center.x + cos(a0) * radius; pos[b6 + 1] = center.y; pos[b6 + 2] = center.z + sin(a0) * radius
      pos[b6 + 3] = center.x + cos(a1) * radius; pos[b6 + 4] = center.y; pos[b6 + 5] = center.z + sin(a1) * radius
      val b8 = i * 8
      col[b8] = rgba[0]; col[b8 + 1] = rgba[1]; col[b8 + 2] = rgba[2]; col[b8 + 3] = rgba[3]
      col[b8 + 4] = rgba[0]; col[b8 + 5] = rgba[1]; col[b8 + 6] = rgba[2]; col[b8 + 7] = rgba[3]
    }
    GLES20.glUseProgram(lineProgram)
    GLES20.glUniformMatrix4fv(lMvpLoc, 1, false, viewProjMat, 0)
    GLES20.glUniform1f(lAlphaLoc, 1f)
    GLES20.glUniform1f(lPointSizeLoc, 1f)
    GLES20.glLineWidth(2.6f)
    GLES20.glDisable(GLES20.GL_DEPTH_TEST)
    GLES20.glEnableVertexAttribArray(lPosLoc)
    GLES20.glEnableVertexAttribArray(lColorLoc)
    GLES20.glVertexAttribPointer(lPosLoc, 3, GLES20.GL_FLOAT, false, 0, writeLinePosStaging(pos))
    GLES20.glVertexAttribPointer(lColorLoc, 4, GLES20.GL_FLOAT, false, 0, writeLineColStaging(col))
    GLES20.glDrawArrays(GLES20.GL_LINES, 0, segs * 2)
    GLES20.glDisableVertexAttribArray(lPosLoc)
    GLES20.glDisableVertexAttribArray(lColorLoc)
    GLES20.glEnable(GLES20.GL_DEPTH_TEST)
  }

  private fun ensureShadowFbo(size: Int): Boolean {
    if (shadowFbo != 0 && allocatedShadowSize == size) return true
    releaseShadowFbo()

    val fboArr = IntArray(1)
    GLES20.glGenFramebuffers(1, fboArr, 0)
    val texArr = IntArray(1)
    GLES20.glGenTextures(1, texArr, 0)
    val rbArr = IntArray(1)
    GLES20.glGenRenderbuffers(1, rbArr, 0)

    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texArr[0])
    GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, size, size, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

    GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, rbArr[0])
    GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, size, size)

    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboArr[0])
    GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, texArr[0], 0)
    GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, rbArr[0])

    val status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)
    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)

    if (status == GLES20.GL_FRAMEBUFFER_COMPLETE) {
      shadowFbo = fboArr[0]
      shadowColorTex = texArr[0]
      shadowDepthRb = rbArr[0]
      allocatedShadowSize = size
      return true
    } else {
      GLES20.glDeleteFramebuffers(1, fboArr, 0)
      GLES20.glDeleteTextures(1, texArr, 0)
      GLES20.glDeleteRenderbuffers(1, rbArr, 0)
      return false
    }
  }

  private fun releaseShadowFbo() {
    if (shadowFbo != 0) {
      GLES20.glDeleteFramebuffers(1, intArrayOf(shadowFbo), 0)
      shadowFbo = 0
    }
    if (shadowColorTex != 0) {
      GLES20.glDeleteTextures(1, intArrayOf(shadowColorTex), 0)
      shadowColorTex = 0
    }
    if (shadowDepthRb != 0) {
      GLES20.glDeleteRenderbuffers(1, intArrayOf(shadowDepthRb), 0)
      shadowDepthRb = 0
    }
    allocatedShadowSize = 0
  }

  private fun createWhiteShadowFallbackTex(): Int {
    val ids = IntArray(1)
    GLES20.glGenTextures(1, ids, 0)
    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
    val white = ByteBuffer.allocateDirect(4).apply { put(byteArrayOf(-1, -1, -1, -1)); position(0) }
    GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, 1, 1, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, white)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
    return ids[0]
  }

  fun releaseResources() {
    releaseShadowFbo()
    if (shadowFallbackTex != 0) {
      GLES20.glDeleteTextures(1, intArrayOf(shadowFallbackTex), 0)
      shadowFallbackTex = 0
    }
    val texIds = textureCache.values.map { it.glId }.toIntArray()
    if (texIds.isNotEmpty()) GLES20.glDeleteTextures(texIds.size, texIds, 0)
    textureCache.clear()
    meshCache.clear()
    synchronized(edgeCache) { edgeCache.clear() }
    val programs = intArrayOf(backdropProgram, shadowProgram, meshProgram, lineProgram, particleProgram)
    for (p in programs) {
      if (p != 0) GLES20.glDeleteProgram(p)
    }
    backdropProgram = 0
    shadowProgram = 0
    meshProgram = 0
    lineProgram = 0
    particleProgram = 0
    gizmoRenderer.release()
    programsReady = false
    posStagingBuf = null
    normStagingBuf = null
    colStagingBuf = null
    sizeStagingBuf = null
    linePosStagingBuf = null
    lineColStagingBuf = null
  }

  private fun drawSubObjectOverlay(prim: MeshPrimitive, world: FloatArray) {
    Matrix.multiplyMM(mvpMat, 0, viewProjMat, 0, world, 0)
    GLES20.glUseProgram(lineProgram)
    GLES20.glUniformMatrix4fv(lMvpLoc, 1, false, mvpMat, 0)
    GLES20.glUniform1f(lAlphaLoc, 1.0f)
    GLES20.glEnable(GLES20.GL_BLEND)
    GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    GLES20.glEnableVertexAttribArray(lPosLoc)
    GLES20.glEnableVertexAttribArray(lColorLoc)

    when (selectionMode) {
      SelectionMode.VERTEX -> {
        val count = minOf(prim.vertexCount, prim.positions.size / 3)
        if (count > 0) {
          GLES20.glDisable(GLES20.GL_DEPTH_TEST)
          GLES20.glUniform1f(lPointSizeLoc, 15f)
          val neededCol = count * 4
          if (overlayColScratch.size < neededCol) overlayColScratch = FloatArray(neededCol)
          val cols = overlayColScratch
          for (i in 0 until count) {
            val sel = i in selectedVertices
            val c4 = i * 4
            cols[c4] = if (sel) 1.0f else 0.72f
            cols[c4 + 1] = if (sel) 0.56f else 0.85f
            cols[c4 + 2] = if (sel) 0.14f else 1.0f
            cols[c4 + 3] = if (sel) 1.0f else 0.78f
          }
          GLES20.glVertexAttribPointer(lPosLoc, 3, GLES20.GL_FLOAT, false, 0, writeLinePosStagingSlice(prim.positions, count * 3))
          GLES20.glVertexAttribPointer(lColorLoc, 4, GLES20.GL_FLOAT, false, 0, writeLineColStagingSlice(cols, neededCol))
          GLES20.glDrawArrays(GLES20.GL_POINTS, 0, count)
          GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        }
      }

      SelectionMode.EDGE -> {
        val edges = getCachedEdges(prim)
        if (edges.isNotEmpty()) {
          GLES20.glDisable(GLES20.GL_DEPTH_TEST)
          val needPos = edges.size * 6
          val needCol = edges.size * 8
          if (overlayPosScratch.size < needPos) overlayPosScratch = FloatArray(needPos)
          if (overlayColScratch.size < needCol) overlayColScratch = FloatArray(needCol)
          val posArr = overlayPosScratch
          val colArr = overlayColScratch
          var pCur = 0
          var cCur = 0
          val positions = prim.positions
          val selEdges = selectedEdges
          for (e in edges) {
            val a = e.a * 3
            val b = e.b * 3
            if (e.a < 0 || e.b < 0 || a + 2 >= positions.size || b + 2 >= positions.size) continue
            val x0 = positions[a]; val y0 = positions[a + 1]; val z0 = positions[a + 2]
            val x1 = positions[b]; val y1 = positions[b + 1]; val z1 = positions[b + 2]
            if (!x0.isFinite() || !y0.isFinite() || !z0.isFinite() ||
              !x1.isFinite() || !y1.isFinite() || !z1.isFinite()
            ) continue
            posArr[pCur++] = x0; posArr[pCur++] = y0; posArr[pCur++] = z0
            posArr[pCur++] = x1; posArr[pCur++] = y1; posArr[pCur++] = z1
            val sel = e in selEdges
            val r = if (sel) 1.0f else 0.55f
            val g = if (sel) 0.56f else 0.72f
            val bl = if (sel) 0.12f else 0.95f
            val al = if (sel) 1.0f else 0.35f
            colArr[cCur++] = r; colArr[cCur++] = g; colArr[cCur++] = bl; colArr[cCur++] = al
            colArr[cCur++] = r; colArr[cCur++] = g; colArr[cCur++] = bl; colArr[cCur++] = al
          }
          val vertCount = pCur / 3
          if (vertCount > 0) {
            GLES20.glLineWidth(4.5f)
            GLES20.glVertexAttribPointer(lPosLoc, 3, GLES20.GL_FLOAT, false, 0, writeLinePosStagingSlice(posArr, pCur))
            GLES20.glVertexAttribPointer(lColorLoc, 4, GLES20.GL_FLOAT, false, 0, writeLineColStagingSlice(colArr, cCur))
            GLES20.glDrawArrays(GLES20.GL_LINES, 0, vertCount)
          }
          GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        }
      }

      SelectionMode.FACE -> {
        val selFaces = selectedFaces
        if (selFaces.isNotEmpty()) {
          val maxVerts = selFaces.size * 3
          val needPos = maxVerts * 3
          val needCol = maxVerts * 4
          if (overlayPosScratch.size < needPos) overlayPosScratch = FloatArray(needPos)
          if (overlayColScratch.size < needCol) overlayColScratch = FloatArray(needCol)
          val posArr = overlayPosScratch
          val colArr = overlayColScratch
          var pCur = 0
          var cCur = 0
          val positions = prim.positions
          val indices = prim.indices
          for (f in selFaces) {
            val base = f * 3
            if (f < 0 || base + 2 >= indices.size) continue
            val r0 = indices[base]; val r1 = indices[base + 1]; val r2 = indices[base + 2]
            val v0 = r0 * 3; val v1 = r1 * 3; val v2 = r2 * 3
            if (r0 < 0 || r1 < 0 || r2 < 0 ||
              v0 + 2 >= positions.size || v1 + 2 >= positions.size || v2 + 2 >= positions.size
            ) continue
            posArr[pCur++] = positions[v0]; posArr[pCur++] = positions[v0 + 1]; posArr[pCur++] = positions[v0 + 2]
            posArr[pCur++] = positions[v1]; posArr[pCur++] = positions[v1 + 1]; posArr[pCur++] = positions[v1 + 2]
            posArr[pCur++] = positions[v2]; posArr[pCur++] = positions[v2 + 1]; posArr[pCur++] = positions[v2 + 2]
            repeat(3) {
              colArr[cCur++] = 1.0f; colArr[cCur++] = 0.52f; colArr[cCur++] = 0.16f; colArr[cCur++] = 0.45f
            }
          }
          val vertCount = pCur / 3
          if (vertCount > 0) {
            GLES20.glDisable(GLES20.GL_CULL_FACE)
            GLES20.glDepthFunc(GLES20.GL_LEQUAL)
            GLES20.glVertexAttribPointer(lPosLoc, 3, GLES20.GL_FLOAT, false, 0, writeLinePosStagingSlice(posArr, pCur))
            GLES20.glVertexAttribPointer(lColorLoc, 4, GLES20.GL_FLOAT, false, 0, writeLineColStagingSlice(colArr, cCur))
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertCount)
            GLES20.glDepthFunc(GLES20.GL_LESS)
            GLES20.glEnable(GLES20.GL_CULL_FACE)
          }
        }
      }

      SelectionMode.OBJECT -> Unit
    }

    GLES20.glDisableVertexAttribArray(lPosLoc)
    GLES20.glDisableVertexAttribArray(lColorLoc)
    GLES20.glDisable(GLES20.GL_BLEND)
  }

  private fun drawBonesOverlay(scene: SceneData, worldMatrices: MutableMap<String, FloatArray>, selectedIds: Set<String>) {
    val bones = scene.objects.filter { it.type == ObjectType.BONE && scene.isEffectivelyVisible(it.id) }
    if (bones.isEmpty()) return
    val linePos = FloatArray(bones.size * 6)
    val lineCol = FloatArray(bones.size * 8)
    val ptPos = FloatArray(bones.size * 3)
    val ptCol = FloatArray(bones.size * 4)
    var lp = 0
    var lc = 0
    var pp = 0
    var pc = 0

    for (bone in bones) {
      val bPos = Mat4.decomposeTranslation(scene.worldMatrix(bone.id, worldMatrices))
      val isSel = bone.id in selectedIds
      ptPos[pp++] = bPos.x; ptPos[pp++] = bPos.y; ptPos[pp++] = bPos.z
      if (isSel) {
        ptCol[pc++] = 1.0f; ptCol[pc++] = 0.56f; ptCol[pc++] = 0.14f; ptCol[pc++] = 1.0f
      } else {
        ptCol[pc++] = 0.32f; ptCol[pc++] = 0.84f; ptCol[pc++] = 0.96f; ptCol[pc++] = 0.95f
      }

      val parent = scene.findObject(bone.parentId)
      if (parent != null && parent.type == ObjectType.BONE) {
        val pPos = Mat4.decomposeTranslation(scene.worldMatrix(parent.id, worldMatrices))
        linePos[lp++] = pPos.x; linePos[lp++] = pPos.y; linePos[lp++] = pPos.z
        linePos[lp++] = bPos.x; linePos[lp++] = bPos.y; linePos[lp++] = bPos.z
        val r = if (isSel) 1.0f else 0.25f
        val g = if (isSel) 0.65f else 0.85f
        val b = if (isSel) 0.20f else 0.96f
        lineCol[lc++] = r; lineCol[lc++] = g; lineCol[lc++] = b; lineCol[lc++] = 0.9f
        lineCol[lc++] = r; lineCol[lc++] = g; lineCol[lc++] = b; lineCol[lc++] = 0.9f
      }
    }

    GLES20.glUseProgram(lineProgram)
    GLES20.glUniformMatrix4fv(lMvpLoc, 1, false, viewProjMat, 0)
    GLES20.glUniform1f(lAlphaLoc, 1f)
    GLES20.glEnableVertexAttribArray(lPosLoc)
    GLES20.glEnableVertexAttribArray(lColorLoc)

    if (lp > 0) {
      GLES20.glLineWidth(3.5f)
      GLES20.glVertexAttribPointer(lPosLoc, 3, GLES20.GL_FLOAT, false, 0, writeLinePosStagingSlice(linePos, lp))
      GLES20.glVertexAttribPointer(lColorLoc, 4, GLES20.GL_FLOAT, false, 0, writeLineColStagingSlice(lineCol, lc))
      GLES20.glDrawArrays(GLES20.GL_LINES, 0, lp / 3)
    }
    if (pp > 0) {
      GLES20.glUniform1f(lPointSizeLoc, 14f)
      GLES20.glVertexAttribPointer(lPosLoc, 3, GLES20.GL_FLOAT, false, 0, writeLinePosStagingSlice(ptPos, pp))
      GLES20.glVertexAttribPointer(lColorLoc, 4, GLES20.GL_FLOAT, false, 0, writeLineColStagingSlice(ptCol, pc))
      GLES20.glDrawArrays(GLES20.GL_POINTS, 0, pp / 3)
    }

    GLES20.glDisableVertexAttribArray(lPosLoc)
    GLES20.glDisableVertexAttribArray(lColorLoc)
  }

  private fun drawBackdrop(
    skyZenith: FloatArray,
    skyHorizon: FloatArray,
    skyGround: FloatArray,
    sunTint: FloatArray,
    hdriStrength: Float,
    hdriRotRad: Float,
    exposure: Float,
  ) {
    GLES20.glDisable(GLES20.GL_DEPTH_TEST)
    GLES20.glDepthMask(false)
    GLES20.glDisable(GLES20.GL_CULL_FACE)
    GLES20.glUseProgram(backdropProgram)
    GLES20.glUniform3f(bgSkyZenithLoc, skyZenith[0], skyZenith[1], skyZenith[2])
    GLES20.glUniform3f(bgSkyHorizonLoc, skyHorizon[0], skyHorizon[1], skyHorizon[2])
    GLES20.glUniform3f(bgSkyGroundLoc, skyGround[0], skyGround[1], skyGround[2])
    GLES20.glUniform3f(bgSunTintLoc, sunTint[0], sunTint[1], sunTint[2])
    GLES20.glUniform1f(bgHdriStrengthLoc, hdriStrength)
    GLES20.glUniform1f(bgHdriRotLoc, hdriRotRad)
    GLES20.glUniform1f(bgExposureLoc, exposure)
    backdropBuf.position(0)
    GLES20.glEnableVertexAttribArray(bgPosLoc)
    GLES20.glVertexAttribPointer(bgPosLoc, 2, GLES20.GL_FLOAT, false, 0, backdropBuf)
    GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    GLES20.glDisableVertexAttribArray(bgPosLoc)
    GLES20.glDepthMask(true)
    GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    GLES20.glEnable(GLES20.GL_CULL_FACE)
  }

  private fun drawGridAndAxes(showGrid: Boolean, showAxes: Boolean) {
    GLES20.glUseProgram(lineProgram)
    GLES20.glUniformMatrix4fv(lMvpLoc, 1, false, viewProjMat, 0)
    GLES20.glUniform1f(lPointSizeLoc, 1f)
    GLES20.glEnable(GLES20.GL_BLEND)
    GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    GLES20.glEnableVertexAttribArray(lPosLoc)
    GLES20.glEnableVertexAttribArray(lColorLoc)

    if (showGrid) {
      GLES20.glLineWidth(1.5f)
      GLES20.glUniform1f(lAlphaLoc, 1f)
      gridPosBuf.position(0); gridColBuf.position(0)
      GLES20.glVertexAttribPointer(lPosLoc, 3, GLES20.GL_FLOAT, false, 0, gridPosBuf)
      GLES20.glVertexAttribPointer(lColorLoc, 4, GLES20.GL_FLOAT, false, 0, gridColBuf)
      GLES20.glDrawArrays(GLES20.GL_LINES, 0, gridVertCount)
    }
    if (showAxes) {
      GLES20.glLineWidth(3.2f)
      GLES20.glUniform1f(lAlphaLoc, 1f)
      axisPosBuf.position(0); axisColBuf.position(0)
      GLES20.glVertexAttribPointer(lPosLoc, 3, GLES20.GL_FLOAT, false, 0, axisPosBuf)
      GLES20.glVertexAttribPointer(lColorLoc, 4, GLES20.GL_FLOAT, false, 0, axisColBuf)
      GLES20.glDrawArrays(GLES20.GL_LINES, 0, axisVertCount)
    }

    GLES20.glDisableVertexAttribArray(lPosLoc)
    GLES20.glDisableVertexAttribArray(lColorLoc)
    GLES20.glDisable(GLES20.GL_BLEND)
  }

  private fun drawFloorBoundary() {
    val s = 6f
    val pos = floatArrayOf(
      -s, 0.002f, -s, s, 0.002f, -s,
      s, 0.002f, -s, s, 0.002f, s,
      s, 0.002f, s, -s, 0.002f, s,
      -s, 0.002f, s, -s, 0.002f, -s,
    )
    val col = FloatArray(8 * 4) { idx ->
      when (idx % 4) { 0 -> 0.42f; 1 -> 0.46f; 2 -> 0.54f; else -> 0.55f }
    }
    drawOverlayLines(pos, col, 8, 1.8f)
  }

  private fun drawCursor3DOverlay(c: Vec3) {
    val r = 0.28f
    val pos = floatArrayOf(
      c.x - r, c.y, c.z, c.x + r, c.y, c.z,
      c.x, c.y - r, c.z, c.x, c.y + r, c.z,
      c.x, c.y, c.z - r, c.x, c.y, c.z + r,
    )
    val col = floatArrayOf(
      1f, 0.26f, 0.26f, 0.95f, 1f, 0.26f, 0.26f, 0.95f,
      1f, 1f, 1f, 0.95f, 1f, 1f, 1f, 0.95f,
      0.26f, 0.65f, 1f, 0.95f, 0.26f, 0.65f, 1f, 0.95f,
    )
    drawOverlayLines(pos, col, 6, 2.2f)
  }

  private fun drawObjectOriginOverlay(o: Vec3) {
    val r = 0.14f
    val pos = floatArrayOf(
      o.x - r, o.y, o.z, o.x + r, o.y, o.z,
      o.x, o.y - r, o.z, o.x, o.y + r, o.z,
      o.x, o.y, o.z - r, o.x, o.y, o.z + r,
    )
    val col = FloatArray(6 * 4) { idx ->
      when (idx % 4) { 0 -> 1f; 1 -> 0.62f; 2 -> 0.14f; else -> 1f }
    }
    GLES20.glDisable(GLES20.GL_DEPTH_TEST)
    drawOverlayLines(pos, col, 6, 3.0f)
    GLES20.glEnable(GLES20.GL_DEPTH_TEST)
  }

  private fun drawBoundsOverlay(min: Vec3, max: Vec3) {
    val x0 = min.x; val y0 = min.y; val z0 = min.z
    val x1 = max.x; val y1 = max.y; val z1 = max.z
    val pos = floatArrayOf(
      x0, y0, z0, x1, y0, z0, x1, y0, z0, x1, y0, z1, x1, y0, z1, x0, y0, z1, x0, y0, z1, x0, y0, z0,
      x0, y1, z0, x1, y1, z0, x1, y1, z0, x1, y1, z1, x1, y1, z1, x0, y1, z1, x0, y1, z1, x0, y1, z0,
      x0, y0, z0, x0, y1, z0, x1, y0, z0, x1, y1, z0, x1, y0, z1, x1, y1, z1, x0, y0, z1, x0, y1, z1,
    )
    val col = FloatArray(24 * 4) { idx ->
      when (idx % 4) { 0 -> 0.30f; 1 -> 0.85f; 2 -> 1.0f; else -> 0.82f }
    }
    drawOverlayLines(pos, col, 24, 1.8f)
  }

  private fun drawOverlayLines(pos: FloatArray, col: FloatArray, vertCount: Int, width: Float) {
    if (vertCount <= 0) return
    GLES20.glUseProgram(lineProgram)
    GLES20.glUniformMatrix4fv(lMvpLoc, 1, false, viewProjMat, 0)
    GLES20.glUniform1f(lPointSizeLoc, 1f)
    GLES20.glUniform1f(lAlphaLoc, 1f)
    GLES20.glEnable(GLES20.GL_BLEND)
    GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    GLES20.glLineWidth(width)
    val pBuf = writeLinePosStagingSlice(pos, vertCount * 3)
    val cBuf = writeLineColStagingSlice(col, vertCount * 4)
    pBuf.position(0); cBuf.position(0)
    GLES20.glEnableVertexAttribArray(lPosLoc)
    GLES20.glEnableVertexAttribArray(lColorLoc)
    GLES20.glVertexAttribPointer(lPosLoc, 3, GLES20.GL_FLOAT, false, 0, pBuf)
    GLES20.glVertexAttribPointer(lColorLoc, 4, GLES20.GL_FLOAT, false, 0, cBuf)
    GLES20.glDrawArrays(GLES20.GL_LINES, 0, vertCount)
    GLES20.glDisableVertexAttribArray(lPosLoc)
    GLES20.glDisableVertexAttribArray(lColorLoc)
    GLES20.glDisable(GLES20.GL_BLEND)
  }

  private fun drawSceneHelpers(
    scene: SceneData,
    worldMatrices: MutableMap<String, FloatArray>,
    selectedId: String?,
    hiddenActiveCameraId: String?,
    showCameras: Boolean = true,
    showLights: Boolean = true,
  ) {
    GLES20.glUseProgram(lineProgram)
    GLES20.glUniform1f(lPointSizeLoc, 1f)
    GLES20.glEnable(GLES20.GL_BLEND)
    GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    GLES20.glEnableVertexAttribArray(lPosLoc)
    GLES20.glEnableVertexAttribArray(lColorLoc)
    GLES20.glLineWidth(2.4f)

    for (obj in scene.objects) {
      if (!scene.isEffectivelyVisible(obj.id)) continue
      if (obj.type == ObjectType.CAMERA && !showCameras) continue
      if (obj.type == ObjectType.LIGHT && !showLights) continue
      if (obj.type != ObjectType.CAMERA && obj.type != ObjectType.LIGHT) continue
      if (obj.id == hiddenActiveCameraId) continue
      val world = scene.worldMatrix(obj.id, worldMatrices)
      Matrix.multiplyMM(mvpMat, 0, viewProjMat, 0, world, 0)
      GLES20.glUniformMatrix4fv(lMvpLoc, 1, false, mvpMat, 0)
      GLES20.glUniform1f(lAlphaLoc, if (obj.id == selectedId) 1.0f else 0.72f)

      if (obj.type == ObjectType.CAMERA) {
        cameraHelperPosBuf.position(0); cameraHelperColBuf.position(0)
        GLES20.glVertexAttribPointer(lPosLoc, 3, GLES20.GL_FLOAT, false, 0, cameraHelperPosBuf)
        GLES20.glVertexAttribPointer(lColorLoc, 4, GLES20.GL_FLOAT, false, 0, cameraHelperColBuf)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, cameraHelperVertCount)
      } else {
        val (pBuf, cBuf, count) = when (obj.effectiveLight.type) {
          LightType.DIRECTIONAL -> Triple(sunLightHelperPosBuf, sunLightHelperColBuf, sunLightHelperVertCount)
          LightType.SPOT -> Triple(spotLightHelperPosBuf, spotLightHelperColBuf, spotLightHelperVertCount)
          LightType.AREA -> Triple(areaLightHelperPosBuf, areaLightHelperColBuf, areaLightHelperVertCount)
          LightType.POINT -> Triple(pointLightHelperPosBuf, pointLightHelperColBuf, pointLightHelperVertCount)
        }
        pBuf.position(0); cBuf.position(0)
        GLES20.glVertexAttribPointer(lPosLoc, 3, GLES20.GL_FLOAT, false, 0, pBuf)
        GLES20.glVertexAttribPointer(lColorLoc, 4, GLES20.GL_FLOAT, false, 0, cBuf)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, count)
      }
    }

    GLES20.glDisableVertexAttribArray(lPosLoc)
    GLES20.glDisableVertexAttribArray(lColorLoc)
    GLES20.glDisable(GLES20.GL_BLEND)
  }

  private fun getOrUploadMesh(prim: MeshPrimitive): GpuMesh? {
    meshCache[prim.id]?.let { return it }
    val vCount = prim.vertexCount
    val triCount = prim.indices.size / 3
    if (prim.positions.isEmpty() || triCount <= 0 || vCount <= 0) return null
    val expectedPos = vCount * 3
    val posArr = sanitizeFloatArray(prim.positions, expectedPos, 0f)
    val normArr = if (prim.normals.size >= expectedPos) {
      sanitizeFloatArray(prim.normals, expectedPos, 0f)
    } else {
      FloatArray(expectedPos).also { arr ->
        var i = 1
        while (i < arr.size) { arr[i] = 1f; i += 3 }
      }
    }
    val expectedUv = vCount * 2
    val uvArr = if (prim.uvs != null && prim.uvs.size >= expectedUv) {
      sanitizeFloatArray(prim.uvs, expectedUv, 0f)
    } else {
      FloatArray(expectedUv)
    }

    val safeIndexLen = triCount * 3
    val safeIndices = IntArray(safeIndexLen)
    val maxValidVert = vCount - 1
    var maxIndex = 0
    for (i in 0 until safeIndexLen) {
      val v = prim.indices[i].coerceIn(0, maxValidVert)
      safeIndices[i] = v
      if (v > maxIndex) maxIndex = v
    }

    return try {
      val posBuf = floatBuffer(posArr)
      val normBuf = floatBuffer(normArr)
      val uvBuf = floatBuffer(uvArr)

      val (shortBuf, intBuf) = if (maxIndex <= 65535) {
        val s = ShortArray(safeIndices.size) { safeIndices[it].toShort() }
        shortBuffer(s) to null
      } else {
        null to intBuffer(safeIndices)
      }

      val maxWireTris = 4500
      val step = if (triCount > maxWireTris) (triCount / maxWireTris) else 1
      val sampledTris = (triCount + step - 1) / step
      val wireArr = FloatArray(sampledTris * 18)
      var wCur = 0
      var t = 0
      while (t < triCount && wCur + 17 < wireArr.size) {
        val i0 = safeIndices[t * 3] * 3
        val i1 = safeIndices[t * 3 + 1] * 3
        val i2 = safeIndices[t * 3 + 2] * 3
        if (i0 + 2 < posArr.size && i1 + 2 < posArr.size && i2 + 2 < posArr.size) {
          val x0 = posArr[i0]; val y0 = posArr[i0 + 1]; val z0 = posArr[i0 + 2]
          val x1 = posArr[i1]; val y1 = posArr[i1 + 1]; val z1 = posArr[i1 + 2]
          val x2 = posArr[i2]; val y2 = posArr[i2 + 1]; val z2 = posArr[i2 + 2]
          wireArr[wCur++] = x0; wireArr[wCur++] = y0; wireArr[wCur++] = z0
          wireArr[wCur++] = x1; wireArr[wCur++] = y1; wireArr[wCur++] = z1
          wireArr[wCur++] = x1; wireArr[wCur++] = y1; wireArr[wCur++] = z1
          wireArr[wCur++] = x2; wireArr[wCur++] = y2; wireArr[wCur++] = z2
          wireArr[wCur++] = x2; wireArr[wCur++] = y2; wireArr[wCur++] = z2
          wireArr[wCur++] = x0; wireArr[wCur++] = y0; wireArr[wCur++] = z0
        }
        t += step
      }

      val wireBuf = ByteBuffer.allocateDirect(maxOf(wCur, 1) * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
      if (wCur > 0) wireBuf.put(wireArr, 0, wCur)
      wireBuf.position(0)

      val mesh = GpuMesh(
        vertexCount = vCount,
        posBuf = posBuf,
        normBuf = normBuf,
        uvBuf = uvBuf,
        idxBufShort = shortBuf,
        idxBufInt = intBuf,
        indexCount = safeIndices.size,
        wireBuf = wireBuf,
        wireVertCount = wCur / 3,
      )
      meshCache[prim.id] = mesh
      mesh
    } catch (oom: OutOfMemoryError) {
      android.util.Log.e("ViewportRenderer", "OOM uploading mesh ${prim.id} (${vCount}v/${triCount}t)", oom)
      com.example.engine.diagnostics.CrashLogger.recordNonFatal("ViewportRenderer.getOrUploadMesh.OOM", oom)
      null
    } catch (e: Exception) {
      android.util.Log.e("ViewportRenderer", "Failed uploading mesh ${prim.id}", e)
      com.example.engine.diagnostics.CrashLogger.recordNonFatal("ViewportRenderer.getOrUploadMesh", e)
      null
    }
  }

  private fun getOrUploadTexture(id: String, bitmap: Bitmap, version: Int): Int? {
    val existing = textureCache[id]
    if (existing != null && existing.version == version) return existing.glId
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return existing?.glId

    return try {
      val glId = if (existing != null) {
        existing.glId
      } else {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        if (ids[0] == 0) return null
        ids[0]
      }
      GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, glId)
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
      GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
      val maxTex = minOf(maxTextureSize, adaptiveMaxTextureRes).coerceAtLeast(512)
      val uploadBmp = if (bitmap.width > maxTex || bitmap.height > maxTex) {
        val scale = minOf(maxTex.toFloat() / bitmap.width, maxTex.toFloat() / bitmap.height)
        Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
      } else bitmap
      try {
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, uploadBmp, 0)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
      } finally {
        if (uploadBmp !== bitmap) uploadBmp.recycle()
      }
      textureCache[id] = CachedTex(glId, version)
      glId
    } catch (oom: OutOfMemoryError) {
      android.util.Log.e("ViewportRenderer", "OOM uploading texture $id", oom)
      com.example.engine.diagnostics.CrashLogger.recordNonFatal("ViewportRenderer.getOrUploadTexture.OOM", oom)
      null
    } catch (e: Exception) {
      android.util.Log.e("ViewportRenderer", "Failed uploading texture $id", e)
      null
    }
  }

  private fun pruneUnusedCaches(scene: SceneData, forceExact: Boolean = false) {
    val activePrimIds = HashSet<String>(scene.objects.size * 2 + 4)
    for (o in scene.objects) for (p in o.primitives) activePrimIds.add(p.id)
    val slack = if (forceExact) 0 else 2
    if (meshCache.size > activePrimIds.size + slack) {
      meshCache.keys.retainAll(activePrimIds)
    }
    synchronized(edgeCache) {
      if (edgeCache.size > activePrimIds.size + slack) {
        edgeCache.keys.retainAll(activePrimIds)
      }
    }
    val activeTexIds = scene.textures.keys
    val staleTex = textureCache.keys.filter { it !in activeTexIds }
    if (staleTex.isNotEmpty()) {
      val ids = staleTex.mapNotNull { textureCache.remove(it)?.glId }.toIntArray()
      if (ids.isNotEmpty()) GLES20.glDeleteTextures(ids.size, ids, 0)
    }
  }

  private fun performMemoryTrim(scene: SceneData, critical: Boolean) {
    pruneUnusedCaches(scene, forceExact = true)
    synchronized(edgeCache) { edgeCache.clear() }
    overlayPosScratch = FloatArray(0)
    overlayColScratch = FloatArray(0)
    posStagingBuf = null
    normStagingBuf = null
    colStagingBuf = null
    sizeStagingBuf = null
    linePosStagingBuf = null
    lineColStagingBuf = null
    if (critical) {
      releaseShadowFbo()
      frameOpaqueDraws.clear()
      frameBlendDraws.clear()
      frameWorldMatrices.clear()
      frameSelectedSubtree.clear()
    }
  }

  private fun getCachedEdges(prim: MeshPrimitive): List<EdgeKey> {
    synchronized(edgeCache) {
      edgeCache[prim.id]?.let { return it }
    }
    val computed = prim.uniqueEdges()
    synchronized(edgeCache) {
      if (edgeCache.size > 64) edgeCache.clear()
      edgeCache[prim.id] = computed
    }
    return computed
  }

  private fun sanitizeFloatArray(src: FloatArray, count: Int, fallback: Float): FloatArray {
    var hasBad = src.size != count
    if (!hasBad) {
      for (i in 0 until count) {
        if (!src[i].isFinite()) { hasBad = true; break }
      }
    }
    if (!hasBad) return src
    val out = FloatArray(count)
    val copyLen = minOf(src.size, count)
    for (i in 0 until copyLen) {
      val v = src[i]
      out[i] = if (v.isFinite()) v else fallback
    }
    return out
  }

  private fun checkGlError(tag: String) {
    var err = GLES20.glGetError()
    var guard = 0
    while (err != GLES20.GL_NO_ERROR && guard++ < 8) {
      android.util.Log.w("ViewportRenderer", "GL error at $tag: 0x${Integer.toHexString(err)}")
      err = GLES20.glGetError()
    }
  }

  fun animateCameraTo(target: OrbitCameraState) {
    targetCamera = target
    cameraTransitionActive = true
  }

  fun setCameraImmediate(state: OrbitCameraState) {
    currentCamera = state
    targetCamera = state
    cameraTransitionActive = false
    onCameraChanged(state)
  }

  fun screenToRay(screenX: Float, screenY: Float): Ray? =
    Mat4.screenPointToRay(screenX, screenY, viewportWidth.toFloat(), viewportHeight.toFloat(), lastInvViewProj)

  fun hitTestGizmo(screenX: Float, screenY: Float): GizmoAxis = try {
    val selId = selectedObjectId ?: return GizmoAxis.NONE
    if (activeTool == TransformTool.SELECT || selectionMode != SelectionMode.OBJECT) return GizmoAxis.NONE
    val ray = screenToRay(screenX, screenY) ?: return GizmoAxis.NONE
    val scene = sceneData
    if (scene.findObject(selId) == null) return GizmoAxis.NONE
    val pivot = computeSelectionPivot(scene, selId, mutableMapOf())
    gizmoRenderer.hitTest(ray, pivot, currentCamera.eyePosition(), activeTool)
  } catch (t: Throwable) {
    android.util.Log.e("ViewportRenderer", "hitTestGizmo failed", t)
    GizmoAxis.NONE
  }

  fun pickObject(screenX: Float, screenY: Float): String? = try {
    val ray = screenToRay(screenX, screenY) ?: return null
    val scene = sceneData
    val cache = mutableMapOf<String, FloatArray>()
    var bestId: String? = null
    var bestDist = Float.MAX_VALUE

    for (obj in scene.objects) {
      if (!scene.isEffectivelyVisible(obj.id)) continue
      if (obj.type == ObjectType.IMPORTED_ROOT || obj.type == ObjectType.EMPTY) continue
      val localBox = obj.localBounds
      if (!localBox.isValid) continue
      val world = scene.worldMatrix(obj.id, cache)
      val worldBox = localBox.transformed(world)
      val hit = ray.intersectAABB(worldBox)
      if (hit != null && hit.isFinite() && hit < bestDist) {
        bestDist = hit
        bestId = obj.id
      }
    }
    bestId
  } catch (t: Throwable) {
    android.util.Log.e("ViewportRenderer", "pickObject failed", t)
    null
  }

  /** Real screen-space box selection matching projected object centers/bounds inside rect. */
  fun pickObjectsInBox(x0: Float, y0: Float, x1: Float, y1: Float): Set<String> = try {
    val left = minOf(x0, x1); val right = maxOf(x0, x1)
    val top = minOf(y0, y1); val bottom = maxOf(y0, y1)
    val scene = sceneData
    val vp = lastViewProj
    val vw = viewportWidth.toFloat()
    val vh = viewportHeight.toFloat()
    val cache = mutableMapOf<String, FloatArray>()
    val result = linkedSetOf<String>()
    for (obj in scene.objects) {
      if (!scene.isEffectivelyVisible(obj.id)) continue
      if (obj.type == ObjectType.IMPORTED_ROOT || obj.type == ObjectType.EMPTY) continue
      val world = scene.worldMatrix(obj.id, cache)
      val box = obj.localBounds
      val center = if (box.isValid) box.transformed(world).center else Mat4.decomposeTranslation(world)
      val pt = Mat4.projectToScreen(center, vp, vw, vh) ?: continue
      if (pt.first in left..right && pt.second in top..bottom) {
        result.add(obj.id)
      }
    }
    result
  } catch (t: Throwable) {
    android.util.Log.e("ViewportRenderer", "pickObjectsInBox failed", t)
    emptySet()
  }

  /**
   * Real snapping resolver against grid, increment, or actual scene mesh vertices/edges/faces.
   */
  fun snapWorldPoint(rawPos: Vec3, ignoreObjectId: String?): Vec3 {
    val s = settings
    val effectiveMode = if (s.snapMode != SnapMode.OFF) s.snapMode else if (s.snapToGrid) SnapMode.GRID else SnapMode.OFF
    if (effectiveMode == SnapMode.OFF) return rawPos
    return when (effectiveMode) {
      SnapMode.GRID -> {
        val step = 0.5f
        Vec3(kotlin.math.round(rawPos.x / step) * step, kotlin.math.round(rawPos.y / step) * step, kotlin.math.round(rawPos.z / step) * step)
      }
      SnapMode.INCREMENT -> {
        val step = s.snapIncrement.coerceIn(0.05f, 10f)
        Vec3(kotlin.math.round(rawPos.x / step) * step, kotlin.math.round(rawPos.y / step) * step, kotlin.math.round(rawPos.z / step) * step)
      }
      SnapMode.VERTEX, SnapMode.EDGE, SnapMode.FACE -> {
        snapToSceneGeometry(rawPos, ignoreObjectId, effectiveMode) ?: rawPos
      }
      SnapMode.OFF -> rawPos
    }
  }

  private fun snapToSceneGeometry(rawPos: Vec3, ignoreObjectId: String?, mode: SnapMode): Vec3? = try {
    val scene = sceneData
    val cache = mutableMapOf<String, FloatArray>()
    var bestPt: Vec3? = null
    var bestDist = 0.85f
    for (obj in scene.objects) {
      if (obj.id == ignoreObjectId || obj.type != ObjectType.MESH || !scene.isEffectivelyVisible(obj.id)) continue
      val world = scene.worldMatrix(obj.id, cache)
      for (prim in obj.primitives) {
        val vCount = minOf(prim.vertexCount, prim.positions.size / 3)
        if (vCount <= 0) continue
        if (mode == SnapMode.VERTEX) {
          val stride = maxOf(1, vCount / 256)
          var v = 0
          while (v < vCount) {
            val b = v * 3
            val wp = Mat4.transformPoint(world, Vec3(prim.positions[b], prim.positions[b + 1], prim.positions[b + 2]))
            val d = wp.distanceTo(rawPos)
            if (d < bestDist) { bestDist = d; bestPt = wp }
            v += stride
          }
        } else {
          val triCount = prim.indices.size / 3
          val stride = maxOf(1, triCount / 200)
          var t = 0
          while (t < triCount) {
            val b = t * 3
            val i0 = prim.indices[b]; val i1 = prim.indices[b + 1]; val i2 = prim.indices[b + 2]
            if (i0 in 0 until vCount && i1 in 0 until vCount && i2 in 0 until vCount) {
              val p0 = Mat4.transformPoint(world, Vec3(prim.positions[i0 * 3], prim.positions[i0 * 3 + 1], prim.positions[i0 * 3 + 2]))
              val p1 = Mat4.transformPoint(world, Vec3(prim.positions[i1 * 3], prim.positions[i1 * 3 + 1], prim.positions[i1 * 3 + 2]))
              val p2 = Mat4.transformPoint(world, Vec3(prim.positions[i2 * 3], prim.positions[i2 * 3 + 1], prim.positions[i2 * 3 + 2]))
              if (mode == SnapMode.FACE) {
                val center = (p0 + p1 + p2) * (1f / 3f)
                val d = center.distanceTo(rawPos)
                if (d < bestDist) { bestDist = d; bestPt = center }
              } else {
                val e0 = (p0 + p1) * 0.5f
                val e1 = (p1 + p2) * 0.5f
                val e2 = (p2 + p0) * 0.5f
                for (mid in arrayOf(e0, e1, e2)) {
                  val d = mid.distanceTo(rawPos)
                  if (d < bestDist) { bestDist = d; bestPt = mid }
                }
              }
            }
            t += stride
          }
        }
      }
    }
    bestPt
  } catch (t: Throwable) {
    android.util.Log.e("ViewportRenderer", "snapToSceneGeometry failed", t)
    null
  }

  fun pickVertex(screenX: Float, screenY: Float): Int? = try {
    val scene = sceneData
    val vp = lastViewProj
    val vw = viewportWidth.toFloat()
    val vh = viewportHeight.toFloat()
    val sel = scene.findObject(selectedObjectId) ?: return null
    val prim = sel.primitives.firstOrNull() ?: return null
    val world = scene.worldMatrix(sel.id)
    val mvp = Mat4.multiply(vp, world)
    var bestIdx: Int? = null
    var bestDist = 52f
    val maxVert = minOf(prim.vertexCount, prim.positions.size / 3)
    for (v in 0 until maxVert) {
      val b = v * 3
      val px = prim.positions[b]; val py = prim.positions[b + 1]; val pz = prim.positions[b + 2]
      if (!px.isFinite() || !py.isFinite() || !pz.isFinite()) continue
      val pt = Mat4.projectToScreen(Vec3(px, py, pz), mvp, vw, vh) ?: continue
      val d = hypot(pt.first - screenX, pt.second - screenY)
      if (d < bestDist) {
        bestDist = d
        bestIdx = v
      }
    }
    bestIdx
  } catch (t: Throwable) {
    android.util.Log.e("ViewportRenderer", "pickVertex failed", t)
    null
  }

  fun pickEdge(screenX: Float, screenY: Float): EdgeKey? = try {
    val scene = sceneData
    val vp = lastViewProj
    val vw = viewportWidth.toFloat()
    val vh = viewportHeight.toFloat()
    val sel = scene.findObject(selectedObjectId) ?: return null
    val prim = sel.primitives.firstOrNull() ?: return null
    val world = scene.worldMatrix(sel.id)
    val mvp = Mat4.multiply(vp, world)
    val edges = getCachedEdges(prim)
    val positions = prim.positions
    var bestEdge: EdgeKey? = null
    var bestDist = 42f
    for (e in edges) {
      val a = e.a * 3; val b = e.b * 3
      if (e.a < 0 || e.b < 0 || a + 2 >= positions.size || b + 2 >= positions.size) continue
      val p0 = Mat4.projectToScreen(Vec3(positions[a], positions[a + 1], positions[a + 2]), mvp, vw, vh) ?: continue
      val p1 = Mat4.projectToScreen(Vec3(positions[b], positions[b + 1], positions[b + 2]), mvp, vw, vh) ?: continue
      val d = pointToSegDist2D(screenX, screenY, p0.first, p0.second, p1.first, p1.second)
      if (d < bestDist) {
        bestDist = d
        bestEdge = e
      }
    }
    bestEdge
  } catch (t: Throwable) {
    android.util.Log.e("ViewportRenderer", "pickEdge failed", t)
    null
  }

  fun pickFace(screenX: Float, screenY: Float): Int? = try {
    val scene = sceneData
    val sel = scene.findObject(selectedObjectId) ?: return null
    val prim = sel.primitives.firstOrNull() ?: return null
    val ray = screenToRay(screenX, screenY) ?: return null
    val world = scene.worldMatrix(sel.id)
    MeshEditor.pickTriangleFace(ray, prim, world)
  } catch (t: Throwable) {
    android.util.Log.e("ViewportRenderer", "pickFace failed", t)
    null
  }

  data class MeshRayHit(val objectId: String, val worldPoint: Vec3, val localPoint: Vec3, val localNormal: Vec3)

  fun pickSelectedMeshHit(screenX: Float, screenY: Float): MeshRayHit? = try {
    val scene = sceneData
    val sel = scene.findObject(selectedObjectId) ?: return null
    val prim = sel.primitives.firstOrNull() ?: return null
    val ray = screenToRay(screenX, screenY) ?: return null
    val world = scene.worldMatrix(sel.id)
    val invWorld = Mat4.invert(world) ?: return null
    val faceIdx = MeshEditor.pickTriangleFace(ray, prim, world) ?: return null
    if (faceIdx < 0 || faceIdx * 3 + 2 >= prim.indices.size) return null
    val i0 = prim.indices[faceIdx * 3]
    val i1 = prim.indices[faceIdx * 3 + 1]
    val i2 = prim.indices[faceIdx * 3 + 2]
    if (i0 < 0 || i1 < 0 || i2 < 0 || i0 * 3 + 2 >= prim.positions.size || i1 * 3 + 2 >= prim.positions.size || i2 * 3 + 2 >= prim.positions.size) return null
    val p0 = Vec3(prim.positions[i0 * 3], prim.positions[i0 * 3 + 1], prim.positions[i0 * 3 + 2])
    val p1 = Vec3(prim.positions[i1 * 3], prim.positions[i1 * 3 + 1], prim.positions[i1 * 3 + 2])
    val p2 = Vec3(prim.positions[i2 * 3], prim.positions[i2 * 3 + 1], prim.positions[i2 * 3 + 2])
    val localCenter = (p0 + p1 + p2) / 3f
    val localNorm = (p1 - p0).cross(p2 - p0).normalized().let { if (it.lengthSq() < 1e-6f) Vec3.UP else it }
    val worldPt = Mat4.transformPoint(world, localCenter)
    // Intersect ray with plane through worldPt to get exact touch hit point on surface
    val worldNorm = Mat4.transformDirection(world, localNorm).normalized()
    val denom = ray.direction.dot(worldNorm)
    val hitWorld = if (abs(denom) > 1e-4f) {
      val t = (worldPt - ray.origin).dot(worldNorm) / denom
      if (t.isFinite() && t > 0f) ray.origin + ray.direction * t else worldPt
    } else worldPt
    val hitLocal = Mat4.transformPoint(invWorld, hitWorld)
    MeshRayHit(sel.id, hitWorld, hitLocal, localNorm)
  } catch (t: Throwable) {
    android.util.Log.e("ViewportRenderer", "pickSelectedMeshHit failed", t)
    null
  }

  private fun pointToSegDist2D(px: Float, py: Float, x0: Float, y0: Float, x1: Float, y1: Float): Float {
    val dx = x1 - x0; val dy = y1 - y0
    val lenSq = dx * dx + dy * dy
    if (lenSq < 1e-4f) return hypot(px - x0, py - y0)
    val t = (((px - x0) * dx + (py - y0) * dy) / lenSq).coerceIn(0f, 1f)
    return hypot(px - (x0 + t * dx), py - (y0 + t * dy))
  }

  private fun computeSelectionPivot(scene: SceneData, objectId: String, cache: MutableMap<String, FloatArray>): Vec3 =
    Mat4.decomposeTranslation(scene.worldMatrix(objectId, cache))

  private fun buildFloorGridAndAxes() {
    val extent = 14
    val pos = ArrayList<Float>()
    val col = ArrayList<Float>()
    for (i in -extent..extent) {
      if (i == 0) continue
      val isMajor = i % 5 == 0
      val fade = (1f - (abs(i).toFloat() / (extent + 2f))).coerceIn(0.15f, 1f)
      val c = if (isMajor) 0.42f else 0.28f
      val a = (if (isMajor) 0.56f else 0.28f) * fade
      val f = i.toFloat()
      pos.addAll(listOf(f, 0f, -extent.toFloat(), f, 0f, extent.toFloat()))
      col.addAll(listOf(c, c + 0.02f, c + 0.05f, a, c, c + 0.02f, c + 0.05f, a))
      pos.addAll(listOf(-extent.toFloat(), 0f, f, extent.toFloat(), 0f, f))
      col.addAll(listOf(c, c + 0.02f, c + 0.05f, a, c, c + 0.02f, c + 0.05f, a))
    }
    gridPosBuf = floatBuffer(pos.toFloatArray())
    gridColBuf = floatBuffer(col.toFloatArray())
    gridVertCount = pos.size / 3

    val axPos = floatArrayOf(
      -extent.toFloat(), 0.002f, 0f, extent.toFloat(), 0.002f, 0f,
      0f, 0.002f, -extent.toFloat(), 0f, 0.002f, extent.toFloat(),
      0f, 0f, 0f, 0f, 3.2f, 0f,
    )
    val axCol = floatArrayOf(
      0.91f, 0.31f, 0.36f, 0.85f, 0.91f, 0.31f, 0.36f, 0.85f,
      0.29f, 0.56f, 0.96f, 0.85f, 0.29f, 0.56f, 0.96f, 0.85f,
      0.27f, 0.77f, 0.49f, 0.72f, 0.27f, 0.77f, 0.49f, 0.08f,
    )
    axisPosBuf = floatBuffer(axPos)
    axisColBuf = floatBuffer(axCol)
    axisVertCount = 6
  }

  private fun buildHelpers() {
    fun buildWire(block: (seg: (Float, Float, Float, Float, Float, Float, Float, Float, Float, Float) -> Unit) -> Unit): Triple<FloatBuffer, FloatBuffer, Int> {
      val p = ArrayList<Float>()
      val c = ArrayList<Float>()
      block { x0, y0, z0, x1, y1, z1, r, g, b, a ->
        p.addAll(listOf(x0, y0, z0, x1, y1, z1))
        c.addAll(listOf(r, g, b, a, r, g, b, a))
      }
      return Triple(floatBuffer(p.toFloatArray()), floatBuffer(c.toFloatArray()), p.size / 3)
    }

    // Camera frustum helper
    val cam = buildWire { seg ->
      val w = 0.42f; val h = 0.28f; val d = -0.68f
      seg(0f, 0f, 0f, -w, -h, d, 0.88f, 0.90f, 0.95f, 0.9f)
      seg(0f, 0f, 0f,  w, -h, d, 0.88f, 0.90f, 0.95f, 0.9f)
      seg(0f, 0f, 0f,  w,  h, d, 0.88f, 0.90f, 0.95f, 0.9f)
      seg(0f, 0f, 0f, -w,  h, d, 0.88f, 0.90f, 0.95f, 0.9f)
      seg(-w, -h, d,  w, -h, d, 0.88f, 0.90f, 0.95f, 0.9f)
      seg( w, -h, d,  w,  h, d, 0.88f, 0.90f, 0.95f, 0.9f)
      seg( w,  h, d, -w,  h, d, 0.88f, 0.90f, 0.95f, 0.9f)
      seg(-w,  h, d, -w, -h, d, 0.88f, 0.90f, 0.95f, 0.9f)
      seg(-0.18f, h + 0.05f, d, 0.18f, h + 0.05f, d, 0.96f, 0.49f, 0.20f, 1f)
      seg(-0.18f, h + 0.05f, d, 0f, h + 0.24f, d, 0.96f, 0.49f, 0.20f, 1f)
      seg( 0.18f, h + 0.05f, d, 0f, h + 0.24f, d, 0.96f, 0.49f, 0.20f, 1f)
    }
    cameraHelperPosBuf = cam.first; cameraHelperColBuf = cam.second; cameraHelperVertCount = cam.third

    // Point light helper (rings + rays)
    val pt = buildWire { seg ->
      val r = 0.22f
      for (i in 0 until 16) {
        val a0 = (i.toFloat() / 16) * 2f * PI.toFloat()
        val a1 = ((i + 1).toFloat() / 16) * 2f * PI.toFloat()
        seg(cos(a0) * r, 0f, sin(a0) * r, cos(a1) * r, 0f, sin(a1) * r, 1f, 0.84f, 0.36f, 0.95f)
        seg(cos(a0) * r, sin(a0) * r, 0f, cos(a1) * r, sin(a1) * r, 0f, 1f, 0.84f, 0.36f, 0.65f)
      }
      arrayOf(Vec3(1f, 0f, 0f), Vec3(-1f, 0f, 0f), Vec3(0f, 1f, 0f), Vec3(0f, -1f, 0f), Vec3(0f, 0f, 1f), Vec3(0f, 0f, -1f)).forEach { d ->
        seg(d.x * 0.28f, d.y * 0.28f, d.z * 0.28f, d.x * 0.50f, d.y * 0.50f, d.z * 0.50f, 1f, 0.84f, 0.36f, 0.85f)
      }
    }
    pointLightHelperPosBuf = pt.first; pointLightHelperColBuf = pt.second; pointLightHelperVertCount = pt.third

    // Directional / Sun light helper (disc + parallel direction rays)
    val sun = buildWire { seg ->
      val r = 0.25f
      for (i in 0 until 16) {
        val a0 = (i.toFloat() / 16) * 2f * PI.toFloat()
        val a1 = ((i + 1).toFloat() / 16) * 2f * PI.toFloat()
        seg(cos(a0) * r, sin(a0) * r, 0f, cos(a1) * r, sin(a1) * r, 0f, 1f, 0.88f, 0.38f, 0.95f)
      }
      listOf(0f to 0f, 0.16f to 0.16f, -0.16f to 0.16f, 0.16f to -0.16f, -0.16f to -0.16f).forEach { (ox, oy) ->
        seg(ox, oy, 0f, ox, oy, -0.95f, 1f, 0.78f, 0.28f, 0.85f)
      }
    }
    sunLightHelperPosBuf = sun.first; sunLightHelperColBuf = sun.second; sunLightHelperVertCount = sun.third

    // Spot light helper (cone)
    val spot = buildWire { seg ->
      val r = 0.42f; val z = -0.85f
      for (i in 0 until 16) {
        val a0 = (i.toFloat() / 16) * 2f * PI.toFloat()
        val a1 = ((i + 1).toFloat() / 16) * 2f * PI.toFloat()
        seg(cos(a0) * r, sin(a0) * r, z, cos(a1) * r, sin(a1) * r, z, 1f, 0.84f, 0.36f, 0.92f)
        if (i % 4 == 0) seg(0f, 0f, 0f, cos(a0) * r, sin(a0) * r, z, 1f, 0.84f, 0.36f, 0.78f)
      }
    }
    spotLightHelperPosBuf = spot.first; spotLightHelperColBuf = spot.second; spotLightHelperVertCount = spot.third

    // Area light helper (softbox rectangle + aim line)
    val area = buildWire { seg ->
      val w = 0.45f; val h = 0.32f
      seg(-w, -h, 0f, w, -h, 0f, 0.98f, 0.88f, 0.56f, 0.95f)
      seg(w, -h, 0f, w, h, 0f, 0.98f, 0.88f, 0.56f, 0.95f)
      seg(w, h, 0f, -w, h, 0f, 0.98f, 0.88f, 0.56f, 0.95f)
      seg(-w, h, 0f, -w, -h, 0f, 0.98f, 0.88f, 0.56f, 0.95f)
      seg(-w, -h, 0f, w, h, 0f, 0.98f, 0.88f, 0.56f, 0.45f)
      seg(w, -h, 0f, -w, h, 0f, 0.98f, 0.88f, 0.56f, 0.45f)
      seg(0f, 0f, 0f, 0f, 0f, -0.75f, 1f, 0.75f, 0.25f, 0.9f)
    }
    areaLightHelperPosBuf = area.first; areaLightHelperColBuf = area.second; areaLightHelperVertCount = area.third
  }

  private fun computeNormalMatrix(model: FloatArray, out: FloatArray) {
    val inv = invNormalTmp
    if (Matrix.invertM(inv, 0, model, 0)) {
      out[0] = inv[0]; out[1] = inv[4]; out[2] = inv[8]
      out[3] = inv[1]; out[4] = inv[5]; out[5] = inv[9]
      out[6] = inv[2]; out[7] = inv[6]; out[8] = inv[10]
    } else {
      out[0] = model[0]; out[1] = model[1]; out[2] = model[2]
      out[3] = model[4]; out[4] = model[5]; out[5] = model[6]
      out[6] = model[8]; out[7] = model[9]; out[8] = model[10]
    }
  }

  private fun lerpAngle(a: Float, b: Float, t: Float): Float = a + angleDiff(a, b) * t
  private fun angleDiff(a: Float, b: Float): Float {
    var d = (b - a) % 360f
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    return d
  }

  private fun fillReusable(current: FloatBuffer?, arr: FloatArray, length: Int = arr.size): FloatBuffer {
    val safeLen = length.coerceIn(0, arr.size)
    val buf = if (current == null || current.capacity() < safeLen) {
      val doubled = if (current == null) 256 else minOf(current.capacity() * 2, 1_500_000)
      val grow = maxOf(safeLen, doubled)
      if (grow > 3_000_000) {
        throw OutOfMemoryError("Staging buffer request too large: $grow floats")
      }
      ByteBuffer.allocateDirect(grow * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    } else {
      current
    }
    buf.clear()
    if (safeLen > 0) buf.put(arr, 0, safeLen)
    buf.position(0)
    return buf
  }

  private fun writePosStaging(arr: FloatArray, length: Int = arr.size): FloatBuffer =
    fillReusable(posStagingBuf, arr, length).also { posStagingBuf = it }
  private fun writeNormStaging(arr: FloatArray, length: Int = arr.size): FloatBuffer =
    fillReusable(normStagingBuf, arr, length).also { normStagingBuf = it }
  private fun writeColStaging(arr: FloatArray): FloatBuffer = fillReusable(colStagingBuf, arr).also { colStagingBuf = it }
  private fun writeSizeStaging(arr: FloatArray): FloatBuffer = fillReusable(sizeStagingBuf, arr).also { sizeStagingBuf = it }
  private fun writeLinePosStaging(arr: FloatArray): FloatBuffer = fillReusable(linePosStagingBuf, arr).also { linePosStagingBuf = it }
  private fun writeLineColStaging(arr: FloatArray): FloatBuffer = fillReusable(lineColStagingBuf, arr).also { lineColStagingBuf = it }
  private fun writeLinePosStagingSlice(arr: FloatArray, length: Int): FloatBuffer = fillReusable(linePosStagingBuf, arr, length).also { linePosStagingBuf = it }
  private fun writeLineColStagingSlice(arr: FloatArray, length: Int): FloatBuffer = fillReusable(lineColStagingBuf, arr, length).also { lineColStagingBuf = it }

  private fun floatBuffer(arr: FloatArray): FloatBuffer =
    ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(arr); position(0) }

  private fun shortBuffer(arr: ShortArray): ShortBuffer =
    ByteBuffer.allocateDirect(arr.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().apply { put(arr); position(0) }

  private fun intBuffer(arr: IntArray): IntBuffer =
    ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer().apply { put(arr); position(0) }
}
