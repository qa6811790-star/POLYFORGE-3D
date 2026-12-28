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

  fun createCube(size: Float = 1f, materialId: String? = null): MeshPrimitive {
    val h = size * 0.5f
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
    val posList = ArrayList<Float>((rings + 1) * (sectors + 1) * 3)
    val normList = ArrayList<Float>((rings + 1) * (sectors + 1) * 3)
    val uvList = ArrayList<Float>((rings + 1) * (sectors + 1) * 2)
    val idxList = ArrayList<Int>(rings * sectors * 6)

    for (r in 0..rings) {
      val v = r.toFloat() / rings
      val phi = v * PI.toFloat()
      val sinPhi = sin(phi)
      val cosPhi = cos(phi)
      for (s in 0..sectors) {
        val u = s.toFloat() / sectors
        val theta = u * 2f * PI.toFloat()
        val nx = cos(theta) * sinPhi
        val ny = cosPhi
        val nz = sin(theta) * sinPhi
        posList.add(nx * radius); posList.add(ny * radius); posList.add(nz * radius)
        normList.add(nx); normList.add(ny); normList.add(nz)
        uvList.add(u); uvList.add(v)
      }
    }

    val stride = sectors + 1
    for (r in 0 until rings) {
      for (s in 0 until sectors) {
        val a = r * stride + s
        val b = a + stride
        val c = b + 1
        val d = a + 1
        idxList.add(a); idxList.add(d); idxList.add(b)
        idxList.add(d); idxList.add(c); idxList.add(b)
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

  fun createCylinder(radius: Float, height: Float, segments: Int, materialId: String? = null): MeshPrimitive {
    val half = height * 0.5f
    val posList = ArrayList<Float>()
    val normList = ArrayList<Float>()
    val uvList = ArrayList<Float>()
    val idxList = ArrayList<Int>()

    // Side vertices
    for (i in 0..segments) {
      val u = i.toFloat() / segments
      val ang = u * 2f * PI.toFloat()
      val x = cos(ang)
      val z = sin(ang)
      posList.add(x * radius); posList.add(-half); posList.add(z * radius)
      normList.add(x); normList.add(0f); normList.add(z)
      uvList.add(u); uvList.add(1f)

      posList.add(x * radius); posList.add(half); posList.add(z * radius)
      normList.add(x); normList.add(0f); normList.add(z)
      uvList.add(u); uvList.add(0f)
    }
    for (i in 0 until segments) {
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
    for (i in 0..segments) {
      val ang = (i.toFloat() / segments) * 2f * PI.toFloat()
      val x = cos(ang); val z = sin(ang)
      posList.add(x * radius); posList.add(half); posList.add(z * radius)
      normList.add(0f); normList.add(1f); normList.add(0f)
      uvList.add(0.5f + x * 0.5f); uvList.add(0.5f + z * 0.5f)
    }
    for (i in 0 until segments) {
      idxList.add(topCenter); idxList.add(topStart + i + 1); idxList.add(topStart + i)
    }

    // Bottom cap
    val botCenter = posList.size / 3
    posList.add(0f); posList.add(-half); posList.add(0f)
    normList.add(0f); normList.add(-1f); normList.add(0f)
    uvList.add(0.5f); uvList.add(0.5f)
    val botStart = posList.size / 3
    for (i in 0..segments) {
      val ang = (i.toFloat() / segments) * 2f * PI.toFloat()
      val x = cos(ang); val z = sin(ang)
      posList.add(x * radius); posList.add(-half); posList.add(z * radius)
      normList.add(0f); normList.add(-1f); normList.add(0f)
      uvList.add(0.5f + x * 0.5f); uvList.add(0.5f + z * 0.5f)
    }
    for (i in 0 until segments) {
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
    val half = height * 0.5f
    val posList = ArrayList<Float>()
    val normList = ArrayList<Float>()
    val uvList = ArrayList<Float>()
    val idxList = ArrayList<Int>()
    val slope = radius / height

    for (i in 0 until segments) {
      val a0 = (i.toFloat() / segments) * 2f * PI.toFloat()
      val a1 = ((i + 1).toFloat() / segments) * 2f * PI.toFloat()
      val mid = (a0 + a1) * 0.5f
      val nx = cos(mid); val nz = sin(mid)
      val nLen = kotlin.math.sqrt(nx * nx + slope * slope + nz * nz)
      val ux = nx / nLen; val uy = slope / nLen; val uz = nz / nLen

      val base = posList.size / 3
      // Apex
      posList.add(0f); posList.add(half); posList.add(0f)
      normList.add(ux); normList.add(uy); normList.add(uz)
      uvList.add(0.5f); uvList.add(0f)
      // Base 0
      posList.add(cos(a0) * radius); posList.add(-half); posList.add(sin(a0) * radius)
      normList.add(ux); normList.add(uy); normList.add(uz)
      uvList.add(i.toFloat() / segments); uvList.add(1f)
      // Base 1
      posList.add(cos(a1) * radius); posList.add(-half); posList.add(sin(a1) * radius)
      normList.add(ux); normList.add(uy); normList.add(uz)
      uvList.add((i + 1).toFloat() / segments); uvList.add(1f)

      idxList.add(base); idxList.add(base + 2); idxList.add(base + 1)
    }

    val botCenter = posList.size / 3
    posList.add(0f); posList.add(-half); posList.add(0f)
    normList.add(0f); normList.add(-1f); normList.add(0f)
    uvList.add(0.5f); uvList.add(0.5f)
    val botStart = posList.size / 3
    for (i in 0..segments) {
      val ang = (i.toFloat() / segments) * 2f * PI.toFloat()
      posList.add(cos(ang) * radius); posList.add(-half); posList.add(sin(ang) * radius)
      normList.add(0f); normList.add(-1f); normList.add(0f)
      uvList.add(0.5f + cos(ang) * 0.5f); uvList.add(0.5f + sin(ang) * 0.5f)
    }
    for (i in 0 until segments) {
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
    val posList = ArrayList<Float>()
    val normList = ArrayList<Float>()
    val uvList = ArrayList<Float>()
    val idxList = ArrayList<Int>()

    for (j in 0..radialSegs) {
      val v = (j.toFloat() / radialSegs) * 2f * PI.toFloat()
      val cosV = cos(v); val sinV = sin(v)
      for (i in 0..tubularSegs) {
        val u = (i.toFloat() / tubularSegs) * 2f * PI.toFloat()
        val cosU = cos(u); val sinU = sin(u)
        val x = (majorRadius + minorRadius * cosV) * cosU
        val y = minorRadius * sinV
        val z = (majorRadius + minorRadius * cosV) * sinU
        posList.add(x); posList.add(y); posList.add(z)
        normList.add(cosV * cosU); normList.add(sinV); normList.add(cosV * sinU)
        uvList.add(i.toFloat() / tubularSegs); uvList.add(j.toFloat() / radialSegs)
      }
    }

    val stride = tubularSegs + 1
    for (j in 0 until radialSegs) {
      for (i in 0 until tubularSegs) {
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
    val hw = width * 0.5f
    val hd = depth * 0.5f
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
