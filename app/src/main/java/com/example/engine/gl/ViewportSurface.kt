package com.example.engine.gl

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLSurfaceView
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.engine.math.Vec3
import com.example.engine.scene.EdgeKey
import com.example.engine.scene.GizmoAxis
import com.example.engine.scene.OrbitCameraState
import com.example.engine.scene.SceneData
import com.example.engine.scene.SelectionMode
import com.example.engine.scene.Transform
import com.example.engine.scene.TransformTool
import com.example.engine.scene.ViewportSettings
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.egl.EGLSurface
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * TextureView-backed OpenGL ES 2.0 viewport host.
 * Using TextureView instead of GLSurfaceView avoids Android SurfaceSyncGroup
 * 1000ms timeouts and eliminates SurfaceView z-order artifacts under Compose overlays.
 */
class StudioTextureView(
  context: Context,
  private val renderer: ViewportRenderer,
  private val onSelectObject: (String?) -> Unit,
  private val onTapVertex: (Int) -> Unit,
  private val onTapEdge: (EdgeKey) -> Unit,
  private val onTapFace: (Int) -> Unit,
  private val onFrameObject: (String) -> Unit,
  private val onTransformBegin: () -> Unit,
  private val onTransformUpdate: (String, Transform) -> Unit,
  private val onTransformEnd: () -> Unit,
  private val onGizmoAxisChanged: (GizmoAxis) -> Unit,
  private val onCameraInteraction: (OrbitCameraState) -> Unit,
  private val onSculptStrokeBegin: () -> Unit,
  private val onSculptStrokeMove: (objectId: String, localHit: Vec3, localDelta: Vec3, localNormal: Vec3) -> Unit,
  private val onSculptStrokeEnd: () -> Unit,
  private val onWeightPaintStroke: (objectId: String, localHit: Vec3) -> Unit,
  private val onBoxSelectRectChanged: (FloatArray?) -> Unit = {},
  private val onBoxSelectCommit: (Set<String>) -> Unit = {},
  private val onRightClickContextMenu: (Float, Float) -> Unit = { _, _ -> },
  private val onCtrlSelectToggle: (String?) -> Unit = { _ -> },
) : TextureView(context), TextureView.SurfaceTextureListener {

  @Volatile var boxSelectEnabled: Boolean = false

  private var renderThread: EglRenderThread? = null
  @Volatile private var isPaused = false

  private var mode = InteractionMode.NONE
  private var downX = 0f
  private var downY = 0f
  private var lastX = 0f
  private var lastY = 0f
  private var totalDragDist = 0f
  private var lastTapTime = 0L
  private var lastTapX = 0f
  private var lastTapY = 0f

  // Multi-touch tracking
  private var prevSpan = 0f
  private var prevMidX = 0f
  private var prevMidY = 0f

  // Gizmo / Sculpt drag state
  private var draggingAxis = GizmoAxis.NONE
  private var dragObjectId: String? = null
  private var dragInitialTransform: Transform? = null
  private var lastSculptLocalHit: Vec3? = null
  private var lastSculptNormal: Vec3 = Vec3.UP

  private enum class InteractionMode {
    NONE,
    ORBIT,
    PAN_ZOOM,
    GIZMO_DRAG,
    SCULPT_STROKE,
    WEIGHT_PAINT,
    MOUSE_PAN,
    BOX_SELECT,
  }

  init {
    isOpaque = true
    surfaceTextureListener = this
  }

  override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
    stopRenderThread()
    renderThread = EglRenderThread(surface, width, height, renderer).also {
      it.setPaused(isPaused)
      it.start()
    }
  }

  override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
    renderThread?.onResize(width, height)
  }

  override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
    stopRenderThread()
    return true
  }

  override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

  fun onHostResume() {
    isPaused = false
    renderThread?.setPaused(false)
  }

  fun onHostPause() {
    isPaused = true
    renderThread?.setPaused(true)
  }

  private fun stopRenderThread() {
    val thread = renderThread ?: return
    renderThread = null
    thread.requestExitAndWait()
  }

  @SuppressLint("ClickableViewAccessibility")
  override fun onTouchEvent(event: MotionEvent): Boolean {
    return try {
      handleTouchEventInternal(event)
    } catch (t: Throwable) {
      Log.e("StudioTextureView", "Touch handling error", t)
      com.example.engine.diagnostics.CrashLogger.recordNonFatal("StudioTextureView.onTouchEvent", t)
      mode = InteractionMode.NONE
      draggingAxis = GizmoAxis.NONE
      dragObjectId = null
      dragInitialTransform = null
      false
    }
  }

  override fun onGenericMotionEvent(event: MotionEvent): Boolean {
    if (event.action == MotionEvent.ACTION_SCROLL && event.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) {
      val vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
      if (vScroll != 0f) {
        val cam = renderer.currentCamera
        val zoomFactor = if (vScroll > 0f) 0.88f else 1.14f
        val nextCam = cam.copy(distance = (cam.distance * zoomFactor).coerceIn(0.6f, 180f))
        renderer.setCameraImmediate(nextCam)
        onCameraInteraction(nextCam)
        return true
      }
    }
    return super.onGenericMotionEvent(event)
  }

  private fun toGlX(viewX: Float): Float {
    val vw = width.coerceAtLeast(1).toFloat()
    return viewX * (renderer.viewportWidth.coerceAtLeast(1).toFloat() / vw)
  }

  private fun toGlY(viewY: Float): Float {
    val vh = height.coerceAtLeast(1).toFloat()
    return viewY * (renderer.viewportHeight.coerceAtLeast(1).toFloat() / vh)
  }

  private fun handleTouchEventInternal(event: MotionEvent): Boolean {
    val isMouse = event.isFromSource(InputDevice.SOURCE_MOUSE)
    val btnState = event.buttonState
    val isShift = (event.metaState and android.view.KeyEvent.META_SHIFT_ON) != 0
    val isCtrl = (event.metaState and android.view.KeyEvent.META_CTRL_ON) != 0

    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        downX = event.x; downY = event.y
        lastX = event.x; lastY = event.y
        totalDragDist = 0f

        val toolType = if (event.pointerCount > 0) event.getToolType(0) else MotionEvent.TOOL_TYPE_UNKNOWN
        val isStylus = toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER
        if (isStylus && (btnState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0) {
          onRightClickContextMenu(event.x, event.y)
          mode = InteractionMode.NONE
          return true
        }
        if (isMouse) {
          if ((btnState and MotionEvent.BUTTON_SECONDARY) != 0) {
            onRightClickContextMenu(event.x, event.y)
            mode = InteractionMode.NONE
            return true
          }
          if ((btnState and MotionEvent.BUTTON_TERTIARY) != 0) {
            mode = if (isShift) InteractionMode.MOUSE_PAN else InteractionMode.ORBIT
            return true
          }
        }

        if (boxSelectEnabled && renderer.selectionMode == SelectionMode.OBJECT) {
          mode = InteractionMode.BOX_SELECT
          onBoxSelectRectChanged(floatArrayOf(downX, downY, downX, downY))
          return true
        }

        if (renderer.sculptModeEnabled) {
          val hit = renderer.pickSelectedMeshHit(toGlX(event.x), toGlY(event.y))
          if (hit != null) {
            mode = InteractionMode.SCULPT_STROKE
            dragObjectId = hit.objectId
            lastSculptLocalHit = hit.localPoint
            lastSculptNormal = hit.localNormal
            renderer.brushPreviewWorldPos = hit.worldPoint
            onSculptStrokeBegin()
            onSculptStrokeMove(hit.objectId, hit.localPoint, Vec3.ZERO, hit.localNormal)
            return true
          }
        }
        if (renderer.weightPaintEnabled) {
          val hit = renderer.pickSelectedMeshHit(toGlX(event.x), toGlY(event.y))
          if (hit != null) {
            mode = InteractionMode.WEIGHT_PAINT
            dragObjectId = hit.objectId
            renderer.brushPreviewWorldPos = hit.worldPoint
            onWeightPaintStroke(hit.objectId, hit.localPoint)
            return true
          }
        }

        val hitAxis = renderer.hitTestGizmo(toGlX(event.x), toGlY(event.y))
        val selId = renderer.selectedObjectId
        val selObj = renderer.sceneData.findObject(selId)

        if (hitAxis != GizmoAxis.NONE && selId != null && selObj != null && !selObj.locked) {
          mode = InteractionMode.GIZMO_DRAG
          draggingAxis = hitAxis
          dragObjectId = selId
          dragInitialTransform = selObj.transform
          renderer.activeGizmoAxis = hitAxis
          onGizmoAxisChanged(hitAxis)
          onTransformBegin()
        } else {
          mode = InteractionMode.ORBIT
        }
        return true
      }

      MotionEvent.ACTION_POINTER_DOWN -> {
        if (event.pointerCount >= 2) {
          if (mode == InteractionMode.GIZMO_DRAG) {
            finishGizmoDrag()
          }
          mode = InteractionMode.PAN_ZOOM
          prevSpan = pointerSpan(event)
          prevMidX = (event.getX(0) + event.getX(1)) * 0.5f
          prevMidY = (event.getY(0) + event.getY(1)) * 0.5f
        }
        return true
      }

      MotionEvent.ACTION_MOVE -> {
        if (event.pointerCount >= 2 && mode == InteractionMode.PAN_ZOOM) {
          val span = pointerSpan(event)
          val midX = (event.getX(0) + event.getX(1)) * 0.5f
          val midY = (event.getY(0) + event.getY(1)) * 0.5f

          val cam = renderer.currentCamera
          val scaleRatio = if (span > 10f && prevSpan > 10f) prevSpan / span else 1f
          val newDist = (cam.distance * scaleRatio).coerceIn(0.6f, 180f)

          val dx = midX - prevMidX
          val dy = midY - prevMidY
          val panFactor = cam.distance * 0.0014f
          val yawRad = Math.toRadians(cam.yawDeg.toDouble())
          val right = Vec3(cos(yawRad).toFloat(), 0f, -sin(yawRad).toFloat())
          val eyeDir = (cam.target - cam.eyePosition()).normalized()
          val up = right.cross(eyeDir).normalized()
          val newTarget = cam.target - right * (dx * panFactor) - up * (dy * panFactor)

          val nextCam = cam.copy(target = newTarget, distance = newDist)
          renderer.setCameraImmediate(nextCam)
          onCameraInteraction(nextCam)

          prevSpan = span
          prevMidX = midX
          prevMidY = midY
          return true
        }

        val dx = event.x - lastX
        val dy = event.y - lastY
        totalDragDist += hypot(dx, dy)

        when (mode) {
          InteractionMode.SCULPT_STROKE -> {
            val hit = renderer.pickSelectedMeshHit(toGlX(event.x), toGlY(event.y))
            if (hit != null) {
              val prev = lastSculptLocalHit ?: hit.localPoint
              val delta = hit.localPoint - prev
              lastSculptLocalHit = hit.localPoint
              lastSculptNormal = hit.localNormal
              renderer.brushPreviewWorldPos = hit.worldPoint
              onSculptStrokeMove(hit.objectId, hit.localPoint, delta, hit.localNormal)
            }
          }
          InteractionMode.WEIGHT_PAINT -> {
            val hit = renderer.pickSelectedMeshHit(toGlX(event.x), toGlY(event.y))
            if (hit != null) {
              renderer.brushPreviewWorldPos = hit.worldPoint
              onWeightPaintStroke(hit.objectId, hit.localPoint)
            }
          }
          InteractionMode.BOX_SELECT -> {
            onBoxSelectRectChanged(floatArrayOf(downX, downY, event.x, event.y))
          }
          InteractionMode.MOUSE_PAN -> {
            val cam = renderer.currentCamera
            val panFactor = cam.distance * 0.0014f
            val yawRad = Math.toRadians(cam.yawDeg.toDouble())
            val right = Vec3(cos(yawRad).toFloat(), 0f, -sin(yawRad).toFloat())
            val eyeDir = (cam.target - cam.eyePosition()).normalized()
            val up = right.cross(eyeDir).normalized()
            val newTarget = cam.target - right * (dx * panFactor) - up * (dy * panFactor)
            val nextCam = cam.copy(target = newTarget)
            renderer.setCameraImmediate(nextCam)
            onCameraInteraction(nextCam)
          }
          InteractionMode.ORBIT -> {
            val cam = renderer.currentCamera
            val nextYaw = cam.yawDeg - dx * 0.34f
            val nextPitch = (cam.pitchDeg + dy * 0.28f).coerceIn(-87f, 87f)
            val nextCam = cam.copy(yawDeg = nextYaw, pitchDeg = nextPitch)
            renderer.setCameraImmediate(nextCam)
            onCameraInteraction(nextCam)
          }
          InteractionMode.GIZMO_DRAG -> {
            applyGizmoDrag(event.x - downX, event.y - downY)
          }
          else -> Unit
        }
        lastX = event.x
        lastY = event.y
        return true
      }

      MotionEvent.ACTION_POINTER_UP -> {
        if (event.pointerCount <= 2) {
          val remainIdx = if (event.actionIndex == 0) 1 else 0
          if (remainIdx < event.pointerCount) {
            lastX = event.getX(remainIdx)
            lastY = event.getY(remainIdx)
          }
          mode = InteractionMode.ORBIT
        }
        return true
      }

      MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
        if (mode == InteractionMode.BOX_SELECT) {
          onBoxSelectRectChanged(null)
          if (event.actionMasked == MotionEvent.ACTION_UP && totalDragDist >= 8f) {
            onBoxSelectCommit(renderer.pickObjectsInBox(toGlX(downX), toGlY(downY), toGlX(event.x), toGlY(event.y)))
          }
        } else if (mode == InteractionMode.SCULPT_STROKE) {
          renderer.brushPreviewWorldPos = null
          lastSculptLocalHit = null
          dragObjectId = null
          onSculptStrokeEnd()
        } else if (mode == InteractionMode.WEIGHT_PAINT) {
          renderer.brushPreviewWorldPos = null
          dragObjectId = null
        } else if (mode == InteractionMode.GIZMO_DRAG) {
          finishGizmoDrag()
        } else if (mode == InteractionMode.ORBIT && totalDragDist < 18f && event.actionMasked == MotionEvent.ACTION_UP) {
          when (renderer.selectionMode) {
            SelectionMode.VERTEX -> {
              renderer.pickVertex(toGlX(event.x), toGlY(event.y))?.let(onTapVertex)
            }
            SelectionMode.EDGE -> {
              renderer.pickEdge(toGlX(event.x), toGlY(event.y))?.let(onTapEdge)
            }
            SelectionMode.FACE -> {
              renderer.pickFace(toGlX(event.x), toGlY(event.y))?.let(onTapFace)
            }
            SelectionMode.OBJECT -> {
              val picked = renderer.pickObject(toGlX(event.x), toGlY(event.y))
              val now = System.currentTimeMillis()
              val isDoubleTap = (now - lastTapTime < 320L) && hypot(event.x - lastTapX, event.y - lastTapY) < 42f
              lastTapTime = now
              lastTapX = event.x
              lastTapY = event.y

              if (isMouse && (isShift || isCtrl) && picked != null) {
                onCtrlSelectToggle(picked)
              } else if (picked != null) {
                onSelectObject(picked)
                if (isDoubleTap) onFrameObject(picked)
              } else {
                onSelectObject(null)
              }
            }
          }
        }
        mode = InteractionMode.NONE
        return true
      }
    }
    return super.onTouchEvent(event)
  }

  private fun applyGizmoDrag(totalDx: Float, totalDy: Float) {
    val objId = dragObjectId ?: return
    val init = dragInitialTransform ?: return
    val cam = renderer.currentCamera
    val yawRad = Math.toRadians(cam.yawDeg.toDouble())
    val screenRight = Vec3(cos(yawRad).toFloat(), 0f, -sin(yawRad).toFloat())
    val eyeToTarget = (cam.target - cam.eyePosition()).normalized()
    val screenUp = screenRight.cross(eyeToTarget).normalized()
    val screenDeltaWorld = (screenRight * totalDx - screenUp * totalDy) * (cam.distance * 0.0021f)
    val snap = renderer.settings.snapToGrid || renderer.settings.snapMode != com.example.engine.scene.SnapMode.OFF
    val isLocal = renderer.settings.transformSpace == com.example.engine.scene.TransformSpace.LOCAL
    val localMat = if (isLocal) init.copy(scale = Vec3.ONE).toMatrix() else null

    val updated = when (renderer.activeTool) {
      TransformTool.MOVE -> {
        val axisX = if (localMat != null) com.example.engine.math.Mat4.transformDirection(localMat, Vec3.RIGHT).normalized() else Vec3.RIGHT
        val axisY = if (localMat != null) com.example.engine.math.Mat4.transformDirection(localMat, Vec3.UP).normalized() else Vec3.UP
        val axisZ = if (localMat != null) com.example.engine.math.Mat4.transformDirection(localMat, Vec3.FORWARD).normalized() else Vec3.FORWARD
        val delta = when (draggingAxis) {
          GizmoAxis.X -> axisX * screenDeltaWorld.dot(axisX)
          GizmoAxis.Y -> axisY * screenDeltaWorld.dot(axisY)
          GizmoAxis.Z -> axisZ * screenDeltaWorld.dot(axisZ)
          else -> screenDeltaWorld
        }
        var pos = init.position + delta
        if (snap) {
          pos = renderer.snapWorldPoint(pos, objId)
        }
        init.copy(position = pos)
      }

      TransformTool.ROTATE -> {
        val degDelta = (totalDx - totalDy) * 0.55f
        val snapped = if (snap) snapVal(degDelta, 15f) else degDelta
        val rot = when (draggingAxis) {
          GizmoAxis.X -> init.rotationDeg + Vec3(snapped, 0f, 0f)
          GizmoAxis.Y -> init.rotationDeg + Vec3(0f, snapped, 0f)
          GizmoAxis.Z -> init.rotationDeg + Vec3(0f, 0f, snapped)
          else -> init.rotationDeg
        }
        init.copy(rotationDeg = rot)
      }

      TransformTool.SCALE -> {
        val factor = (1f + (totalDx - totalDy) * 0.006f).coerceIn(0.05f, 20f)
        val sc = when (draggingAxis) {
          GizmoAxis.X -> Vec3((init.scale.x * factor).coerceIn(0.05f, 50f), init.scale.y, init.scale.z)
          GizmoAxis.Y -> Vec3(init.scale.x, (init.scale.y * factor).coerceIn(0.05f, 50f), init.scale.z)
          GizmoAxis.Z -> Vec3(init.scale.x, init.scale.y, (init.scale.z * factor).coerceIn(0.05f, 50f))
          GizmoAxis.FREE -> Vec3(
            (init.scale.x * factor).coerceIn(0.05f, 50f),
            (init.scale.y * factor).coerceIn(0.05f, 50f),
            (init.scale.z * factor).coerceIn(0.05f, 50f),
          )
          else -> init.scale
        }
        init.copy(scale = sc)
      }

      TransformTool.SELECT -> init
    }
    onTransformUpdate(objId, updated)
  }

  private fun finishGizmoDrag() {
    renderer.activeGizmoAxis = GizmoAxis.NONE
    draggingAxis = GizmoAxis.NONE
    dragObjectId = null
    dragInitialTransform = null
    onGizmoAxisChanged(GizmoAxis.NONE)
    onTransformEnd()
  }

  private fun snapVal(v: Float, step: Float): Float = kotlin.math.round(v / step) * step

  private fun pointerSpan(event: MotionEvent): Float {
    val dx = event.getX(0) - event.getX(1)
    val dy = event.getY(0) - event.getY(1)
    return hypot(abs(dx), abs(dy))
  }

  /**
   * Dedicated background EGL 1.0 / OpenGL ES 2.0 render thread for TextureView.
   * Never blocks the UI thread and safely handles both hardware GPUs and software emulators.
   */
  private class EglRenderThread(
    private val surfaceTexture: SurfaceTexture,
    initialWidth: Int,
    initialHeight: Int,
    private val renderer: GLSurfaceView.Renderer,
  ) : Thread("StudioGLThread") {

    private val lock = Object()
    @Volatile private var shouldExit = false
    @Volatile private var paused = false
    @Volatile private var width = initialWidth.coerceAtLeast(1)
    @Volatile private var height = initialHeight.coerceAtLeast(1)
    @Volatile private var sizeChanged = true

    private var egl: EGL10? = null
    private var eglDisplay: EGLDisplay = EGL10.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL10.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL10.EGL_NO_SURFACE
    private var eglConfig: EGLConfig? = null

    fun onResize(newWidth: Int, newHeight: Int) {
      synchronized(lock) {
        width = newWidth.coerceAtLeast(1)
        height = newHeight.coerceAtLeast(1)
        sizeChanged = true
        lock.notifyAll()
      }
    }

    fun setPaused(pause: Boolean) {
      synchronized(lock) {
        paused = pause
        lock.notifyAll()
      }
    }

    fun requestExitAndWait() {
      synchronized(lock) {
        shouldExit = true
        lock.notifyAll()
      }
      try {
        join(1500L)
        if (isAlive) {
          Log.w("StudioTextureView", "GL render thread did not exit within 1500ms")
        }
      } catch (_: InterruptedException) {
        interrupt()
      }
    }

    override fun run() {
      if (!initEgl()) {
        Log.e("StudioTextureView", "EGL initialization failed")
        return
      }
      try {
        val gl = eglContext.gl as? GL10
        renderer.onSurfaceCreated(gl, eglConfig)

        var appliedScale = -1f
        var rawSurfaceW = width
        var rawSurfaceH = height
        while (!shouldExit) {
          synchronized(lock) {
            while (paused && !shouldExit) {
              try {
                lock.wait(100L)
              } catch (_: InterruptedException) {
                if (shouldExit) return
              }
            }
          }
          if (shouldExit) break

          val frameStart = System.nanoTime()
          val desiredScale = (renderer as? ViewportRenderer)?.adaptiveRenderScale?.coerceIn(0.55f, 1.0f) ?: 1.0f
          if (sizeChanged || abs(desiredScale - appliedScale) > 0.03f) {
            val w: Int
            val h: Int
            synchronized(lock) {
              if (sizeChanged) {
                rawSurfaceW = width
                rawSurfaceH = height
                sizeChanged = false
              }
              w = rawSurfaceW
              h = rawSurfaceH
            }
            appliedScale = desiredScale
            val scaledW = (w * desiredScale).toInt().coerceAtLeast(1)
            val scaledH = (h * desiredScale).toInt().coerceAtLeast(1)
            runCatching { surfaceTexture.setDefaultBufferSize(scaledW, scaledH) }
            renderer.onSurfaceChanged(gl, scaledW, scaledH)
          }

          renderer.onDrawFrame(gl)
          val swapped = egl?.eglSwapBuffers(eglDisplay, eglSurface) ?: false
          if (!swapped) {
            val err = egl?.eglGetError() ?: 0
            if (err == 0x300E /* EGL_CONTEXT_LOST */ || err == 0x300D /* EGL_BAD_SURFACE */) {
              Log.w("StudioTextureView", "EGL surface/context lost (0x${Integer.toHexString(err)}), stopping render loop")
              break
            }
          }

          val targetFrameNs = (renderer as? ViewportRenderer)?.adaptiveTargetFrameNs?.coerceIn(8_000_000L, 66_000_000L) ?: 16_666_666L
          val elapsed = System.nanoTime() - frameStart
          val remainingMs = (targetFrameNs - elapsed) / 1_000_000L
          val sleepMs = if (remainingMs > 1L) remainingMs else 6L
          try {
            sleep(sleepMs)
          } catch (_: InterruptedException) {
            // wake early on exit/resize
          }
        }
      } catch (t: Throwable) {
        Log.e("StudioTextureView", "Render loop error", t)
      } finally {
        try {
          (renderer as? ViewportRenderer)?.releaseResources()
        } catch (_: Throwable) {
          // ignore cleanup failure during teardown
        }
        releaseEgl()
      }
    }

    private fun initEgl(): Boolean {
      return try {
        val e = EGLContext.getEGL() as EGL10
        egl = e
        val display = e.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
        if (display == EGL10.EGL_NO_DISPLAY) return false
        eglDisplay = display

        val version = IntArray(2)
        if (!e.eglInitialize(display, version)) return false

        // Universal EGL config fallback chain for Adreno, Mali, Immortalis, PowerVR, Xclipse, and emulators
        val candidateSpecs = arrayOf(
          intArrayOf(
            EGL10.EGL_RENDERABLE_TYPE, 4, // EGL_OPENGL_ES2_BIT
            EGL10.EGL_RED_SIZE, 8,
            EGL10.EGL_GREEN_SIZE, 8,
            EGL10.EGL_BLUE_SIZE, 8,
            EGL10.EGL_ALPHA_SIZE, 8,
            EGL10.EGL_DEPTH_SIZE, 24,
            EGL10.EGL_STENCIL_SIZE, 0,
            EGL10.EGL_NONE,
          ),
          intArrayOf(
            EGL10.EGL_RENDERABLE_TYPE, 4,
            EGL10.EGL_RED_SIZE, 8,
            EGL10.EGL_GREEN_SIZE, 8,
            EGL10.EGL_BLUE_SIZE, 8,
            EGL10.EGL_ALPHA_SIZE, 8,
            EGL10.EGL_DEPTH_SIZE, 16,
            EGL10.EGL_STENCIL_SIZE, 0,
            EGL10.EGL_NONE,
          ),
          intArrayOf(
            EGL10.EGL_RENDERABLE_TYPE, 4,
            EGL10.EGL_RED_SIZE, 5,
            EGL10.EGL_GREEN_SIZE, 6,
            EGL10.EGL_BLUE_SIZE, 5,
            EGL10.EGL_ALPHA_SIZE, 0,
            EGL10.EGL_DEPTH_SIZE, 16,
            EGL10.EGL_STENCIL_SIZE, 0,
            EGL10.EGL_NONE,
          ),
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfig = IntArray(1)
        var chosenConfig: EGLConfig? = null
        for (spec in candidateSpecs) {
          if (e.eglChooseConfig(display, spec, configs, 1, numConfig) && numConfig[0] > 0 && configs[0] != null) {
            chosenConfig = configs[0]
            break
          }
        }
        val config = chosenConfig ?: return false
        eglConfig = config

        val attribList = intArrayOf(0x3098 /* EGL_CONTEXT_CLIENT_VERSION */, 2, EGL10.EGL_NONE)
        val ctx = e.eglCreateContext(display, config, EGL10.EGL_NO_CONTEXT, attribList)
        if (ctx == null || ctx == EGL10.EGL_NO_CONTEXT) return false
        eglContext = ctx

        val surf = e.eglCreateWindowSurface(display, config, surfaceTexture, null)
        if (surf == null || surf == EGL10.EGL_NO_SURFACE) {
          releaseEgl()
          return false
        }
        eglSurface = surf

        val madeCurrent = e.eglMakeCurrent(display, surf, surf, ctx)
        if (!madeCurrent) {
          releaseEgl()
          false
        } else {
          true
        }
      } catch (t: Throwable) {
        Log.e("StudioTextureView", "EGL setup exception", t)
        releaseEgl()
        false
      }
    }

    private fun releaseEgl() {
      val e = egl ?: return
      try {
        if (eglDisplay != EGL10.EGL_NO_DISPLAY) {
          e.eglMakeCurrent(eglDisplay, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT)
          if (eglSurface != EGL10.EGL_NO_SURFACE) {
            e.eglDestroySurface(eglDisplay, eglSurface)
            eglSurface = EGL10.EGL_NO_SURFACE
          }
          if (eglContext != EGL10.EGL_NO_CONTEXT) {
            e.eglDestroyContext(eglDisplay, eglContext)
            eglContext = EGL10.EGL_NO_CONTEXT
          }
          // Do NOT call eglTerminate(EGL_DEFAULT_DISPLAY); it is shared process-wide with HardwareRenderer.
          eglDisplay = EGL10.EGL_NO_DISPLAY
        }
      } catch (_: Throwable) {
      }
    }
  }
}

@Composable
fun ViewportSurface(
  sceneData: SceneData,
  selectedObjectId: String?,
  selectedObjectIds: Set<String>,
  selectionMode: SelectionMode,
  selectedVertices: Set<Int>,
  selectedEdges: Set<EdgeKey>,
  selectedFaces: Set<Int>,
  activeTool: TransformTool,
  settings: ViewportSettings,
  cameraCommand: Pair<Long, OrbitCameraState>?,
  onSelectObject: (String?) -> Unit,
  onTapVertex: (Int) -> Unit,
  onTapEdge: (EdgeKey) -> Unit,
  onTapFace: (Int) -> Unit,
  onFrameObject: (String) -> Unit,
  onTransformBegin: () -> Unit,
  onTransformUpdate: (String, Transform) -> Unit,
  onTransformEnd: () -> Unit,
  onGizmoAxisChanged: (GizmoAxis) -> Unit,
  onCameraChanged: (OrbitCameraState) -> Unit,
  onFpsUpdated: (Int) -> Unit,
  vfxBuffer: com.example.engine.vfx.VfxRenderBuffer? = null,
  sculptModeEnabled: Boolean = false,
  weightPaintEnabled: Boolean = false,
  brushRadius: Float = 0.55f,
  onSculptStrokeBegin: () -> Unit = {},
  onSculptStrokeMove: (String, Vec3, Vec3, Vec3) -> Unit = { _, _, _, _ -> },
  onSculptStrokeEnd: () -> Unit = {},
  onWeightPaintStroke: (String, Vec3) -> Unit = { _, _ -> },
  boxSelectEnabled: Boolean = false,
  onBoxSelectRectChanged: (FloatArray?) -> Unit = {},
  onBoxSelectCommit: (Set<String>) -> Unit = {},
  onRightClickContextMenu: (Float, Float) -> Unit = { _, _ -> },
  onCtrlSelectToggle: (String?) -> Unit = {},
  adaptiveProfile: com.example.engine.device.AdaptivePerformanceProfile? = null,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  val renderer = remember {
    ViewportRenderer(
      onCameraChanged = onCameraChanged,
      onFpsUpdated = onFpsUpdated,
    )
  }

  // Keep renderer synchronized with Compose state
  renderer.sceneData = sceneData
  renderer.selectedObjectId = selectedObjectId
  renderer.selectedObjectIds = selectedObjectIds
  renderer.selectionMode = selectionMode
  renderer.selectedVertices = selectedVertices
  renderer.selectedEdges = selectedEdges
  renderer.selectedFaces = selectedFaces
  renderer.activeTool = activeTool
  renderer.settings = settings
  renderer.vfxBuffer = vfxBuffer
  renderer.sculptModeEnabled = sculptModeEnabled
  renderer.weightPaintEnabled = weightPaintEnabled
  renderer.brushPreviewRadius = brushRadius
  adaptiveProfile?.let { ap ->
    renderer.adaptiveRenderScale = ap.viewportRenderScale
    renderer.adaptiveTargetFrameNs = ap.targetFrameNs
    renderer.adaptiveMaxTextureRes = ap.maxTextureResolution
    renderer.adaptiveAoAllowed = ap.aoAllowed
    renderer.adaptiveShadowsAllowed = ap.shadowsAllowed
    renderer.adaptiveShadowCap = ap.shadowCap
    renderer.adaptiveLodFactor = ap.lodDetailFactor
  }

  LaunchedEffect(cameraCommand?.first) {
    cameraCommand?.second?.let { renderer.animateCameraTo(it) }
  }

  // Defer attaching TextureView until after the first Compose frame commits so
  // ViewRootImpl's initial SurfaceSyncGroup completes immediately with zero EGL contention.
  var mountViewport by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    withFrameNanos { }
    withFrameNanos { }
    mountViewport = true
  }

  if (!mountViewport) {
    androidx.compose.foundation.layout.Box(
      modifier = modifier,
    )
    return
  }

  val textureView = remember {
    StudioTextureView(
      context = context,
      renderer = renderer,
      onSelectObject = onSelectObject,
      onTapVertex = onTapVertex,
      onTapEdge = onTapEdge,
      onTapFace = onTapFace,
      onFrameObject = onFrameObject,
      onTransformBegin = onTransformBegin,
      onTransformUpdate = onTransformUpdate,
      onTransformEnd = onTransformEnd,
      onGizmoAxisChanged = onGizmoAxisChanged,
      onCameraInteraction = onCameraChanged,
      onSculptStrokeBegin = onSculptStrokeBegin,
      onSculptStrokeMove = onSculptStrokeMove,
      onSculptStrokeEnd = onSculptStrokeEnd,
      onWeightPaintStroke = onWeightPaintStroke,
      onBoxSelectRectChanged = onBoxSelectRectChanged,
      onBoxSelectCommit = onBoxSelectCommit,
      onRightClickContextMenu = onRightClickContextMenu,
      onCtrlSelectToggle = onCtrlSelectToggle,
    )
  }
  textureView.boxSelectEnabled = boxSelectEnabled

  DisposableEffect(lifecycleOwner, textureView, renderer) {
    val memListener = com.example.engine.diagnostics.MemoryPressureMonitor.Listener { critical ->
      renderer.requestMemoryTrim(critical)
    }
    com.example.engine.diagnostics.MemoryPressureMonitor.register(memListener)
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> textureView.onHostResume()
        Lifecycle.Event.ON_PAUSE -> textureView.onHostPause()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      com.example.engine.diagnostics.MemoryPressureMonitor.unregister(memListener)
      lifecycleOwner.lifecycle.removeObserver(observer)
      textureView.onHostPause()
    }
  }

  AndroidView(
    factory = { textureView },
    modifier = modifier,
  )
}
