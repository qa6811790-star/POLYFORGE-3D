# POLYFORGE Plugin SDK (API v1)

POLYFORGE uses a **secure, declarative JSON plugin system** (`.pfplugin.json`). For Android security and Google Play compliance, plugins **do not execute arbitrary `.dex`, `.jar`, `.so`, or JavaScript code**. Every plugin is strictly validated, SHA-256 checksummed, permission-gated by the user, and executed by a pure-Kotlin sandboxed interpreter with full Undo support.

## Manifest Schema

```json
{
  "id": "com.example.my_addon",
  "name": "My Add-on",
  "version": "1.0.0",
  "versionCode": 1,
  "author": "Your Name",
  "description": "Short explanation of what the add-on does.",
  "category": "MODELING",
  "minApiVersion": 1,
  "maxApiVersion": 1,
  "permissions": ["MATERIAL_WRITE", "SCENE_CREATE_OBJECT"],
  "settingsDefaults": {
    "spacing": "2.0"
  },
  "actions": [
    {
      "type": "ADD_MATERIAL",
      "key": "gold",
      "name": "Polished Gold",
      "r": 0.96,
      "g": 0.78,
      "b": 0.34,
      "metallic": 0.98,
      "roughness": 0.22
    },
    {
      "type": "ADD_PRIMITIVE",
      "name": "Gold Trophy Ring",
      "primitive": "TORUS",
      "x": 0.0,
      "y": 1.0,
      "z": 0.0,
      "sx": 1.0,
      "sy": 1.0,
      "sz": 1.0,
      "materialKey": "gold"
    }
  ]
}
```

## Supported Categories
`MODELING`, `MATERIALS`, `LIGHTING`, `CAMERA`, `VFX`, `UTILITY`

## Supported Permissions (Require Explicit User Approval)
- `SCENE_READ`: Read scene summary metadata.
- `SCENE_CREATE_OBJECT`: Add primitive meshes or lights.
- `MATERIAL_WRITE`: Add PBR materials.
- `VFX_CONFIGURE`: Update active particle emitter preset/parameters.
- `CAMERA_PRESET`: Configure camera rig presets.

## Supported Actions (Max 32 per plugin)
- `ADD_MATERIAL`: `{ key, name, r, g, b, metallic, roughness }`
- `ADD_PRIMITIVE`: `{ name, primitive (CUBE|SPHERE|CYLINDER|CONE|TORUS|PLANE), x, y, z, sx, sy, sz, materialKey? }`
- `ADD_LIGHT`: `{ name, lightType (POINT|DIRECTIONAL|SPOT|AREA), x, y, z, intensity, r, g, b }`
- `CONFIGURE_VFX`: `{ preset (FIRE|SMOKE|WATER|FLUID_SWIRL|EXPLOSION|SPARKS|MAGIC|ENERGY|LIGHTNING|ELECTRIC), count, intensity }`

## Limits & Security Guarantees
- Max package size: **512 KB** UTF-8.
- Forbidden tokens (`.dex`, `.jar`, `.so`, `DexClassLoader`, `Runtime.getRuntime`, `ProcessBuilder`, `<script`) are rejected during validation.
- Plugin execution never writes directly to user project files; all scene mutations go through the Undo stack.
- Version updates require `candidate.versionCode > installed.versionCode` and re-confirmation of any new permissions.
