package com.example.engine.universal.importers

import com.example.engine.universal.ImportOptions
import com.example.engine.universal.ImportValidationEngine
import com.example.engine.universal.IntermediateMaterial
import com.example.engine.universal.IntermediateMesh
import com.example.engine.universal.IntermediateScene
import kotlinx.coroutines.CancellationException

/**
 * Real AutoCAD ASCII DXF importer for 3D mesh entities (3DFACE and 3D POLYLINE/polyface meshes).
 * Explicitly warns when non-mesh drafting entities (LINE/NURBS/3DSOLID) are skipped.
 */
object DxfImporter {
  private val aciPalette = mapOf(
    1 to floatArrayOf(1f, 0f, 0f, 1f),
    2 to floatArrayOf(1f, 1f, 0f, 1f),
    3 to floatArrayOf(0f, 1f, 0f, 1f),
    4 to floatArrayOf(0f, 1f, 1f, 1f),
    5 to floatArrayOf(0f, 0f, 1f, 1f),
    6 to floatArrayOf(1f, 0f, 1f, 1f),
    7 to floatArrayOf(0.88f, 0.88f, 0.9f, 1f),
    8 to floatArrayOf(0.5f, 0.5f, 0.5f, 1f),
    9 to floatArrayOf(0.75f, 0.75f, 0.75f, 1f),
    30 to floatArrayOf(1f, 0.5f, 0f, 1f),
  )

  fun parse(
    bytes: ByteArray,
    options: ImportOptions,
    isCancelled: () -> Boolean = { false },
  ): IntermediateScene {
    val lines = String(bytes, Charsets.UTF_8).lineSequence().map { it.trim() }.toList()
    if (lines.size < 6) return IntermediateScene(emptyList(), warnings = listOf("DXF file is too short or invalid."))

    class LayerBucket(val name: String, val colorIndex: Int) {
      val pos = ArrayList<Float>()
      val idx = ArrayList<Int>()
    }
    val layers = LinkedHashMap<String, LayerBucket>()
    var skippedDraftingEntities = 0
    var inEntities = false
    var i = 0

    fun getLayer(name: String, aci: Int): LayerBucket =
      layers.getOrPut(name) { LayerBucket(name.ifBlank { "0" }, aci) }

    fun addTri(b: LayerBucket, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float) {
      if ((b.pos.size / 3) + 3 > options.maxVerticesPerMesh) return
      val base = b.pos.size / 3
      // Convert CAD Z-up to Y-up
      b.pos.add(x0); b.pos.add(z0); b.pos.add(-y0)
      b.pos.add(x1); b.pos.add(z1); b.pos.add(-y1)
      b.pos.add(x2); b.pos.add(z2); b.pos.add(-y2)
      b.idx.add(base); b.idx.add(base + 1); b.idx.add(base + 2)
    }

    while (i + 1 < lines.size) {
      if ((i and 0x7FF) == 0 && isCancelled()) throw CancellationException("Import cancelled")
      val code = lines[i].toIntOrNull()
      val value = lines[i + 1]
      i += 2
      if (code == 2 && value == "ENTITIES") {
        inEntities = true
        continue
      }
      if (!inEntities) continue
      if (code == 0 && value == "ENDSEC") break
      if (code != 0) continue

      when (value) {
        "3DFACE" -> {
          val pts = Array(4) { FloatArray(3) }
          var layer = "0"
          var aci = 7
          while (i + 1 < lines.size) {
            val c = lines[i].toIntOrNull() ?: break
            val v = lines[i + 1]
            if (c == 0) break
            i += 2
            when (c) {
              8 -> layer = v
              62 -> aci = v.toIntOrNull() ?: 7
              10 -> pts[0][0] = ImportValidationEngine.parseFiniteFloat(v)
              20 -> pts[0][1] = ImportValidationEngine.parseFiniteFloat(v)
              30 -> pts[0][2] = ImportValidationEngine.parseFiniteFloat(v)
              11 -> pts[1][0] = ImportValidationEngine.parseFiniteFloat(v)
              21 -> pts[1][1] = ImportValidationEngine.parseFiniteFloat(v)
              31 -> pts[1][2] = ImportValidationEngine.parseFiniteFloat(v)
              12 -> pts[2][0] = ImportValidationEngine.parseFiniteFloat(v)
              22 -> pts[2][1] = ImportValidationEngine.parseFiniteFloat(v)
              32 -> pts[2][2] = ImportValidationEngine.parseFiniteFloat(v)
              13 -> pts[3][0] = ImportValidationEngine.parseFiniteFloat(v)
              23 -> pts[3][1] = ImportValidationEngine.parseFiniteFloat(v)
              33 -> pts[3][2] = ImportValidationEngine.parseFiniteFloat(v)
            }
          }
          val b = getLayer(layer, aci)
          addTri(b, pts[0][0], pts[0][1], pts[0][2], pts[1][0], pts[1][1], pts[1][2], pts[2][0], pts[2][1], pts[2][2])
          val sameAs2 = pts[3][0] == pts[2][0] && pts[3][1] == pts[2][1] && pts[3][2] == pts[2][2]
          if (!sameAs2) {
            addTri(b, pts[0][0], pts[0][1], pts[0][2], pts[2][0], pts[2][1], pts[2][2], pts[3][0], pts[3][1], pts[3][2])
          }
        }
        "POLYLINE" -> {
          var layer = "0"
          var aci = 7
          var flags = 0
          while (i + 1 < lines.size) {
            val c = lines[i].toIntOrNull() ?: break
            val v = lines[i + 1]
            if (c == 0) break
            i += 2
            when (c) {
              8 -> layer = v
              62 -> aci = v.toIntOrNull() ?: 7
              70 -> flags = v.toIntOrNull() ?: 0
            }
          }
          val isPolyface = (flags and 64) != 0
          if (!isPolyface) {
            skippedDraftingEntities++
            continue
          }
          val verts = ArrayList<FloatArray>()
          val faces = ArrayList<IntArray>()
          while (i + 1 < lines.size) {
            val c0 = lines[i].toIntOrNull() ?: break
            val v0 = lines[i + 1]
            if (c0 != 0) { i += 2; continue }
            i += 2
            if (v0 == "SEQEND") break
            if (v0 == "VERTEX") {
              var vx = 0f; var vy = 0f; var vz = 0f
              var vFlags = 0
              val fIdx = IntArray(4) { 0 }
              while (i + 1 < lines.size) {
                val c = lines[i].toIntOrNull() ?: break
                val v = lines[i + 1]
                if (c == 0) break
                i += 2
                when (c) {
                  10 -> vx = ImportValidationEngine.parseFiniteFloat(v)
                  20 -> vy = ImportValidationEngine.parseFiniteFloat(v)
                  30 -> vz = ImportValidationEngine.parseFiniteFloat(v)
                  70 -> vFlags = v.toIntOrNull() ?: 0
                  71 -> fIdx[0] = v.toIntOrNull() ?: 0
                  72 -> fIdx[1] = v.toIntOrNull() ?: 0
                  73 -> fIdx[2] = v.toIntOrNull() ?: 0
                  74 -> fIdx[3] = v.toIntOrNull() ?: 0
                }
              }
              if ((vFlags and 128) != 0 && (vFlags and 64) == 0) {
                faces.add(fIdx)
              } else {
                verts.add(floatArrayOf(vx, vy, vz))
              }
            }
          }
          val b = getLayer(layer, aci)
          for (f in faces) {
            val i0 = kotlin.math.abs(f[0]) - 1
            val i1 = kotlin.math.abs(f[1]) - 1
            val i2 = kotlin.math.abs(f[2]) - 1
            val i3 = kotlin.math.abs(f[3]) - 1
            if (i0 in verts.indices && i1 in verts.indices && i2 in verts.indices) {
              val p0 = verts[i0]; val p1 = verts[i1]; val p2 = verts[i2]
              addTri(b, p0[0], p0[1], p0[2], p1[0], p1[1], p1[2], p2[0], p2[1], p2[2])
              if (f[3] != 0 && i3 in verts.indices) {
                val p3 = verts[i3]
                addTri(b, p0[0], p0[1], p0[2], p2[0], p2[1], p2[2], p3[0], p3[1], p3[2])
              }
            }
          }
        }
        "LINE", "LWPOLYLINE", "ARC", "CIRCLE", "SPLINE", "3DSOLID", "SURFACE" -> skippedDraftingEntities++
      }
    }

    val materials = LinkedHashMap<String, IntermediateMaterial>()
    val meshes = ArrayList<IntermediateMesh>()
    for ((name, b) in layers) {
      if (b.idx.size < 3) continue
      val matKey = "dxf_layer_$name"
      materials[matKey] = IntermediateMaterial(
        key = matKey,
        name = "Layer_$name",
        baseColor = (aciPalette[b.colorIndex] ?: floatArrayOf(0.76f, 0.78f, 0.82f, 1f)).copyOf(),
        metallic = 0.25f,
        roughness = 0.45f,
      )
      meshes.add(IntermediateMesh(name = "DXF_$name", positions = b.pos.toFloatArray(), indices = b.idx.toIntArray(), materialKey = matKey))
    }

    val warnings = mutableListOf<String>()
    if (skippedDraftingEntities > 0) {
      warnings.add("Skipped $skippedDraftingEntities 2D drafting/solid DXF entity(ies); convert solids/NURBS to mesh (.glb/.stl) in FreeCAD.")
    }
    if (meshes.isEmpty()) {
      warnings.add("No 3DFACE or polyface mesh entities found in DXF.")
    }
    return IntermediateScene(meshes = meshes, materials = materials, warnings = warnings)
  }
}
