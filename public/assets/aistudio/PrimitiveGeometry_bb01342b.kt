package com.example.engine.scene

import com.example.engine.math.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object PrimitiveGeometry {

  fun createPrimitive(kind: PrimitiveKind, materialId: String? = null): MeshPrimitive {
    return when (kind) {
      PrimitiveKind.CUBE -> createCube(1f, materialId)
      PrimitiveKind.SPHERE -> createSphere(0.6f, 20, 32, materialId)
      PrimitiveKind.CYLINDER -> createCylinder(0.5f, 1.2f, 28, materialId)
      PrimitiveKind.CONE -> createCone(0.55f, 1.25f, 28, materialId)
      PrimitiveKind.TORUS -> createTorus(0.6f, 0.22f, 20, 36, materialId)
      PrimitiveKind.PLANE -> createPlane(2.4f, 2.4f, materialId)
    }
  }

  private const val MAX_SEGMENTS = 128
  private const val MIN_DIM = 0.001f
  private const val MAX_DIM = 10_000f

  private fun safeDim(value: Float, fallback: Float): Float =
    if (value.isFinite() && value > 0f) value.coerceIn(MIN_DIM, MAX_DIM) else fallback

  private fun safeSegs(value: Int, minVal: Int, maxVal: Int = MAX_SEGMENTS): Int =
    value.coerceIn(minVal, maxVal)

  fun createCube(size: Float = 1f, materialId: String? = null): MeshPrimitive {
    val h = safeDim(size, 1f) * 0.5f
    val positions = floatArrayOf(
      // Front (+Z)
      -h, -h,  h,   h, -h,  h,   h,  h,  h,  -h,  h,  h,
      // Back (-Z)
       h, -h, -h,  -h, -h, -h,  -h,  h, -h,   h,  h, -h,
      // Top (+Y)
      -h,  h,  h,   h,  h,  h,   h,  h, -h,  -h,  h, -h,
      // Bottom (-Y)
      -h, -h, -h,   h, -h, -h,   h, -h,  h,  -h, -h,  h,
      // Right (+X)
       h, -h,  h,   h, -h, -h,   h,  h, -h,   h,  h,  h,
      // Left (-X)
      -h, -h, -h,  -h, -h,  h,  -h,  h,  h,  -h,  h, -h,
    )
    val normals = floatArrayOf(
      0f, 0f, 1f,  0f, 0f, 1f,  0f, 0f, 1f,  0f, 0f, 1f,
      0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f,
      0f, 1f, 0f,  0f, 1f, 0f,  0f, 1f, 0f,  0f, 1f, 0f,
      0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f,
      1f, 0f, 0f,  1f, 0f, 0f,  1f, 0f, 0f,  1f, 0f, 0f,
      -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f, -1f, 0f, 0f,
    )
    val uvs = FloatArray(24 * 2)
    for (face in 0 until 6) {
      val b = face * 8
      uvs[b] = 0f; uvs[b + 1] = 1f
      uvs[b + 2] = 1f; uvs[b + 3] = 1f
      uvs[b + 4] = 1f; uvs[b + 5] = 0f
      uvs[b + 6] = 0f; uvs[b + 7] = 0f
    }
    val indices = IntArray(36)
    for (f in 0 until 6) {
      val v = f * 4
      val i = f * 6
      indices[i] = v; indices[i + 1] = v + 1; indices[i + 2] = v + 2
      indices[i + 3] = v; indices[i + 4] = v + 2; indices[i + 5] = v + 3
    }
    return MeshPrimitive(
      positions = positions,
      normals = normals,
      uvs = uvs,
      indices = indices,
      materialId = materialId,
    )
  }

  fun createSphere(radius: Float, rings: Int, sectors: Int, materialId: String? = null): MeshPrimitive {
    val safeRadius = safeDim(radius, 0.6f)
    val safeRings = safeSegs(rings, 2)
    val safeSectors = safeSegs(sectors, 3)

    // Segment limits above keep these products small and prevent integer overflow.
    // Primitive generation uses primitive arrays (rather than boxed ArrayList<Float>)
    // to reduce allocation pressure on Android devices.
    val rowSize = safeSectors + 1
    val vertexCount = (safeRings + 1) * rowSize
    val positions = FloatArray(vertexCount * 3)
    val normals = FloatArray(vertexCount * 3)
    val uvs = FloatArray(vertexCount * 2)
    val indices = IntArray(safeRings * safeSectors * 6)
    val twoPi = 2f * PI.toFloat()

    var vertex = 0
    for (r in 0..safeRings) {
      val v = r.toFloat() / safeRings
      val phi = v * PI.toFloat()
      val sinPhi = sin(phi)
      val cosPhi = cos(phi)
      for (sector in 0..safeSectors) {
        val u = sector.toFloat() / safeSectors
        val theta = u * twoPi
        val nx = cos(theta) * sinPhi
        val ny = cosPhi
        val nz = sin(theta) * sinPhi
        val p = vertex * 3
        val t = vertex * 2
        positions[p] = nx * safeRadius
        positions[p + 1] = ny * safeRadius
        positions[p + 2] = nz * safeRadius
        normals[p] = nx
        normals[p + 1] = ny
        normals[p + 2] = nz
        uvs[t] = u
        uvs[t + 1] = v
        vertex++
      }
    }

    var out = 0
    for (ring in 0 until safeRings) {
      for (sector in 0 until safeSectors) {
        val a = ring * rowSize + sector
        val b = a + rowSize
        val c = b + 1
        val d = a + 1
        indices[out++] = a
        indices[out++] = d
        indices[out++] = b
        indices[out++] = d
        indices[out++] = c
        indices[out++] = b
      }
    }

    return MeshPrimitive(
      positions = positions,
      normals = normals,
      uvs = uvs,
      indices = indices,
      materialId = materialId,
    )
  }

  fun createCylinder(radius: Float, height: Float, segments: Int, materialId: String? = null): MeshPrimitive {
    val safeRadius = safeDim(radius, 0.5f)
    val safeHeight = safeDim(height, 1.2f)
    val safeSegments = safeSegs(segments, 3)
    val half = safeHeight * 0.5f
    val posList = ArrayList<Float>()
    val normList = ArrayList<Float>()
    val uvList = ArrayList<Float>()
    val idxList = ArrayList<Int>()

    // Side vertices
    for (i in 0..safeSegments) {
      val u = i.toFloat() / safeSegments
      val ang = u * 2f * PI.toFloat()
      val x = cos(ang)
      val z = sin(ang)
      posList.add(x * safeRadius); posList.add(-half); posList.add(z * safeRadius)
      normList.add(x); normList.add(0f); normList.add(z)
      uvList.add(u); uvList.add(1f)

      posList.add(x * safeRadius); posList.add(half); posList.add(z * safeRadius)
      normList.add(x); normList.add(0f); normList.add(z)
      uvList.add(u); uvList.add(0f)
    }
    for (i in 0 until safeSegments) {
      val a = i * 2
      val b = a + 1
      val c = a + 2
      val d = a + 3
      idxList.add(a); idxList.add(b); idxList.add(c)
      idxList.add(b); idxList.add(d); idxList.add(c)
    }

    // Top cap
    val topCenter = posList.size / 3
    posList.add(0f); posList.add(half); posList.add(0f)
    normList.add(0f); normList.add(1f); normList.add(0f)
    uvList.add(0.5f); uvList.add(0.5f)
    val topStart = posList.size / 3
    for (i in 0..safeSegments) {
      val ang = (i.toFloat() / safeSegments) * 2f * PI.toFloat()
      val x = cos(ang); val z = sin(ang)
      posList.add(x * safeRadius); posList.add(half); posList.add(z * safeRadius)
      normList.add(0f); normList.add(1f); normList.add(0f)
      uvList.add(0.5f + x * 0.5f); uvList.add(0.5f + z * 0.5f)
    }
    for (i in 0 until safeSegments) {
      idxList.add(topCenter); idxList.add(topStart + i + 1); idxList.add(topStart + i)
    }

    // Bottom cap
    val botCenter = posList.size / 3
    posList.add(0f); posList.add(-half); posList.add(0f)
    normList.add(0f); normList.add(-1f); normList.add(0f)
    uvList.add(0.5f); uvList.add(0.5f)
    val botStart = posList.size / 3
    for (i in 0..safeSegments) {
      val ang = (i.toFloat() / safeSegments) * 2f * PI.toFloat()
      val x = cos(ang); val z = sin(ang)
      posList.add(x * safeRadius); posList.add(-half); posList.add(z * safeRadius)
      normList.add(0f); normList.add(-1f); normList.add(0f)
      uvList.add(0.5f + x * 0.5f); uvList.add(0.5f + z * 0.5f)
    }
    for (i in 0 until safeSegments) {
      idxList.add(botCenter); idxList.add(botStart + i); idxList.add(botStart + i + 1)
    }

    return MeshPrimitive(
      positions = posList.toFloatArray(),
      normals = normList.toFloatArray(),
      uvs = uvList.toFloatArray(),
      indices = idxList.toIntArray(),
      materialId = materialId,
    )
  }

  fun createCone(radius: Float, height: Float, segments: Int, materialId: String? = null): MeshPrimitive {
    val safeRadius = safeDim(radius, 0.55f)
    val safeHeight = safeDim(height, 1.25f)
    val safeSegments = safeSegs(segments, 3)
    val half = safeHeight * 0.5f
    val posList = ArrayList<Float>()
    val normList = ArrayList<Float>()
    val uvList = ArrayList<Float>()
    val idxList = ArrayList<Int>()
    val slope = safeRadius / safeHeight

    for (i in 0 until safeSegments) {
      val a0 = (i.toFloat() / safeSegments) * 2f * PI.toFloat()
      val a1 = ((i + 1).toFloat() / safeSegments) * 2f * PI.toFloat()
      val mid = (a0 + a1) * 0.5f
      val nx = cos(mid); val nz = sin(mid)
      val nLen = kotlin.math.sqrt(nx * nx + slope * slope + nz * nz)
      val ux: Float
      val uy: Float
      val uz: Float
      if (nLen.isFinite() && nLen > 1e-6f) {
        ux = nx / nLen; uy = slope / nLen; uz = nz / nLen
      } else {
        ux = 0f; uy = 1f; uz = 0f
      }

      val base = posList.size / 3
      // Apex
      posList.add(0f); posList.add(half); posList.add(0f)
      normList.add(ux); normList.add(uy); normList.add(uz)
      uvList.add(0.5f); uvList.add(0f)
      // Base 0
      posList.add(cos(a0) * safeRadius); posList.add(-half); posList.add(sin(a0) * safeRadius)
      normList.add(ux); normList.add(uy); normList.add(uz)
      uvList.add(i.toFloat() / safeSegments); uvList.add(1f)
      // Base 1
      posList.add(cos(a1) * safeRadius); posList.add(-half); posList.add(sin(a1) * safeRadius)
      normList.add(ux); normList.add(uy); normList.add(uz)
      uvList.add((i + 1).toFloat() / safeSegments); uvList.add(1f)

      idxList.add(base); idxList.add(base + 2); idxList.add(base + 1)
    }

    val botCenter = posList.size / 3
    posList.add(0f); posList.add(-half); posList.add(0f)
    normList.add(0f); normList.add(-1f); normList.add(0f)
    uvList.add(0.5f); uvList.add(0.5f)
    val botStart = posList.size / 3
    for (i in 0..safeSegments) {
      val ang = (i.toFloat() / safeSegments) * 2f * PI.toFloat()
      posList.add(cos(ang) * safeRadius); posList.add(-half); posList.add(sin(ang) * safeRadius)
      normList.add(0f); normList.add(-1f); normList.add(0f)
      uvList.add(0.5f + cos(ang) * 0.5f); uvList.add(0.5f + sin(ang) * 0.5f)
    }
    for (i in 0 until safeSegments) {
      idxList.add(botCenter); idxList.add(botStart + i); idxList.add(botStart + i + 1)
    }

    return MeshPrimitive(
      positions = posList.toFloatArray(),
      normals = normList.toFloatArray(),
      uvs = uvList.toFloatArray(),
      indices = idxList.toIntArray(),
      materialId = materialId,
    )
  }

  fun createTorus(
    majorRadius: Float,
    minorRadius: Float,
    radialSegs: Int,
    tubularSegs: Int,
    materialId: String? = null,
  ): MeshPrimitive {
    val safeMajor = safeDim(majorRadius, 0.6f)
    val safeMinor = safeDim(minorRadius, 0.22f)
    val safeRadial = safeSegs(radialSegs, 3)
    val safeTubular = safeSegs(tubularSegs, 3)
    val posList = ArrayList<Float>()
    val normList = ArrayList<Float>()
    val uvList = ArrayList<Float>()
    val idxList = ArrayList<Int>()

    for (j in 0..safeRadial) {
      val v = (j.toFloat() / safeRadial) * 2f * PI.toFloat()
      val cosV = cos(v); val sinV = sin(v)
      for (i in 0..safeTubular) {
        val u = (i.toFloat() / safeTubular) * 2f * PI.toFloat()
        val cosU = cos(u); val sinU = sin(u)
        val x = (safeMajor + safeMinor * cosV) * cosU
        val y = safeMinor * sinV
        val z = (safeMajor + safeMinor * cosV) * sinU
        posList.add(x); posList.add(y); posList.add(z)
        normList.add(cosV * cosU); normList.add(sinV); normList.add(cosV * sinU)
        uvList.add(i.toFloat() / safeTubular); uvList.add(j.toFloat() / safeRadial)
      }
    }

    val stride = safeTubular + 1
    for (j in 0 until safeRadial) {
      for (i in 0 until safeTubular) {
        val a = j * stride + i
        val b = (j + 1) * stride + i
        val c = b + 1
        val d = a + 1
        idxList.add(a); idxList.add(b); idxList.add(d)
        idxList.add(b); idxList.add(c); idxList.add(d)
      }
    }

    return MeshPrimitive(
      positions = posList.toFloatArray(),
      normals = normList.toFloatArray(),
      uvs = uvList.toFloatArray(),
      indices = idxList.toIntArray(),
      materialId = materialId,
    )
  }

  fun createPlane(width: Float, depth: Float, materialId: String? = null): MeshPrimitive {
    val hw = safeDim(width, 2.4f) * 0.5f
    val hd = safeDim(depth, 2.4f) * 0.5f
    return MeshPrimitive(
      positions = floatArrayOf(
        -hw, 0f,  hd,
         hw, 0f,  hd,
         hw, 0f, -hd,
        -hw, 0f, -hd,
      ),
      normals = floatArrayOf(
        0f, 1f, 0f,
        0f, 1f, 0f,
        0f, 1f, 0f,
        0f, 1f, 0f,
      ),
      uvs = floatArrayOf(0f, 1f, 1f, 1f, 1f, 0f, 0f, 0f),
      indices = intArrayOf(0, 1, 2, 0, 2, 3),
      materialId = materialId,
    )
  }

  fun createDefaultScene(): SceneData {
    val cubeMat = MaterialData(
      id = "mat_default_cube",
      name = "Studio Clay",
      baseColor = floatArrayOf(0.76f, 0.78f, 0.82f, 1.0f),
      metallic = 0.12f,
      roughness = 0.42f,
    )
    val defaultCube = SceneObject(
      id = "obj_default_cube",
      name = "Cube",
      type = ObjectType.MESH,
      transform = Transform(position = Vec3(0f, 0.5f, 0f)),
      primitives = listOf(createCube(1.0f, cubeMat.id)),
      primitiveKind = PrimitiveKind.CUBE,
      materialId = cubeMat.id,
    )
    val cameraObj = SceneObject(
      id = "obj_default_camera",
      name = "Camera",
      type = ObjectType.CAMERA,
      transform = Transform(
        position = Vec3(3.4f, 2.3f, 4.2f),
        rotationDeg = Vec3(-22f, 39f, 0f),
      ),
      cameraSettings = CameraSettings(
        projection = CameraProjectionType.PERSPECTIVE,
        focalLengthMm = 35f,
        fovDeg = CameraSettings.fovFromFocalLength(35f),
        focusDistance = 5.6f,
        apertureFStop = 2.8f,
      ),
    )
    val keyLight = SceneObject(
      id = "obj_default_light",
      name = "Key Sun",
      type = ObjectType.LIGHT,
      transform = Transform(
        position = Vec3(3.4f, 4.8f, 2.8f),
        rotationDeg = Vec3(-48f, 38f, 0f),
      ),
      lightSettings = LightSettings(
        type = LightType.DIRECTIONAL,
        colorRgb = floatArrayOf(1.0f, 0.96f, 0.90f),
        intensity = 1.65f,
        castShadows = true,
      ),
    )
    return SceneData(
      objects = listOf(defaultCube, cameraObj, keyLight),
      materials = mapOf(cubeMat.id to cubeMat),
    )
  }
}
