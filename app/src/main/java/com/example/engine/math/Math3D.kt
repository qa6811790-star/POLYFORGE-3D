package com.example.engine.math

import android.opengl.Matrix
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

const val DEG_TO_RAD = (PI / 180.0).toFloat()
const val RAD_TO_DEG = (180.0 / PI).toFloat()

data class Vec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
  operator fun plus(other: Vec3) = Vec3(x + other.x, y + other.y, z + other.z)
  operator fun minus(other: Vec3) = Vec3(x - other.x, y - other.y, z - other.z)
  operator fun times(scalar: Float) = Vec3(x * scalar, y * scalar, z * scalar)
  operator fun div(scalar: Float) = Vec3(x / scalar, y / scalar, z / scalar)
  operator fun unaryMinus() = Vec3(-x, -y, -z)

  fun dot(other: Vec3): Float = x * other.x + y * other.y + z * other.z

  fun cross(other: Vec3): Vec3 = Vec3(
    y * other.z - z * other.y,
    z * other.x - x * other.z,
    x * other.y - y * other.x,
  )

  fun lengthSq(): Float = x * x + y * y + z * z
  fun length(): Float = sqrt(lengthSq())

  fun normalized(): Vec3 {
    val len = length()
    return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else ZERO
  }

  fun componentMul(other: Vec3) = Vec3(x * other.x, y * other.y, z * other.z)

  fun distanceTo(other: Vec3): Float = (this - other).length()

  companion object {
    val ZERO = Vec3(0f, 0f, 0f)
    val ONE = Vec3(1f, 1f, 1f)
    val UP = Vec3(0f, 1f, 0f)
    val RIGHT = Vec3(1f, 0f, 0f)
    val FORWARD = Vec3(0f, 0f, 1f)

    fun lerp(a: Vec3, b: Vec3, t: Float) = Vec3(
      a.x + (b.x - a.x) * t,
      a.y + (b.y - a.y) * t,
      a.z + (b.z - a.z) * t,
    )
  }
}

data class Quat(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f, val w: Float = 1f) {
  fun normalized(): Quat {
    val len = sqrt(x * x + y * y + z * z + w * w)
    return if (len > 1e-6f) Quat(x / len, y / len, z / len, w / len) else IDENTITY
  }

  fun toEulerDeg(): Vec3 {
    val n = normalized()
    // Intrinsic YXZ / XYZ compatible extraction (degrees)
    val sinrCosp = 2f * (n.w * n.x + n.y * n.z)
    val cosrCosp = 1f - 2f * (n.x * n.x + n.y * n.y)
    val roll = atan2(sinrCosp, cosrCosp)

    val sinp = 2f * (n.w * n.y - n.z * n.x)
    val pitch = if (abs(sinp) >= 1f) {
      if (sinp > 0f) (PI / 2.0).toFloat() else (-PI / 2.0).toFloat()
    } else {
      asin(sinp)
    }

    val sinyCosp = 2f * (n.w * n.z + n.x * n.y)
    val cosyCosp = 1f - 2f * (n.y * n.y + n.z * n.z)
    val yaw = atan2(sinyCosp, cosyCosp)

    return Vec3(roll * RAD_TO_DEG, pitch * RAD_TO_DEG, yaw * RAD_TO_DEG)
  }

  fun rotate(v: Vec3): Vec3 {
    val qv = Vec3(x, y, z)
    val t = qv.cross(v) * 2f
    return v + t * w + qv.cross(t)
  }

  companion object {
    val IDENTITY = Quat(0f, 0f, 0f, 1f)

    fun fromEulerDeg(deg: Vec3): Quat {
      val rx = deg.x * DEG_TO_RAD * 0.5f
      val ry = deg.y * DEG_TO_RAD * 0.5f
      val rz = deg.z * DEG_TO_RAD * 0.5f
      val cr = cos(rx); val sr = sin(rx)
      val cp = cos(ry); val sp = sin(ry)
      val cy = cos(rz); val sy = sin(rz)
      return Quat(
        x = sr * cp * cy - cr * sp * sy,
        y = cr * sp * cy + sr * cp * sy,
        z = cr * cp * sy - sr * sp * cy,
        w = cr * cp * cy + sr * sp * sy,
      ).normalized()
    }

    fun fromAxisAngle(axis: Vec3, angleRad: Float): Quat {
      val n = axis.normalized()
      val half = angleRad * 0.5f
      val s = sin(half)
      return Quat(n.x * s, n.y * s, n.z * s, cos(half)).normalized()
    }

    fun slerp(a: Quat, b: Quat, t: Float): Quat {
      var dot = a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w
      var bx = b.x; var by = b.y; var bz = b.z; var bw = b.w
      if (dot < 0f) {
        dot = -dot
        bx = -bx; by = -by; bz = -bz; bw = -bw
      }
      if (dot > 0.9995f) {
        return Quat(
          a.x + (bx - a.x) * t,
          a.y + (by - a.y) * t,
          a.z + (bz - a.z) * t,
          a.w + (bw - a.w) * t,
        ).normalized()
      }
      val theta0 = kotlin.math.acos(dot.coerceIn(-1f, 1f))
      val theta = theta0 * t
      val sinTheta = sin(theta)
      val sinTheta0 = sin(theta0)
      val s0 = cos(theta) - dot * sinTheta / sinTheta0
      val s1 = sinTheta / sinTheta0
      return Quat(
        s0 * a.x + s1 * bx,
        s0 * a.y + s1 * by,
        s0 * a.z + s1 * bz,
        s0 * a.w + s1 * bw,
      ).normalized()
    }
  }
}

data class AABB(
  val min: Vec3 = Vec3(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
  val max: Vec3 = Vec3(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY),
) {
  val isValid: Boolean
    get() = min.x.isFinite() && min.y.isFinite() && min.z.isFinite() &&
      max.x.isFinite() && max.y.isFinite() && max.z.isFinite() &&
      min.x <= max.x && min.y <= max.y && min.z <= max.z

  val center: Vec3
    get() = if (isValid) (min + max) * 0.5f else Vec3.ZERO

  val size: Vec3
    get() = if (isValid) max - min else Vec3.ZERO

  val maxExtent: Float
    get() {
      val s = size
      return max(s.x, max(s.y, s.z))
    }

  fun expand(p: Vec3): AABB = AABB(
    min = Vec3(min(min.x, p.x), min(min.y, p.y), min(min.z, p.z)),
    max = Vec3(max(max.x, p.x), max(max.y, p.y), max(max.z, p.z)),
  )

  fun union(other: AABB): AABB {
    if (!isValid) return other
    if (!other.isValid) return this
    return AABB(
      min = Vec3(min(min.x, other.min.x), min(min.y, other.min.y), min(min.z, other.min.z)),
      max = Vec3(max(max.x, other.max.x), max(max.y, other.max.y), max(max.z, other.max.z)),
    )
  }

  fun transformed(mat: FloatArray): AABB {
    if (!isValid) return this
    val corners = arrayOf(
      Vec3(min.x, min.y, min.z), Vec3(max.x, min.y, min.z),
      Vec3(min.x, max.y, min.z), Vec3(max.x, max.y, min.z),
      Vec3(min.x, min.y, max.z), Vec3(max.x, min.y, max.z),
      Vec3(min.x, max.y, max.z), Vec3(max.x, max.y, max.z),
    )
    var out = EMPTY
    for (c in corners) {
      out = out.expand(Mat4.transformPoint(mat, c))
    }
    return out
  }

  companion object {
    val EMPTY = AABB()

    fun fromPositions(positions: FloatArray): AABB {
      if (positions.size < 3) return EMPTY
      var minX = Float.POSITIVE_INFINITY
      var minY = Float.POSITIVE_INFINITY
      var minZ = Float.POSITIVE_INFINITY
      var maxX = Float.NEGATIVE_INFINITY
      var maxY = Float.NEGATIVE_INFINITY
      var maxZ = Float.NEGATIVE_INFINITY
      var i = 0
      while (i + 2 < positions.size) {
        val x = positions[i]
        val y = positions[i + 1]
        val z = positions[i + 2]
        if (x.isFinite() && y.isFinite() && z.isFinite()) {
          if (x < minX) minX = x; if (x > maxX) maxX = x
          if (y < minY) minY = y; if (y > maxY) maxY = y
          if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
        }
        i += 3
      }
      return AABB(Vec3(minX, minY, minZ), Vec3(maxX, maxY, maxZ))
    }
  }
}

data class Ray(val origin: Vec3, val direction: Vec3) {
  fun pointAt(t: Float): Vec3 = origin + direction * t

  fun intersectAABB(box: AABB): Float? {
    if (!box.isValid) return null
    var tMin = Float.NEGATIVE_INFINITY
    var tMax = Float.POSITIVE_INFINITY

    val axes = arrayOf(
      Triple(origin.x, direction.x, box.min.x to box.max.x),
      Triple(origin.y, direction.y, box.min.y to box.max.y),
      Triple(origin.z, direction.z, box.min.z to box.max.z),
    )
    for ((o, d, bounds) in axes) {
      if (abs(d) < 1e-7f) {
        if (o < bounds.first || o > bounds.second) return null
      } else {
        val invD = 1f / d
        var t1 = (bounds.first - o) * invD
        var t2 = (bounds.second - o) * invD
        if (t1 > t2) {
          val tmp = t1; t1 = t2; t2 = tmp
        }
        tMin = max(tMin, t1)
        tMax = min(tMax, t2)
        if (tMin > tMax) return null
      }
    }
    return if (tMax < 0f) null else if (tMin >= 0f) tMin else tMax
  }

  fun intersectPlane(planePoint: Vec3, planeNormal: Vec3): Vec3? {
    val denom = planeNormal.dot(direction)
    if (abs(denom) < 1e-6f) return null
    val t = (planePoint - origin).dot(planeNormal) / denom
    return if (t >= 0f) pointAt(t) else null
  }

  fun intersectSphere(center: Vec3, radius: Float): Float? {
    val oc = origin - center
    val b = oc.dot(direction)
    val c = oc.dot(oc) - radius * radius
    val disc = b * b - c
    if (disc < 0f) return null
    val t = -b - sqrt(disc)
    return if (t >= 0f) t else null
  }

  /**
   * Computes closest parameter s on axis line (lineOrigin + s * lineDir) to this ray.
   */
  fun closestParamOnAxis(lineOrigin: Vec3, lineDir: Vec3): Float {
    val d1 = lineDir.normalized()
    val d2 = direction.normalized()
    val r = lineOrigin - origin
    val b = d1.dot(d2)
    val denom = 1f - b * b
    if (abs(denom) < 1e-5f) return 0f
    val c = d1.dot(r)
    val f = d2.dot(r)
    return (b * f - c) / denom
  }

  /**
   * Distance from this ray to a finite line segment [a, b].
   */
  fun distanceToSegment(a: Vec3, b: Vec3): Pair<Float, Float> {
    val ab = b - a
    val abLen = ab.length()
    if (abLen < 1e-6f) {
      val proj = (a - origin).dot(direction).coerceAtLeast(0f)
      return (pointAt(proj) - a).length() to 0f
    }
    val abDir = ab / abLen
    val s = closestParamOnAxis(a, abDir).coerceIn(0f, abLen)
    val pLine = a + abDir * s
    val tRay = (pLine - origin).dot(direction).coerceAtLeast(0f)
    val pRay = pointAt(tRay)
    return (pLine - pRay).length() to (s / abLen)
  }
}

object Mat4 {
  fun identity(): FloatArray {
    val m = FloatArray(16)
    Matrix.setIdentityM(m, 0)
    return m
  }

  fun fromTRS(position: Vec3, rotationDeg: Vec3, scale: Vec3): FloatArray {
    val m = FloatArray(16)
    Matrix.setIdentityM(m, 0)
    Matrix.translateM(m, 0, position.x, position.y, position.z)
    val q = Quat.fromEulerDeg(rotationDeg)
    val rotMat = fromQuat(q)
    val tmp = FloatArray(16)
    Matrix.multiplyMM(tmp, 0, m, 0, rotMat, 0)
    Matrix.scaleM(tmp, 0, scale.x, scale.y, scale.z)
    return tmp
  }

  fun fromQuat(q: Quat): FloatArray {
    val n = q.normalized()
    val x2 = n.x + n.x; val y2 = n.y + n.y; val z2 = n.z + n.z
    val xx = n.x * x2; val xy = n.x * y2; val xz = n.x * z2
    val yy = n.y * y2; val yz = n.y * z2; val zz = n.z * z2
    val wx = n.w * x2; val wy = n.w * y2; val wz = n.w * z2
    return floatArrayOf(
      1f - (yy + zz), xy + wz, xz - wy, 0f,
      xy - wz, 1f - (xx + zz), yz + wx, 0f,
      xz + wy, yz - wx, 1f - (xx + yy), 0f,
      0f, 0f, 0f, 1f,
    )
  }

  fun multiply(a: FloatArray, b: FloatArray): FloatArray {
    val out = FloatArray(16)
    Matrix.multiplyMM(out, 0, a, 0, b, 0)
    return out
  }

  fun invert(m: FloatArray): FloatArray? {
    val inv = FloatArray(16)
    return if (Matrix.invertM(inv, 0, m, 0)) inv else null
  }

  fun transformPoint(m: FloatArray, p: Vec3): Vec3 {
    val res = FloatArray(4)
    Matrix.multiplyMV(res, 0, m, 0, floatArrayOf(p.x, p.y, p.z, 1f), 0)
    val w = if (abs(res[3]) > 1e-6f) res[3] else 1f
    return Vec3(res[0] / w, res[1] / w, res[2] / w)
  }

  fun transformDirection(m: FloatArray, d: Vec3): Vec3 {
    val res = FloatArray(4)
    Matrix.multiplyMV(res, 0, m, 0, floatArrayOf(d.x, d.y, d.z, 0f), 0)
    return Vec3(res[0], res[1], res[2])
  }

  fun decomposeTranslation(m: FloatArray): Vec3 = Vec3(m[12], m[13], m[14])

  fun decomposeScale(m: FloatArray): Vec3 {
    val sx = Vec3(m[0], m[1], m[2]).length()
    val sy = Vec3(m[4], m[5], m[6]).length()
    val sz = Vec3(m[8], m[9], m[10]).length()
    return Vec3(if (sx > 1e-6f) sx else 1f, if (sy > 1e-6f) sy else 1f, if (sz > 1e-6f) sz else 1f)
  }

  fun decomposeRotationDeg(m: FloatArray): Vec3 {
    val s = decomposeScale(m)
    val m00 = m[0] / s.x; val m01 = m[4] / s.y; val m02 = m[8] / s.z
    val m10 = m[1] / s.x; val m11 = m[5] / s.y; val m12 = m[9] / s.z
    val m20 = m[2] / s.x; val m21 = m[6] / s.y; val m22 = m[10] / s.z

    val trace = m00 + m11 + m22
    val q = if (trace > 0f) {
      val root = sqrt(trace + 1f) * 2f
      Quat((m21 - m12) / root, (m02 - m20) / root, (m10 - m01) / root, 0.25f * root)
    } else if (m00 > m11 && m00 > m22) {
      val root = sqrt(1f + m00 - m11 - m22) * 2f
      Quat(0.25f * root, (m01 + m10) / root, (m02 + m20) / root, (m21 - m12) / root)
    } else if (m11 > m22) {
      val root = sqrt(1f + m11 - m00 - m22) * 2f
      Quat((m01 + m10) / root, 0.25f * root, (m12 + m21) / root, (m02 - m20) / root)
    } else {
      val root = sqrt(1f + m22 - m00 - m11) * 2f
      Quat((m02 + m20) / root, (m12 + m21) / root, 0.25f * root, (m10 - m01) / root)
    }
    return q.normalized().toEulerDeg()
  }

  /**
   * Unprojects a screen pixel (x, y) into a world-space Ray using the inverse VP matrix.
   */
  fun screenPointToRay(
    screenX: Float,
    screenY: Float,
    viewWidth: Float,
    viewHeight: Float,
    invViewProj: FloatArray,
  ): Ray? {
    if (viewWidth <= 1f || viewHeight <= 1f) return null
    val ndcX = (2f * screenX) / viewWidth - 1f
    val ndcY = 1f - (2f * screenY) / viewHeight

    val near4 = FloatArray(4)
    val far4 = FloatArray(4)
    Matrix.multiplyMV(near4, 0, invViewProj, 0, floatArrayOf(ndcX, ndcY, -1f, 1f), 0)
    Matrix.multiplyMV(far4, 0, invViewProj, 0, floatArrayOf(ndcX, ndcY, 1f, 1f), 0)
    if (abs(near4[3]) < 1e-6f || abs(far4[3]) < 1e-6f) return null

    val nearPt = Vec3(near4[0] / near4[3], near4[1] / near4[3], near4[2] / near4[3])
    val farPt = Vec3(far4[0] / far4[3], far4[1] / far4[3], far4[2] / far4[3])
    val dir = (farPt - nearPt).normalized()
    return Ray(nearPt, dir)
  }

  /**
   * Projects a 3D world point to 2D viewport pixel coordinates (returns null if behind camera).
   */
  fun projectToScreen(
    worldPoint: Vec3,
    viewProj: FloatArray,
    viewWidth: Float,
    viewHeight: Float,
  ): Pair<Float, Float>? {
    val clip = FloatArray(4)
    Matrix.multiplyMV(clip, 0, viewProj, 0, floatArrayOf(worldPoint.x, worldPoint.y, worldPoint.z, 1f), 0)
    if (clip[3] <= 1e-4f) return null
    val ndcX = clip[0] / clip[3]
    val ndcY = clip[1] / clip[3]
    val sx = (ndcX + 1f) * 0.5f * viewWidth
    val sy = (1f - ndcY) * 0.5f * viewHeight
    return sx to sy
  }
}
