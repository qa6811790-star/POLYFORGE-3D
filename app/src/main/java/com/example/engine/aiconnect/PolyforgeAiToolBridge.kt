package com.example.engine.aiconnect

import org.json.JSONObject
import java.util.Locale

/**
 * Controlled, strictly whitelisted tool-calling bridge between AI Connect Hub
 * and POLYFORGE Studio operations.
 *
 * - Only approved tool names can ever be parsed into proposals.
 * - Destructive actions (delete_object) are flagged so the UI requires explicit confirmation.
 * - Every proposal carries a human-readable execution preview before anything touches the scene.
 */
object PolyforgeAiToolBridge {

  private val ALLOWED_TOOLS = setOf(
    "create_primitive",
    "transform_object",
    "create_material",
    "assign_material",
    "add_camera",
    "set_camera",
    "add_light",
    "add_keyframe",
    "create_scene",
    "rename_object",
    "duplicate_object",
    "delete_object",
    "list_assets",
  )

  private val DESTRUCTIVE_TOOLS = setOf("delete_object")

  fun buildSystemPrompt(sceneSummary: String): String = """
    You are the AI Assistant inside POLYFORGE, a mobile 3D modeling, animation, and rendering studio.
    Current scene summary: $sceneSummary

    When the user asks you to perform a 3D action inside POLYFORGE, include one or more fenced JSON blocks using the tag `polyforge_tool`.
    Only emit tools from this exact allowlist:
    - create_primitive: {"tool":"create_primitive","kind":"CUBE|SPHERE|CYLINDER|CONE|TORUS|PLANE","name":"OptionalName"}
    - transform_object: {"tool":"transform_object","target":"ObjectNameOrId","pos":[x,y,z],"rot":[rx,ry,rz],"scale":[sx,sy,sz]}
    - create_material: {"tool":"create_material","name":"MatName","color":"#RRGGBB","metallic":0.2,"roughness":0.4}
    - assign_material: {"tool":"assign_material","target":"ObjectNameOrId","materialName":"MatName"}
    - add_camera: {"tool":"add_camera","name":"CamName","focalLengthMm":50,"pos":[x,y,z],"rot":[rx,ry,rz]}
    - set_camera: {"tool":"set_camera","target":"CameraName","focalLengthMm":35,"pos":[x,y,z],"rot":[rx,ry,rz]}
    - add_light: {"tool":"add_light","lightType":"POINT|DIRECTIONAL|SPOT|AREA","intensity":1.5,"color":"#FFFFFF","pos":[x,y,z]}
    - add_keyframe: {"tool":"add_keyframe","target":"ObjectNameOrId","frame":0}
    - create_scene: {"tool":"create_scene","name":"SceneName"}
    - rename_object: {"tool":"rename_object","target":"OldNameOrId","newName":"NewName"}
    - duplicate_object: {"tool":"duplicate_object","target":"ObjectNameOrId"}
    - delete_object: {"tool":"delete_object","target":"ObjectNameOrId"}  (requires explicit user confirmation)
    - list_assets: {"tool":"list_assets"}

    Format example:
    ```polyforge_tool
    {"tool":"create_primitive","kind":"SPHERE","name":"HeroSphere"}
    ```
    Always explain what the tool will do concisely. Never invent unsupported tools.
  """.trimIndent()

  /**
   * Extracts strictly whitelisted tool proposals from an AI response text.
   * Any unknown tool name or malformed JSON block is safely ignored.
   */
  fun parseToolProposals(responseText: String): List<AiToolProposal> {
    val proposals = mutableListOf<AiToolProposal>()
    val regex = Regex("```polyforge_tool\\s*\\n([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
    regex.findAll(responseText).forEach { match ->
      val raw = match.groupValues[1].trim()
      val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return@forEach
      val toolName = obj.optString("tool").trim().lowercase(Locale.US)
      if (toolName !in ALLOWED_TOOLS) return@forEach
      proposals.add(buildProposal(toolName, obj))
    }
    return proposals
  }

  private fun buildProposal(toolName: String, obj: JSONObject): AiToolProposal {
    val isDestructive = toolName in DESTRUCTIVE_TOOLS
    return when (toolName) {
      "create_primitive" -> {
        val kind = obj.optString("kind", "CUBE").uppercase(Locale.US)
        val name = obj.optString("name", kind.lowercase(Locale.US).replaceFirstChar { it.uppercase() })
        AiToolProposal(
          toolName = toolName,
          category = AiToolCategory.OBJECT_CREATION,
          title = "Create $kind",
          previewSummary = "Add a new $kind mesh named '$name' to the active scene.",
          paramsJson = obj.toString(),
        )
      }
      "transform_object" -> {
        val target = obj.optString("target", "Selected")
        val parts = mutableListOf<String>()
        if (obj.has("pos")) parts.add("pos=${obj.optJSONArray("pos")}")
        if (obj.has("rot")) parts.add("rot=${obj.optJSONArray("rot")}")
        if (obj.has("scale")) parts.add("scale=${obj.optJSONArray("scale")}")
        AiToolProposal(
          toolName = toolName,
          category = AiToolCategory.TRANSFORM,
          title = "Transform $target",
          previewSummary = "Update '$target': ${parts.joinToString(", ").ifEmpty { "transform" }}.",
          paramsJson = obj.toString(),
        )
      }
      "create_material" -> {
        val name = obj.optString("name", "AI Material")
        val color = obj.optString("color", "#00D4E6")
        val metal = obj.optDouble("metallic", 0.2)
        val rough = obj.optDouble("roughness", 0.4)
        AiToolProposal(
          toolName = toolName,
          category = AiToolCategory.MATERIAL,
          title = "Create Material '$name'",
          previewSummary = String.format(Locale.US, "Color %s • Metallic %.2f • Roughness %.2f", color, metal, rough),
          paramsJson = obj.toString(),
        )
      }
      "assign_material" -> {
        val target = obj.optString("target", "Selected")
        val mat = obj.optString("materialName", "Active")
        AiToolProposal(
          toolName = toolName,
          category = AiToolCategory.TEXTURE,
          title = "Assign Material",
          previewSummary = "Assign '$mat' to '$target'.",
          paramsJson = obj.toString(),
        )
      }
      "add_camera" -> {
        val name = obj.optString("name", "AI Camera")
        val fl = obj.optDouble("focalLengthMm", 50.0)
        AiToolProposal(
          toolName = toolName,
          category = AiToolCategory.CAMERA,
          title = "Add Camera '$name'",
          previewSummary = String.format(Locale.US, "Create camera with %.0fmm lens.", fl),
          paramsJson = obj.toString(),
        )
      }
      "set_camera" -> {
        val target = obj.optString("target", "Active Camera")
        AiToolProposal(
          toolName = toolName,
          category = AiToolCategory.CAMERA,
          title = "Position Camera",
          previewSummary = "Adjust camera '$target' transform and lens settings.",
          paramsJson = obj.toString(),
        )
      }
      "add_light" -> {
        val type = obj.optString("lightType", "POINT").uppercase(Locale.US)
        val intensity = obj.optDouble("intensity", 1.5)
        AiToolProposal(
          toolName = toolName,
          category = AiToolCategory.LIGHTING,
          title = "Add $type Light",
          previewSummary = String.format(Locale.US, "Add %s light (intensity %.2f).", type, intensity),
          paramsJson = obj.toString(),
        )
      }
      "add_keyframe" -> {
        val frame = obj.optInt("frame", 0)
        val target = obj.optString("target", "Selected")
        AiToolProposal(
          toolName = toolName,
          category = AiToolCategory.ANIMATION,
          title = "Add Keyframe @ f$frame",
          previewSummary = "Record transform keyframe for '$target' at frame $frame.",
          paramsJson = obj.toString(),
        )
      }
      "create_scene" -> {
        val name = obj.optString("name", "New Scene")
        AiToolProposal(
          toolName = toolName,
          category = AiToolCategory.SCENE,
          title = "Create Scene '$name'",
          previewSummary = "Add a new scene slot named '$name' to the project.",
          paramsJson = obj.toString(),
        )
      }
      "rename_object" -> {
        val target = obj.optString("target", "Selected")
        val next = obj.optString("newName", "Renamed")
        AiToolProposal(
          toolName = toolName,
          category = AiToolCategory.SCENE,
          title = "Rename Object",
          previewSummary = "Rename '$target' → '$next'.",
          paramsJson = obj.toString(),
        )
      }
      "duplicate_object" -> {
        val target = obj.optString("target", "Selected")
        AiToolProposal(
          toolName = toolName,
          category = AiToolCategory.SCENE,
          title = "Duplicate '$target'",
          previewSummary = "Create a duplicate copy of '$target'.",
          paramsJson = obj.toString(),
        )
      }
      "delete_object" -> {
        val target = obj.optString("target", "Selected")
        AiToolProposal(
          toolName = toolName,
          category = AiToolCategory.SCENE,
          title = "Delete '$target'",
          previewSummary = "Removes '$target' from the active scene (undoable).",
          paramsJson = obj.toString(),
          isDestructive = isDestructive,
        )
      }
      else -> AiToolProposal(
        toolName = toolName,
        category = AiToolCategory.ASSET_LIBRARY,
        title = "List Asset Library",
        previewSummary = "Browse saved assets inside the local POLYFORGE library.",
        paramsJson = obj.toString(),
      )
    }
  }

  /** Strips raw ```polyforge_tool``` blocks for cleaner readable chat text when proposals are shown as cards. */
  fun stripToolBlocksForDisplay(text: String): String =
    text.replace(Regex("```polyforge_tool[\\s\\S]*?```", RegexOption.IGNORE_CASE), "").trim().ifBlank { text }

  /** Parses `#RRGGBB` hex string safely to normalized RGB float triple (0..1). */
  fun parseHexColorRgb(hex: String): FloatArray {
    val clean = hex.trim().removePrefix("#")
    if (clean.length != 6) return floatArrayOf(0f, 0.83f, 0.90f, 1f)
    return runCatching {
      val r = clean.substring(0, 2).toInt(16) / 255f
      val g = clean.substring(2, 4).toInt(16) / 255f
      val b = clean.substring(4, 6).toInt(16) / 255f
      floatArrayOf(r, g, b, 1f)
    }.getOrDefault(floatArrayOf(0f, 0.83f, 0.90f, 1f))
  }
}
