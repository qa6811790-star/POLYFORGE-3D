package com.example.engine.nexora

import org.json.JSONArray

/**
 * Authoritative AI Tool Catalog for POLYFORGE 3D NEXORA @CONNECT.
 * Covers all 7 categories (A–G). Every tool maps to a real POLYFORGE engine operation
 * or is explicitly marked `supported = false` (returning NOT_SUPPORTED).
 */
object NexoraToolCatalog {

  val tools: List<NexoraToolSpec> = listOf(
    // A. Scene Management
    NexoraToolSpec(
      name = "create_scene",
      category = NexoraToolCategory.SCENE,
      title = "Create Scene",
      description = "Creates a new scene slot in POLYFORGE and activates it.",
      requiredScope = NexoraPermissionScope.SCENE_EDIT,
      argumentsSchema = mapOf("name" to "string (optional)"),
    ),
    NexoraToolSpec(
      name = "delete_scene",
      category = NexoraToolCategory.SCENE,
      title = "Delete Scene",
      description = "Deletes a scene slot by ID or name (requires user confirmation).",
      requiredScope = NexoraPermissionScope.SCENE_EDIT,
      destructive = true,
      argumentsSchema = mapOf("sceneId" to "string (id or name)"),
    ),
    NexoraToolSpec(
      name = "list_objects",
      category = NexoraToolCategory.SCENE,
      title = "List Objects",
      description = "Lists all objects, lights, cameras, and materials in the active scene.",
      requiredScope = NexoraPermissionScope.READ_ONLY,
    ),
    NexoraToolSpec(
      name = "select_object",
      category = NexoraToolCategory.SCENE,
      title = "Select Object",
      description = "Selects an object in the active scene by ID or name.",
      requiredScope = NexoraPermissionScope.SCENE_EDIT,
      argumentsSchema = mapOf("target" to "string (id or name)"),
    ),
    NexoraToolSpec(
      name = "duplicate_object",
      category = NexoraToolCategory.SCENE,
      title = "Duplicate Object",
      description = "Duplicates the specified or currently selected scene object.",
      requiredScope = NexoraPermissionScope.SCENE_EDIT,
      argumentsSchema = mapOf("target" to "string (id, name, or 'selected')"),
    ),
    NexoraToolSpec(
      name = "delete_object",
      category = NexoraToolCategory.SCENE,
      title = "Delete Object",
      description = "Deletes an object from the active scene (requires user confirmation).",
      requiredScope = NexoraPermissionScope.SCENE_EDIT,
      destructive = true,
      argumentsSchema = mapOf("target" to "string (id, name, or 'selected')"),
    ),

    // B. Modeling
    NexoraToolSpec(
      name = "add_cube",
      category = NexoraToolCategory.MODELING,
      title = "Add Cube",
      description = "Adds a real UV-mapped Cube mesh to the active scene.",
      requiredScope = NexoraPermissionScope.MODELING,
      argumentsSchema = mapOf("name" to "string?", "position" to "[x,y,z]?"),
    ),
    NexoraToolSpec(
      name = "add_uv_sphere",
      category = NexoraToolCategory.MODELING,
      title = "Add UV Sphere",
      description = "Adds a real UV Sphere mesh to the active scene.",
      requiredScope = NexoraPermissionScope.MODELING,
      argumentsSchema = mapOf("name" to "string?", "position" to "[x,y,z]?"),
    ),
    NexoraToolSpec(
      name = "add_cylinder",
      category = NexoraToolCategory.MODELING,
      title = "Add Cylinder",
      description = "Adds a real Cylinder mesh to the active scene.",
      requiredScope = NexoraPermissionScope.MODELING,
      argumentsSchema = mapOf("name" to "string?", "position" to "[x,y,z]?"),
    ),
    NexoraToolSpec(
      name = "add_plane",
      category = NexoraToolCategory.MODELING,
      title = "Add Plane",
      description = "Adds a real Plane mesh to the active scene.",
      requiredScope = NexoraPermissionScope.MODELING,
      argumentsSchema = mapOf("name" to "string?", "position" to "[x,y,z]?"),
    ),
    NexoraToolSpec(
      name = "move_object",
      category = NexoraToolCategory.MODELING,
      title = "Move Object",
      description = "Moves an object to absolute [x,y,z] coordinates or by relative delta.",
      requiredScope = NexoraPermissionScope.MODELING,
      argumentsSchema = mapOf(
        "target" to "string (id, name, or 'selected')",
        "position" to "[x,y,z]?",
        "delta" to "[dx,dy,dz]?",
      ),
    ),
    NexoraToolSpec(
      name = "rotate_object",
      category = NexoraToolCategory.MODELING,
      title = "Rotate Object",
      description = "Sets Euler rotation [x,y,z] in degrees on an object.",
      requiredScope = NexoraPermissionScope.MODELING,
      argumentsSchema = mapOf(
        "target" to "string (id, name, or 'selected')",
        "rotationDeg" to "[x,y,z]",
      ),
    ),
    NexoraToolSpec(
      name = "scale_object",
      category = NexoraToolCategory.MODELING,
      title = "Scale Object",
      description = "Sets non-zero scale [x,y,z] on an object.",
      requiredScope = NexoraPermissionScope.MODELING,
      argumentsSchema = mapOf(
        "target" to "string (id, name, or 'selected')",
        "scale" to "[x,y,z]",
      ),
    ),
    NexoraToolSpec(
      name = "edit_mesh",
      category = NexoraToolCategory.MODELING,
      title = "Edit Mesh",
      description = "Applies a supported mesh edit operation (SUBDIVIDE, EXTRUDE_FACES, INSET_FACES, BEVEL_FACES, BOX_PROJECT_UV).",
      requiredScope = NexoraPermissionScope.MODELING,
      argumentsSchema = mapOf(
        "target" to "string (id, name, or 'selected')",
        "operation" to "SUBDIVIDE | EXTRUDE_FACES | INSET_FACES | BEVEL_FACES | BOX_PROJECT_UV",
        "amount" to "number? (0.01..1.0)",
      ),
    ),
    NexoraToolSpec(
      name = "apply_modifier",
      category = NexoraToolCategory.MODELING,
      title = "Apply Supported Modifier",
      description = "Applies a real mesh modifier (SUBDIVISION, BEVEL, MIRROR, SOLIDIFY, ARRAY).",
      requiredScope = NexoraPermissionScope.MODELING,
      argumentsSchema = mapOf(
        "target" to "string (id, name, or 'selected')",
        "modifier" to "SUBDIVISION | BEVEL | MIRROR | SOLIDIFY | ARRAY",
        "axis" to "X | Y | Z (for MIRROR)?",
      ),
    ),
    NexoraToolSpec(
      name = "boolean_csg_modifier",
      category = NexoraToolCategory.MODELING,
      title = "Boolean CSG Modifier",
      description = "Constructive Solid Geometry union/difference/intersect solver.",
      requiredScope = NexoraPermissionScope.MODELING,
      supported = false,
      unsupportedReason = "No CSG boolean solver is bundled in POLYFORGE 3D yet.",
    ),

    // C. Materials
    NexoraToolSpec(
      name = "create_material",
      category = NexoraToolCategory.MATERIALS,
      title = "Create Material",
      description = "Creates a new PBR MaterialData entry in the active scene.",
      requiredScope = NexoraPermissionScope.MATERIAL_LIGHTING,
      argumentsSchema = mapOf(
        "name" to "string",
        "baseColor" to "#RRGGBB?",
        "metallic" to "0..1?",
        "roughness" to "0.04..1?",
      ),
    ),
    NexoraToolSpec(
      name = "edit_material",
      category = NexoraToolCategory.MATERIALS,
      title = "Edit Material",
      description = "Renames or updates PBR properties of an existing material.",
      requiredScope = NexoraPermissionScope.MATERIAL_LIGHTING,
      argumentsSchema = mapOf(
        "material" to "string (id or name)",
        "name" to "string?",
        "baseColor" to "#RRGGBB?",
        "metallic" to "0..1?",
        "roughness" to "0.04..1?",
      ),
    ),
    NexoraToolSpec(
      name = "assign_material",
      category = NexoraToolCategory.MATERIALS,
      title = "Assign Material",
      description = "Assigns a material to the target mesh object.",
      requiredScope = NexoraPermissionScope.MATERIAL_LIGHTING,
      argumentsSchema = mapOf("target" to "string", "material" to "string (id or name)"),
    ),
    NexoraToolSpec(
      name = "update_material_properties",
      category = NexoraToolCategory.MATERIALS,
      title = "Update Material Properties",
      description = "Updates metallic, roughness, opacity, normalScale, or baseColor on a material.",
      requiredScope = NexoraPermissionScope.MATERIAL_LIGHTING,
      argumentsSchema = mapOf(
        "material" to "string (id or name)",
        "baseColor" to "#RRGGBB?",
        "metallic" to "0..1?",
        "roughness" to "0.04..1?",
        "opacity" to "0.05..1?",
        "normalScale" to "0..2?",
      ),
    ),

    // D. Lighting
    NexoraToolSpec(
      name = "add_light",
      category = NexoraToolCategory.LIGHTING,
      title = "Add Light",
      description = "Adds a POINT, DIRECTIONAL, SPOT, or AREA light to the scene.",
      requiredScope = NexoraPermissionScope.MATERIAL_LIGHTING,
      argumentsSchema = mapOf(
        "lightType" to "POINT | DIRECTIONAL | SPOT | AREA",
        "name" to "string?",
        "intensity" to "0..12?",
        "color" to "#RRGGBB?",
        "position" to "[x,y,z]?",
      ),
    ),
    NexoraToolSpec(
      name = "change_light_type",
      category = NexoraToolCategory.LIGHTING,
      title = "Change Light Type",
      description = "Changes an existing light's type.",
      requiredScope = NexoraPermissionScope.MATERIAL_LIGHTING,
      argumentsSchema = mapOf("target" to "string", "lightType" to "POINT | DIRECTIONAL | SPOT | AREA"),
    ),
    NexoraToolSpec(
      name = "adjust_light_intensity",
      category = NexoraToolCategory.LIGHTING,
      title = "Adjust Light Intensity",
      description = "Sets an existing light's intensity (0.0 to 12.0).",
      requiredScope = NexoraPermissionScope.MATERIAL_LIGHTING,
      argumentsSchema = mapOf("target" to "string", "intensity" to "0..12"),
    ),
    NexoraToolSpec(
      name = "change_light_color",
      category = NexoraToolCategory.LIGHTING,
      title = "Change Light Color",
      description = "Updates an existing light's RGB color from hex (#RRGGBB).",
      requiredScope = NexoraPermissionScope.MATERIAL_LIGHTING,
      argumentsSchema = mapOf("target" to "string", "color" to "#RRGGBB"),
    ),
    NexoraToolSpec(
      name = "position_light",
      category = NexoraToolCategory.LIGHTING,
      title = "Position Light",
      description = "Moves a light object to [x,y,z] world coordinates.",
      requiredScope = NexoraPermissionScope.MATERIAL_LIGHTING,
      argumentsSchema = mapOf("target" to "string", "position" to "[x,y,z]"),
    ),

    // E. Camera
    NexoraToolSpec(
      name = "create_camera",
      category = NexoraToolCategory.CAMERA,
      title = "Create Camera",
      description = "Adds a new camera object to the active scene.",
      requiredScope = NexoraPermissionScope.ANIMATION,
      argumentsSchema = mapOf("name" to "string?", "focalLengthMm" to "12..200?", "position" to "[x,y,z]?"),
    ),
    NexoraToolSpec(
      name = "set_camera_position",
      category = NexoraToolCategory.CAMERA,
      title = "Set Camera Position",
      description = "Moves a camera object to [x,y,z].",
      requiredScope = NexoraPermissionScope.ANIMATION,
      argumentsSchema = mapOf("target" to "string?", "position" to "[x,y,z]"),
    ),
    NexoraToolSpec(
      name = "set_camera_rotation",
      category = NexoraToolCategory.CAMERA,
      title = "Set Camera Rotation",
      description = "Rotates a camera object by Euler angles [x,y,z] degrees.",
      requiredScope = NexoraPermissionScope.ANIMATION,
      argumentsSchema = mapOf("target" to "string?", "rotationDeg" to "[x,y,z]"),
    ),
    NexoraToolSpec(
      name = "change_focal_length",
      category = NexoraToolCategory.CAMERA,
      title = "Change Focal Length",
      description = "Sets camera focal length (12–200 mm) and recomputes FOV.",
      requiredScope = NexoraPermissionScope.ANIMATION,
      argumentsSchema = mapOf("target" to "string?", "focalLengthMm" to "12..200"),
    ),
    NexoraToolSpec(
      name = "set_camera_active",
      category = NexoraToolCategory.CAMERA,
      title = "Set Camera Active",
      description = "Switches the active viewport/render camera.",
      requiredScope = NexoraPermissionScope.ANIMATION,
      argumentsSchema = mapOf("target" to "string (id or name)"),
    ),

    // F. Animation
    NexoraToolSpec(
      name = "create_keyframe",
      category = NexoraToolCategory.ANIMATION,
      title = "Create Keyframe",
      description = "Records a transform keyframe for an object at the specified frame.",
      requiredScope = NexoraPermissionScope.ANIMATION,
      argumentsSchema = mapOf("target" to "string?", "frame" to "int?"),
    ),
    NexoraToolSpec(
      name = "change_object_transform",
      category = NexoraToolCategory.ANIMATION,
      title = "Change Object Transform",
      description = "Updates position, rotationDeg, and/or scale and optionally keyframes it.",
      requiredScope = NexoraPermissionScope.ANIMATION,
      argumentsSchema = mapOf(
        "target" to "string",
        "position" to "[x,y,z]?",
        "rotationDeg" to "[x,y,z]?",
        "scale" to "[x,y,z]?",
        "frame" to "int?",
        "recordKeyframe" to "bool?",
      ),
    ),
    NexoraToolSpec(
      name = "set_animation_duration",
      category = NexoraToolCategory.ANIMATION,
      title = "Set Animation Duration",
      description = "Updates timeline start and end frame range.",
      requiredScope = NexoraPermissionScope.ANIMATION,
      argumentsSchema = mapOf("startFrame" to "int?", "endFrame" to "int (1..2400)"),
    ),
    NexoraToolSpec(
      name = "play_animation",
      category = NexoraToolCategory.ANIMATION,
      title = "Play Animation",
      description = "Starts real-time timeline playback.",
      requiredScope = NexoraPermissionScope.ANIMATION,
    ),
    NexoraToolSpec(
      name = "stop_animation",
      category = NexoraToolCategory.ANIMATION,
      title = "Stop Animation",
      description = "Pauses/stops timeline playback.",
      requiredScope = NexoraPermissionScope.ANIMATION,
    ),

    // G. Rendering & Export
    NexoraToolSpec(
      name = "configure_render_settings",
      category = NexoraToolCategory.RENDER,
      title = "Configure Render Settings",
      description = "Updates still render resolution, mode, shadows, AO, and sample count.",
      requiredScope = NexoraPermissionScope.RENDER_EXPORT,
      argumentsSchema = mapOf(
        "resolution" to "HD_720 | FHD_1080 | UHD_4K?",
        "mode" to "PREVIEW | HIGH_QUALITY?",
        "samples" to "int? (1..32)",
        "enableShadows" to "bool?",
        "enableAo" to "bool?",
      ),
    ),
    NexoraToolSpec(
      name = "start_render",
      category = NexoraToolCategory.RENDER,
      title = "Start Render",
      description = "Starts an offscreen still render of the active scene.",
      requiredScope = NexoraPermissionScope.RENDER_EXPORT,
    ),
    NexoraToolSpec(
      name = "check_render_status",
      category = NexoraToolCategory.RENDER,
      title = "Check Render Status",
      description = "Returns live render progress, completion, or error status.",
      requiredScope = NexoraPermissionScope.READ_ONLY,
    ),
    NexoraToolSpec(
      name = "export_output",
      category = NexoraToolCategory.RENDER,
      title = "Export Supported Output",
      description = "Exports the active scene into app-private sandboxed storage as GLB, GLTF, OBJ, STL, or PLY. Overwriting an existing file requires user confirmation.",
      requiredScope = NexoraPermissionScope.RENDER_EXPORT,
      destructive = false,
      argumentsSchema = mapOf(
        "format" to "GLB | GLTF | OBJ | STL | PLY",
        "fileName" to "string (basename only, no paths)",
      ),
    ),
    NexoraToolSpec(
      name = "path_traced_cycles_render",
      category = NexoraToolCategory.RENDER,
      title = "Hardware Path-Traced Render",
      description = "Desktop-class GPU ray/path-tracing render engine.",
      requiredScope = NexoraPermissionScope.RENDER_EXPORT,
      supported = false,
      unsupportedReason = "POLYFORGE uses OpenGL ES 2.0 raster/offscreen rendering on mobile; hardware path tracing is not implemented.",
    ),
    NexoraToolSpec(
      name = "export_fbx_native",
      category = NexoraToolCategory.RENDER,
      title = "Native FBX Export",
      description = "Export scenes directly to Autodesk FBX format.",
      requiredScope = NexoraPermissionScope.RENDER_EXPORT,
      supported = false,
      unsupportedReason = "Use GLB, GLTF, OBJ, STL, or PLY. Proprietary FBX export is not implemented natively.",
    ),
  )

  private val byName: Map<String, NexoraToolSpec> = tools.associateBy { it.name }

  fun find(name: String): NexoraToolSpec? = byName[name.trim()]

  fun toJsonArray(): JSONArray = JSONArray().apply {
    tools.forEach { put(it.toJson()) }
  }
}
