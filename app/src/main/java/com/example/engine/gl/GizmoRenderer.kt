package com.example.engine.gl

import android.opengl.GLES20
import android.opengl.Matrix
import com.example.engine.math.Mat4
import com.example.engine.math.Ray
import com.example.engine.math.Vec3
import com.example.engine.scene.GizmoAxis
import com.example.engine.scene.TransformTool
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Renders and hit-tests Blender/Three.js-style 3D Transform Gizmos (Move, Rotate, Scale).
 */
class GizmoRenderer {
  private var program = 0
  private var uMvpLoc = 0
  private var uModelLoc = 0
  private var uColorLoc = 0
  private var uUseLightingLoc = 0
  private var aPosLoc = 0
  private var aNormLoc = 0

  private lateinit var shaftVerts: FloatBuffer
  private lateinit var shaftNorms: FloatBuffer
  private var shaftCount = 0

  private lateinit var coneVerts: FloatBuffer
  private lateinit var coneNorms: FloatBuffer
  private var coneCount = 0

  private lateinit var cubeVerts: FloatBuffer
  private lateinit var cubeNorms: FloatBuffer
  private var cubeCount = 0

  private lateinit var ringVerts: FloatBuffer
  private var ringCount = 0

  private lateinit var quadVerts: FloatBuffer
  private var quadCount = 0

  private val redColor = floatArrayOf(0.91f, 0.31f, 0.36f, 1.0f)
  private val greenColor = floatArrayOf(0.27f, 0.77f, 0.49f, 1.0f)
  private val blueColor = floatArrayOf(0.29f, 0.56f, 0.96f, 1.0f)
  private val highlightColor = floatArrayOf(1.0f, 0.82f, 0.30f, 1.0f)
  private val whiteColor = floatArrayOf(0.93f, 0.94f, 0.97f, 0.95f)

  fun init() {
    program = ShaderLibrary.compileProgram(ShaderLibrary.GIZMO_VERTEX, ShaderLibrary.GIZMO_FRAGMENT)
    uMvpLoc = GLES20.glGetUniformLocation(program, "uMvp")
    uModelLoc = GLES20.glGetUniformLocation(program, "uModel")
    uColorLoc = GLES20.glGetUniformLocation(program, "uColor")
    uUseLightingLoc = GLES20.glGetUniformLocation(program, "uUseLighting")
    aPosLoc = GLES20.glGetAttribLocation(program, "aPosition")
    aNormLoc = GLES20.glGetAttribLocation(program, "aNormal")

    buildGeometry()
  }

  fun release() {
    if (program != 0) {
      GLES20.glDeleteProgram(program)
      program = 0
    }
  }

  private fun buildGeometry() {
    // Cylinder shaft along +Y from 0.10 to 0.84
    val (sV, sN) = buildCylinderTris(0.022f, 0.10f, 0.84f, 12)
    shaftVerts = toBuffer(sV); shaftNorms = toBuffer(sN); shaftCount = sV.size / 3

    // Cone arrowhead along +Y from 0.80 to 1.08
    val (cV, cN) = buildConeTris(0.072f, 0.80f, 1.08f, 14)
    coneVerts = toBuffer(cV); coneNorms = toBuffer(cN); coneCount = cV.size / 3

    // Small cube handle centered at (0, 0.92, 0)
    val (bV, bN) = buildBoxTris(0.068f, 0.92f)
    cubeVerts = toBuffer(bV); cubeNorms = toBuffer(bN); cubeCount = bV.size / 3

    // Smooth circle ring in XZ plane (radius 0.96, 64 segs)
    val segs = 64
    val rArr = FloatArray(segs * 3)
    for (i in 0 until segs) {
      val a = (i.toFloat() / segs) * 2f * PI.toFloat()
      rArr[i * 3] = cos(a) * 0.96f
      rArr[i * 3 + 1] = 0f
      rArr[i * 3 + 2] = sin(a) * 0.96f
    }
    ringVerts = toBuffer(rArr); ringCount = segs

    // Small plane drag handle quad in XY plane near corner
    val qArr = floatArrayOf(
      0.24f, 0.24f, 0f,
      0.46f, 0.24f, 0f,
      0.46f, 0.46f, 0f,
      0.24f, 0.24f, 0f,
      0.46f, 0.46f, 0f,
      0.24f, 0.46f, 0f,
    )
    quadVerts = toBuffer(qArr); quadCount = 6
  }

  fun computeGizmoScale(origin: Vec3, cameraPos: Vec3): Float {
    return (cameraPos.distanceTo(origin) * 0.165f).coerceIn(0.35f, 14f)
  }

  fun draw(
    viewProj: FloatArray,
    origin: Vec3,
    cameraPos: Vec3,
    tool: TransformTool,
    activeAxis: GizmoAxis,
  ) {
    if (tool == TransformTool.SELECT) return

    val scale = computeGizmoScale(origin, cameraPos)
    val base = FloatArray(16)
    Matrix.setIdentityM(base, 0)
    Matrix.translateM(base, 0, origin.x, origin.y, origin.z)
    Matrix.scaleM(base, 0, scale, scale, scale)

    GLES20.glUseProgram(program)
    GLES20.glEnableVertexAttribArray(aPosLoc)
    GLES20.glDisable(GLES20.GL_CULL_FACE)
    GLES20.glEnable(GLES20.GL_BLEND)
    GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

    when (tool) {
      TransformTool.MOVE -> drawMoveGizmo(viewProj, base, activeAxis)
      TransformTool.ROTATE -> drawRotateGizmo(viewProj, base, activeAxis)
      TransformTool.SCALE -> drawScaleGizmo(viewProj, base, activeAxis)
      TransformTool.SELECT -> Unit
    }

    GLES20.glDisableVertexAttribArray(aNormLoc)
    GLES20.glDisableVertexAttribArray(aPosLoc)
    GLES20.glEnable(GLES20.GL_CULL_FACE)
  }

  private fun drawMoveGizmo(viewProj: FloatArray, base: FloatArray, active: GizmoAxis) {
    // Axis Y (green)
    drawArrow(viewProj, base, 0f, 0f, 0f, if (active == GizmoAxis.Y) highlightColor else greenColor)
    // Axis X (red) -> rotate +Y to +X (-90 around Z)
    drawArrow(viewProj, base, 0f, 0f, -90f, if (active == GizmoAxis.X) highlightColor else redColor)
    // Axis Z (blue) -> rotate +Y to +Z (+90 around X)
    drawArrow(viewProj, base, 90f, 0f, 0f, if (active == GizmoAxis.Z) highlightColor else blueColor)

    // Semi-transparent planar drag handles (XY, YZ, XZ)
    drawPlaneHandle(viewProj, base, 0f, 0f, 0f, if (active == GizmoAxis.XY) highlightColor else blueColor)
    drawPlaneHandle(viewProj, base, 90f, 0f, 0f, if (active == GizmoAxis.XZ) highlightColor else greenColor)
    drawPlaneHandle(viewProj, base, 0f, -90f, 0f, if (active == GizmoAxis.YZ) highlightColor else redColor)

    // Center white knob
    val centerMat = FloatArray(16)
    Matrix.translateM(centerMat, 0, base, 0, 0f, -0.92f, 0f)
    drawTriangles(cubeVerts, cubeNorms, cubeCount, viewProj, centerMat, if (active == GizmoAxis.FREE) highlightColor else whiteColor, false)
  }

  private fun drawScaleGizmo(viewProj: FloatArray, base: FloatArray, active: GizmoAxis) {
    drawScaleAxis(viewProj, base, 0f, 0f, 0f, if (active == GizmoAxis.Y) highlightColor else greenColor)
    drawScaleAxis(viewProj, base, 0f, 0f, -90f, if (active == GizmoAxis.X) highlightColor else redColor)
    drawScaleAxis(viewProj, base, 90f, 0f, 0f, if (active == GizmoAxis.Z) highlightColor else blueColor)

    // Center uniform scale cube
    val centerMat = FloatArray(16)
    Matrix.scaleM(centerMat, 0, base, 0, 1.45f, 1.45f, 1.45f)
    Matrix.translateM(centerMat, 0, 0f, -0.92f, 0f)
    drawTriangles(
      cubeVerts, cubeNorms, cubeCount, viewProj, centerMat,
      if (active == GizmoAxis.FREE) highlightColor else whiteColor, true,
    )
  }

  private fun drawRotateGizmo(viewProj: FloatArray, base: FloatArray, active: GizmoAxis) {
    GLES20.glLineWidth(6f)
    GLES20.glUniform1f(uUseLightingLoc, 0f)
    GLES20.glDisableVertexAttribArray(aNormLoc)

    // Y ring (horizontal XZ plane)
    drawRing(viewProj, base, 0f, 0f, 0f, if (active == GizmoAxis.Y) highlightColor else greenColor)
    // X ring (YZ plane)
    drawRing(viewProj, base, 0f, 0f, 90f, if (active == GizmoAxis.X) highlightColor else redColor)
    // Z ring (XY plane)
    drawRing(viewProj, base, 90f, 0f, 0f, if (active == GizmoAxis.Z) highlightColor else blueColor)
    GLES20.glLineWidth(2f)
  }

  private fun drawArrow(viewProj: FloatArray, base: FloatArray, rx: Float, ry: Float, rz: Float, color: FloatArray) {
    val model = rotateCopy(base, rx, ry, rz)
    drawTriangles(shaftVerts, shaftNorms, shaftCount, viewProj, model, color, true)
    drawTriangles(coneVerts, coneNorms, coneCount, viewProj, model, color, true)
  }

  private fun drawScaleAxis(viewProj: FloatArray, base: FloatArray, rx: Float, ry: Float, rz: Float, color: FloatArray) {
    val model = rotateCopy(base, rx, ry, rz)
    drawTriangles(shaftVerts, shaftNorms, shaftCount, viewProj, model, color, true)
    drawTriangles(cubeVerts, cubeNorms, cubeCount, viewProj, model, color, true)
  }

  private fun drawPlaneHandle(viewProj: FloatArray, base: FloatArray, rx: Float, ry: Float, rz: Float, color: FloatArray) {
    val model = rotateCopy(base, rx, ry, rz)
    val mvp = Mat4.multiply(viewProj, model)
    GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvp, 0)
    GLES20.glUniformMatrix4fv(uModelLoc, 1, false, model, 0)
    GLES20.glUniform4f(uColorLoc, color[0], color[1], color[2], 0.28f)
    GLES20.glUniform1f(uUseLightingLoc, 0f)
    GLES20.glDisableVertexAttribArray(aNormLoc)
    quadVerts.position(0)
    GLES20.glVertexAttribPointer(aPosLoc, 3, GLES20.GL_FLOAT, false, 0, quadVerts)
    GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, quadCount)
  }

  private fun drawRing(viewProj: FloatArray, base: FloatArray, rx: Float, ry: Float, rz: Float, color: FloatArray) {
    val model = rotateCopy(base, rx, ry, rz)
    val mvp = Mat4.multiply(viewProj, model)
    GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvp, 0)
    GLES20.glUniformMatrix4fv(uModelLoc, 1, false, model, 0)
    GLES20.glUniform4f(uColorLoc, color[0], color[1], color[2], 0.94f)
    ringVerts.position(0)
    GLES20.glVertexAttribPointer(aPosLoc, 3, GLES20.GL_FLOAT, false, 0, ringVerts)
    GLES20.glDrawArrays(GLES20.GL_LINE_LOOP, 0, ringCount)
  }

  private fun drawTriangles(
    verts: FloatBuffer,
    norms: FloatBuffer,
    count: Int,
    viewProj: FloatArray,
    model: FloatArray,
    color: FloatArray,
    lit: Boolean,
  ) {
    val mvp = Mat4.multiply(viewProj, model)
    GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvp, 0)
    GLES20.glUniformMatrix4fv(uModelLoc, 1, false, model, 0)
    GLES20.glUniform4f(uColorLoc, color[0], color[1], color[2], color[3])
    GLES20.glUniform1f(uUseLightingLoc, if (lit) 1f else 0f)
    verts.position(0)
    GLES20.glVertexAttribPointer(aPosLoc, 3, GLES20.GL_FLOAT, false, 0, verts)
    GLES20.glEnableVertexAttribArray(aNormLoc)
    norms.position(0)
    GLES20.glVertexAttribPointer(aNormLoc, 3, GLES20.GL_FLOAT, false, 0, norms)
    GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count)
  }

  private fun rotateCopy(base: FloatArray, rx: Float, ry: Float, rz: Float): FloatArray {
    val out = base.copyOf()
    if (rx != 0f) Matrix.rotateM(out, 0, rx, 1f, 0f, 0f)
    if (ry != 0f) Matrix.rotateM(out, 0, ry, 0f, 1f, 0f)
    if (rz != 0f) Matrix.rotateM(out, 0, rz, 0f, 0f, 1f)
    return out
  }

  /**
   * Hit-tests the active gizmo using a world-space ray from the touch coordinate.
   * Generous touch radius tuned for smartphone fingers.
   */
  fun hitTest(
    ray: Ray,
    origin: Vec3,
    cameraPos: Vec3,
    tool: TransformTool,
  ): GizmoAxis {
    if (tool == TransformTool.SELECT) return GizmoAxis.NONE
    val s = computeGizmoScale(origin, cameraPos)
    val axisThreshold = s * 0.16f

    return when (tool) {
      TransformTool.MOVE, TransformTool.SCALE -> {
        val dX = ray.distanceToSegment(origin, origin + Vec3(s * 1.15f, 0f, 0f)).first
        val dY = ray.distanceToSegment(origin, origin + Vec3(0f, s * 1.15f, 0f)).first
        val dZ = ray.distanceToSegment(origin, origin + Vec3(0f, 0f, s * 1.15f)).first

        val best = min(dX, min(dY, dZ))
        if (best <= axisThreshold) {
          when (best) {
            dX -> GizmoAxis.X
            dY -> GizmoAxis.Y
            else -> GizmoAxis.Z
          }
        } else if (tool == TransformTool.SCALE && ray.intersectSphere(origin, s * 0.18f) != null) {
          GizmoAxis.FREE
        } else {
          GizmoAxis.NONE
        }
      }

      TransformTool.ROTATE -> {
        val ringR = s * 0.96f
        val ringBand = s * 0.16f
        val hitY = ray.intersectPlane(origin, Vec3.UP)?.distanceTo(origin)?.let { kotlin.math.abs(it - ringR) } ?: Float.MAX_VALUE
        val hitX = ray.intersectPlane(origin, Vec3.RIGHT)?.distanceTo(origin)?.let { kotlin.math.abs(it - ringR) } ?: Float.MAX_VALUE
        val hitZ = ray.intersectPlane(origin, Vec3.FORWARD)?.distanceTo(origin)?.let { kotlin.math.abs(it - ringR) } ?: Float.MAX_VALUE
        val best = min(hitX, min(hitY, hitZ))
        if (best <= ringBand) {
          when (best) {
            hitX -> GizmoAxis.X
            hitY -> GizmoAxis.Y
            else -> GizmoAxis.Z
          }
        } else GizmoAxis.NONE
      }
    }
  }

  private fun buildCylinderTris(radius: Float, y0: Float, y1: Float, segs: Int): Pair<FloatArray, FloatArray> {
    val v = ArrayList<Float>()
    val n = ArrayList<Float>()
    for (i in 0 until segs) {
      val a0 = (i.toFloat() / segs) * 2f * PI.toFloat()
      val a1 = ((i + 1).toFloat() / segs) * 2f * PI.toFloat()
      val x0 = cos(a0); val z0 = sin(a0)
      val x1 = cos(a1); val z1 = sin(a1)
      v.addAll(listOf(x0 * radius, y0, z0 * radius, x1 * radius, y0, z1 * radius, x1 * radius, y1, z1 * radius))
      n.addAll(listOf(x0, 0f, z0, x1, 0f, z1, x1, 0f, z1))
      v.addAll(listOf(x0 * radius, y0, z0 * radius, x1 * radius, y1, z1 * radius, x0 * radius, y1, z0 * radius))
      n.addAll(listOf(x0, 0f, z0, x1, 0f, z1, x0, 0f, z0))
    }
    return v.toFloatArray() to n.toFloatArray()
  }

  private fun buildConeTris(radius: Float, y0: Float, y1: Float, segs: Int): Pair<FloatArray, FloatArray> {
    val v = ArrayList<Float>()
    val n = ArrayList<Float>()
    for (i in 0 until segs) {
      val a0 = (i.toFloat() / segs) * 2f * PI.toFloat()
      val a1 = ((i + 1).toFloat() / segs) * 2f * PI.toFloat()
      val x0 = cos(a0); val z0 = sin(a0)
      val x1 = cos(a1); val z1 = sin(a1)
      val mx = (x0 + x1) * 0.5f; val mz = (z0 + z1) * 0.5f
      v.addAll(listOf(0f, y1, 0f, x0 * radius, y0, z0 * radius, x1 * radius, y0, z1 * radius))
      n.addAll(listOf(mx, 0.5f, mz, x0, 0.3f, z0, x1, 0.3f, z1))
      // Cap
      v.addAll(listOf(0f, y0, 0f, x1 * radius, y0, z1 * radius, x0 * radius, y0, z0 * radius))
      n.addAll(listOf(0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f))
    }
    return v.toFloatArray() to n.toFloatArray()
  }

  private fun buildBoxTris(half: Float, cy: Float): Pair<FloatArray, FloatArray> {
    val faces = arrayOf(
      Pair(floatArrayOf(-half, -half, half, half, -half, half, half, half, half, -half, -half, half, half, half, half, -half, half, half), floatArrayOf(0f, 0f, 1f)),
      Pair(floatArrayOf(half, -half, -half, -half, -half, -half, -half, half, -half, half, -half, -half, -half, half, -half, half, half, -half), floatArrayOf(0f, 0f, -1f)),
      Pair(floatArrayOf(-half, half, half, half, half, half, half, half, -half, -half, half, half, half, half, -half, -half, half, -half), floatArrayOf(0f, 1f, 0f)),
      Pair(floatArrayOf(-half, -half, -half, half, -half, -half, half, -half, half, -half, -half, -half, half, -half, half, -half, -half, half), floatArrayOf(0f, -1f, 0f)),
      Pair(floatArrayOf(half, -half, half, half, -half, -half, half, half, -half, half, -half, half, half, half, -half, half, half, half), floatArrayOf(1f, 0f, 0f)),
      Pair(floatArrayOf(-half, -half, -half, -half, -half, half, -half, half, half, -half, -half, -half, -half, half, half, -half, half, -half), floatArrayOf(-1f, 0f, 0f)),
    )
    val v = ArrayList<Float>()
    val n = ArrayList<Float>()
    for ((fv, fn) in faces) {
      var i = 0
      while (i < fv.size) {
        v.add(fv[i]); v.add(fv[i + 1] + cy); v.add(fv[i + 2])
        n.add(fn[0]); n.add(fn[1]); n.add(fn[2])
        i += 3
      }
    }
    return v.toFloatArray() to n.toFloatArray()
  }

  private fun toBuffer(arr: FloatArray): FloatBuffer {
    return ByteBuffer.allocateDirect(arr.size * 4)
      .order(ByteOrder.nativeOrder())
      .asFloatBuffer()
      .apply { put(arr); position(0) }
  }
}
