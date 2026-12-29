package com.example.engine.workspace

import android.content.Context
import com.example.engine.scene.ShadingMode
import org.json.JSONObject
import java.io.File

/**
 * Step 24 — Blender-inspired Workspace tabs. Every tab connects to real POLYFORGE modules.
 */
enum class WorkspaceType(val label: String, val shortLabel: String) {
  LAYOUT("Layout", "Layout"),
  MODELING("Modeling", "Model"),
  SCULPTING("Sculpting", "Sculpt"),
  UV_EDITING("UV Editing", "UV"),
  SHADING("Shading", "Shade"),
  ANIMATION("Animation", "Anim"),
  RIGGING("Rigging", "Rig"),
  RENDERING("Rendering", "Render"),
  COMPOSITING("Compositing", "Comp"),
  VIDEO_EDITING("Video Editing", "Video"),
}

/**
 * Step 27 — Real embeddable Multi-Editor panel types.
 */
enum class EditorType(val label: String, val shortLabel: String) {
  VIEWPORT_3D("3D Viewport", "3D View"),
  OUTLINER("Outliner", "Outliner"),
  PROPERTIES("Properties", "Props"),
  TIMELINE("Timeline", "Timeline"),
  SHADER_EDITOR("Shader Editor", "Shader"),
  NODE_EDITOR("Node Editor", "Nodes"),
  UV_EDITOR("UV Editor", "UV"),
  IMAGE_EDITOR("Image Editor", "Image"),
  GRAPH_EDITOR("Graph Editor", "Graph"),
  VIDEO_SEQUENCER("Video Sequencer", "VSE"),
}

enum class SplitOrientation {
  HORIZONTAL, // Left | Right (best for tablets / landscape)
  VERTICAL,   // Top / Bottom (best for phones / portrait)
}

enum class PropertiesSubTab(val label: String) {
  TRANSFORM("Xform"),
  OBJECT("Obj"),
  MATERIAL("Mat"),
  MODIFIERS("Mod"),
  IMAGE("Img"),
  VISIBILITY("Vis"),
  RENDER("Render"),
}

data class WorkspaceLayoutConfig(
  val workspace: WorkspaceType,
  val primaryEditor: EditorType = EditorType.VIEWPORT_3D,
  val secondaryEditor: EditorType? = null,
  val splitOrientation: SplitOrientation = SplitOrientation.VERTICAL,
  val splitFraction: Float = 0.58f,
  val secondaryCollapsed: Boolean = false,
  val maximizedEditor: EditorType? = null,
  val shadingMode: ShadingMode = ShadingMode.MATERIAL,
  val showBottomTimeline: Boolean = false,
  val propertiesSubTab: PropertiesSubTab = PropertiesSubTab.TRANSFORM,
  val leftToolbarVisible: Boolean = true,
  val rightPanelVisible: Boolean = true,
  val rightPanelWidthDp: Float = 276f,
  val timelineHeightDp: Float = 176f,
)

/**
 * Persistent Workspace & Multi-Editor Layout Manager shared across the entire app.
 */
object WorkspaceManager {
  private const val CONFIG_FILE = "workspace_layouts_v1.json"

  fun defaultConfig(workspace: WorkspaceType, isWideScreen: Boolean = false): WorkspaceLayoutConfig {
    val splitDir = if (isWideScreen) SplitOrientation.HORIZONTAL else SplitOrientation.VERTICAL
    return when (workspace) {
      WorkspaceType.LAYOUT -> WorkspaceLayoutConfig(
        workspace = workspace,
        primaryEditor = EditorType.VIEWPORT_3D,
        secondaryEditor = if (isWideScreen) EditorType.OUTLINER else null,
        splitOrientation = SplitOrientation.HORIZONTAL,
        splitFraction = if (isWideScreen) 0.72f else 0.62f,
        shadingMode = ShadingMode.MATERIAL,
        showBottomTimeline = false,
        propertiesSubTab = PropertiesSubTab.TRANSFORM,
      )
      WorkspaceType.MODELING -> WorkspaceLayoutConfig(
        workspace = workspace,
        primaryEditor = EditorType.VIEWPORT_3D,
        secondaryEditor = EditorType.PROPERTIES,
        splitOrientation = splitDir,
        splitFraction = if (isWideScreen) 0.66f else 0.56f,
        shadingMode = ShadingMode.SOLID,
        showBottomTimeline = false,
        propertiesSubTab = PropertiesSubTab.MODIFIERS,
      )
      WorkspaceType.SCULPTING -> WorkspaceLayoutConfig(
        workspace = workspace,
        primaryEditor = EditorType.VIEWPORT_3D,
        secondaryEditor = null,
        splitOrientation = splitDir,
        splitFraction = 0.65f,
        shadingMode = ShadingMode.SOLID,
        showBottomTimeline = false,
        propertiesSubTab = PropertiesSubTab.OBJECT,
      )
      WorkspaceType.UV_EDITING -> WorkspaceLayoutConfig(
        workspace = workspace,
        primaryEditor = EditorType.VIEWPORT_3D,
        secondaryEditor = EditorType.UV_EDITOR,
        splitOrientation = splitDir,
        splitFraction = 0.52f,
        shadingMode = ShadingMode.MATERIAL,
        showBottomTimeline = false,
        propertiesSubTab = PropertiesSubTab.IMAGE,
      )
      WorkspaceType.SHADING -> WorkspaceLayoutConfig(
        workspace = workspace,
        primaryEditor = EditorType.VIEWPORT_3D,
        secondaryEditor = EditorType.SHADER_EDITOR,
        splitOrientation = splitDir,
        splitFraction = if (isWideScreen) 0.58f else 0.50f,
        shadingMode = ShadingMode.MATERIAL,
        showBottomTimeline = false,
        propertiesSubTab = PropertiesSubTab.MATERIAL,
      )
      WorkspaceType.ANIMATION -> WorkspaceLayoutConfig(
        workspace = workspace,
        primaryEditor = EditorType.VIEWPORT_3D,
        secondaryEditor = EditorType.GRAPH_EDITOR,
        splitOrientation = SplitOrientation.VERTICAL,
        splitFraction = 0.58f,
        shadingMode = ShadingMode.MATERIAL,
        showBottomTimeline = true,
        propertiesSubTab = PropertiesSubTab.TRANSFORM,
      )
      WorkspaceType.RIGGING -> WorkspaceLayoutConfig(
        workspace = workspace,
        primaryEditor = EditorType.VIEWPORT_3D,
        secondaryEditor = EditorType.OUTLINER,
        splitOrientation = splitDir,
        splitFraction = if (isWideScreen) 0.66f else 0.58f,
        shadingMode = ShadingMode.SOLID,
        showBottomTimeline = true,
        propertiesSubTab = PropertiesSubTab.OBJECT,
      )
      WorkspaceType.RENDERING -> WorkspaceLayoutConfig(
        workspace = workspace,
        primaryEditor = EditorType.VIEWPORT_3D,
        secondaryEditor = EditorType.PROPERTIES,
        splitOrientation = splitDir,
        splitFraction = if (isWideScreen) 0.66f else 0.56f,
        shadingMode = ShadingMode.RENDERED,
        showBottomTimeline = false,
        propertiesSubTab = PropertiesSubTab.RENDER,
      )
      WorkspaceType.COMPOSITING -> WorkspaceLayoutConfig(
        workspace = workspace,
        primaryEditor = EditorType.VIEWPORT_3D,
        secondaryEditor = EditorType.IMAGE_EDITOR,
        splitOrientation = splitDir,
        splitFraction = 0.55f,
        shadingMode = ShadingMode.RENDERED,
        showBottomTimeline = false,
        propertiesSubTab = PropertiesSubTab.RENDER,
      )
      WorkspaceType.VIDEO_EDITING -> WorkspaceLayoutConfig(
        workspace = workspace,
        primaryEditor = EditorType.VIEWPORT_3D,
        secondaryEditor = EditorType.TIMELINE,
        splitOrientation = SplitOrientation.VERTICAL,
        splitFraction = 0.56f,
        shadingMode = ShadingMode.MATERIAL,
        showBottomTimeline = true,
        propertiesSubTab = PropertiesSubTab.RENDER,
      )
    }
  }

  fun allDefaults(isWideScreen: Boolean = false): Map<WorkspaceType, WorkspaceLayoutConfig> =
    WorkspaceType.entries.associateWith { defaultConfig(it, isWideScreen) }

  fun serialize(active: WorkspaceType, configs: Map<WorkspaceType, WorkspaceLayoutConfig>): String {
    val root = JSONObject()
    root.put("version", 1)
    root.put("activeWorkspace", active.name)
    val mapObj = JSONObject()
    configs.forEach { (ws, cfg) ->
      mapObj.put(
        ws.name,
        JSONObject().apply {
          put("primaryEditor", cfg.primaryEditor.name)
          put("secondaryEditor", cfg.secondaryEditor?.name ?: JSONObject.NULL)
          put("splitOrientation", cfg.splitOrientation.name)
          put("splitFraction", cfg.splitFraction.coerceIn(0.22f, 0.78f).toDouble())
          put("secondaryCollapsed", cfg.secondaryCollapsed)
          put("maximizedEditor", cfg.maximizedEditor?.name ?: JSONObject.NULL)
          put("shadingMode", cfg.shadingMode.name)
          put("showBottomTimeline", cfg.showBottomTimeline)
          put("propertiesSubTab", cfg.propertiesSubTab.name)
          put("leftToolbarVisible", cfg.leftToolbarVisible)
          put("rightPanelVisible", cfg.rightPanelVisible)
          put("rightPanelWidthDp", cfg.rightPanelWidthDp.coerceIn(190f, 440f).toDouble())
          put("timelineHeightDp", cfg.timelineHeightDp.coerceIn(110f, 340f).toDouble())
        },
      )
    }
    root.put("configs", mapObj)
    return root.toString()
  }

  fun deserialize(raw: String, isWideScreen: Boolean = false): Pair<WorkspaceType, Map<WorkspaceType, WorkspaceLayoutConfig>>? = runCatching {
    val root = JSONObject(raw)
    val active = WorkspaceType.entries.firstOrNull { it.name == root.optString("activeWorkspace") }
      ?: WorkspaceType.LAYOUT
    val defaults = allDefaults(isWideScreen).toMutableMap()
    val mapObj = root.optJSONObject("configs")
    if (mapObj != null) {
      for (ws in WorkspaceType.entries) {
        val o = mapObj.optJSONObject(ws.name) ?: continue
        val def = defaults[ws] ?: defaultConfig(ws, isWideScreen)
        val primary = EditorType.entries.firstOrNull { it.name == o.optString("primaryEditor") } ?: def.primaryEditor
        val secRaw = if (o.isNull("secondaryEditor")) null else o.optString("secondaryEditor")
        val secondary = secRaw?.let { name -> EditorType.entries.firstOrNull { it.name == name } }
        val orient = SplitOrientation.entries.firstOrNull { it.name == o.optString("splitOrientation") } ?: def.splitOrientation
        val frac = o.optDouble("splitFraction", def.splitFraction.toDouble()).toFloat().coerceIn(0.22f, 0.78f)
        val collapsed = o.optBoolean("secondaryCollapsed", false)
        val maxRaw = if (o.isNull("maximizedEditor")) null else o.optString("maximizedEditor")
        val maxEd = maxRaw?.let { name -> EditorType.entries.firstOrNull { it.name == name } }
        val shade = ShadingMode.entries.firstOrNull { it.name == o.optString("shadingMode") } ?: def.shadingMode
        val showTl = o.optBoolean("showBottomTimeline", def.showBottomTimeline)
        val propTab = PropertiesSubTab.entries.firstOrNull { it.name == o.optString("propertiesSubTab") } ?: def.propertiesSubTab
        val leftVis = o.optBoolean("leftToolbarVisible", def.leftToolbarVisible)
        val rightVis = o.optBoolean("rightPanelVisible", def.rightPanelVisible)
        val rightW = o.optDouble("rightPanelWidthDp", def.rightPanelWidthDp.toDouble()).toFloat().coerceIn(190f, 440f)
        val tlH = o.optDouble("timelineHeightDp", def.timelineHeightDp.toDouble()).toFloat().coerceIn(110f, 340f)
        defaults[ws] = WorkspaceLayoutConfig(
          workspace = ws,
          primaryEditor = primary,
          secondaryEditor = secondary,
          splitOrientation = orient,
          splitFraction = frac,
          secondaryCollapsed = collapsed,
          maximizedEditor = maxEd,
          shadingMode = shade,
          showBottomTimeline = showTl,
          propertiesSubTab = propTab,
          leftToolbarVisible = leftVis,
          rightPanelVisible = rightVis,
          rightPanelWidthDp = rightW,
          timelineHeightDp = tlH,
        )
      }
    }
    active to defaults
  }.getOrNull()

  fun saveToStorage(context: Context, active: WorkspaceType, configs: Map<WorkspaceType, WorkspaceLayoutConfig>): Boolean =
    runCatching {
      val file = File(context.filesDir, CONFIG_FILE)
      file.writeText(serialize(active, configs), Charsets.UTF_8)
      true
    }.getOrDefault(false)

  fun loadFromStorage(context: Context, isWideScreen: Boolean = false): Pair<WorkspaceType, Map<WorkspaceType, WorkspaceLayoutConfig>> {
    val file = File(context.filesDir, CONFIG_FILE)
    if (!file.exists()) return WorkspaceType.LAYOUT to allDefaults(isWideScreen)
    val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return WorkspaceType.LAYOUT to allDefaults(isWideScreen)
    return deserialize(text, isWideScreen) ?: (WorkspaceType.LAYOUT to allDefaults(isWideScreen))
  }

  private fun namedLayoutsDir(context: Context): File = File(context.filesDir, "workspace_presets").apply { mkdirs() }

  private fun safePresetFile(context: Context, name: String): File {
    val safe = name.replace(Regex("[^a-zA-Z0-9_-]"), "_").trim('_').ifBlank { "layout" }
    return File(namedLayoutsDir(context), "$safe.layout.json")
  }

  fun saveNamedLayout(context: Context, name: String, active: WorkspaceType, configs: Map<WorkspaceType, WorkspaceLayoutConfig>): Boolean =
    runCatching {
      val target = safePresetFile(context, name)
      val json = JSONObject(serialize(active, configs)).apply { put("presetName", name.trim().ifBlank { "Layout" }) }
      target.writeText(json.toString(), Charsets.UTF_8)
      true
    }.getOrDefault(false)

  fun listNamedLayouts(context: Context): List<String> =
    namedLayoutsDir(context)
      .listFiles { f -> f.name.endsWith(".layout.json") }
      ?.mapNotNull { file ->
        runCatching { JSONObject(file.readText(Charsets.UTF_8)).optString("presetName").ifBlank { file.name.removeSuffix(".layout.json") } }.getOrNull()
      }
      ?.sorted()
      ?: emptyList()

  fun loadNamedLayout(context: Context, name: String, isWideScreen: Boolean = false): Pair<WorkspaceType, Map<WorkspaceType, WorkspaceLayoutConfig>>? =
    runCatching {
      val target = safePresetFile(context, name)
      if (!target.exists()) return null
      deserialize(target.readText(Charsets.UTF_8), isWideScreen)
    }.getOrNull()

  fun deleteNamedLayout(context: Context, name: String): Boolean =
    runCatching { safePresetFile(context, name).delete() }.getOrDefault(false)

  fun clearStorage(context: Context) {
    runCatching { File(context.filesDir, CONFIG_FILE).delete() }
  }
}
