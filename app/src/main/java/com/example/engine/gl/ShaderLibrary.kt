package com.example.engine.gl

import android.opengl.GLES20

object ShaderLibrary {

  // Fullscreen procedural HDRI environment skybox / studio cyclorama backdrop
  const val BACKDROP_VERTEX = """
    attribute vec2 aPosition;
    varying vec2 vUv;
    void main() {
      vUv = aPosition * 0.5 + 0.5;
      gl_Position = vec4(aPosition, 0.9999, 1.0);
    }
  """

  const val BACKDROP_FRAGMENT = """
    precision mediump float;
    varying vec2 vUv;
    uniform vec3 uSkyZenith;
    uniform vec3 uSkyHorizon;
    uniform vec3 uSkyGround;
    uniform vec3 uSunTint;
    uniform float uHdriStrength;
    uniform float uHdriRotRad;
    uniform float uExposure;

    void main() {
      float y = vUv.y;
      vec3 col;
      if (y >= 0.48) {
        float t = smoothstep(0.48, 1.0, y);
        col = mix(uSkyHorizon, uSkyZenith, pow(t, 0.78));
      } else {
        float t = smoothstep(0.48, 0.0, y);
        col = mix(uSkyHorizon, uSkyGround, pow(t, 0.72));
      }

      // Soft sun/softbox glow rotated by HDRI azimuth
      float sunX = 0.5 + 0.36 * sin(uHdriRotRad + 0.65);
      float sunY = 0.68;
      float d = length((vUv - vec2(sunX, sunY)) * vec2(1.4, 1.0));
      float glow = exp(-d * d * 18.0) * 0.35 + exp(-d * d * 160.0) * 0.45;
      col += uSunTint * glow * uHdriStrength;

      // Subtle vignette & exposure tone curve
      float vig = clamp(length(vUv - vec2(0.5, 0.52)) * 1.15, 0.0, 1.0);
      col *= mix(1.05, 0.72, vig * vig);
      col *= (0.72 + 0.38 * uHdriStrength) * uExposure;
      col = col / (col + vec3(0.95)) * 1.42;
      gl_FragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
    }
  """

  // Packed RGBA depth shadow map shaders (universal GLES 2.0 compatibility)
  const val SHADOW_VERTEX = """
    uniform mat4 uLightMvp;
    attribute vec3 aPosition;
    varying float vDepth;
    void main() {
      vec4 clip = uLightMvp * vec4(aPosition, 1.0);
      float safeW = abs(clip.w) > 0.0001 ? clip.w : (clip.w < 0.0 ? -0.0001 : 0.0001);
      vDepth = clip.z / safeW * 0.5 + 0.5;
      gl_Position = clip;
    }
  """

  const val SHADOW_FRAGMENT = """
    #ifdef GL_FRAGMENT_PRECISION_HIGH
    precision highp float;
    #else
    precision mediump float;
    #endif
    varying float vDepth;
    void main() {
      float d = clamp(vDepth, 0.0, 1.0);
      const vec4 bitShift = vec4(16777216.0, 65536.0, 256.0, 1.0);
      const vec4 bitMask = vec4(0.0, 1.0 / 256.0, 1.0 / 256.0, 1.0 / 256.0);
      vec4 enc = fract(d * bitShift);
      enc -= enc.xxyz * bitMask;
      gl_FragColor = enc;
    }
  """

  // Studio PBR metallic-roughness multi-light shader with PCF shadows, HDRI IBL & AO
  const val MESH_VERTEX = """
    uniform mat4 uMvp;
    uniform mat4 uModel;
    uniform mat3 uNormalMatrix;
    uniform mat4 uLightSpaceMatrix;
    attribute vec3 aPosition;
    attribute vec3 aNormal;
    attribute vec2 aTexCoord;
    varying vec3 vWorldPos;
    varying vec3 vNormal;
    varying vec2 vTexCoord;
    varying vec4 vLightSpacePos;
    vec3 safeNormalize(vec3 v, vec3 fallback) {
      float l2 = dot(v, v);
      return l2 > 1e-8 ? v * inversesqrt(l2) : fallback;
    }
    void main() {
      vec4 world = uModel * vec4(aPosition, 1.0);
      vWorldPos = world.xyz;
      vNormal = safeNormalize(uNormalMatrix * aNormal, vec3(0.0, 1.0, 0.0));
      vTexCoord = aTexCoord;
      vLightSpacePos = uLightSpaceMatrix * world;
      gl_Position = uMvp * vec4(aPosition, 1.0);
    }
  """

  const val MESH_FRAGMENT = """
    #ifdef GL_FRAGMENT_PRECISION_HIGH
    precision highp float;
    #else
    precision mediump float;
    #endif
    varying vec3 vWorldPos;
    varying vec3 vNormal;
    varying vec2 vTexCoord;
    varying vec4 vLightSpacePos;

    uniform vec4 uBaseColor;
    uniform float uMetallic;
    uniform float uRoughness;
    uniform vec3 uEmissive;
    uniform float uHasTexture;
    uniform sampler2D uBaseTexture;
    uniform float uHasNormalMap;
    uniform sampler2D uNormalMap;
    uniform float uNormalScale;
    uniform vec3 uCameraPos;

    // Multi-light array (max 4 cinematic lights: 0=POINT, 1=DIRECTIONAL, 2=SPOT, 3=AREA)
    uniform int uLightCount;
    uniform vec3 uLightPos[4];
    uniform vec3 uLightDir[4];
    uniform vec3 uLightColor[4];
    uniform vec4 uLightParams[4]; // x=type, y=intensity, z=range, w=spotCosOuter
    uniform vec2 uLightArea[4];   // x=areaWidth/softness, y=areaHeight

    // HDRI & Environment
    uniform vec3 uSkyZenith;
    uniform vec3 uSkyHorizon;
    uniform vec3 uSkyGround;
    uniform float uHdriStrength;
    uniform float uHdriRotRad;
    uniform float uAmbientStrength;

    // Shadows
    uniform float uShadowsEnabled;
    uniform sampler2D uShadowMap;
    uniform float uShadowMapSize;
    uniform float uShadowBias;
    uniform float uShadowPcfRadius;

    // AO & Post
    uniform float uAoEnabled;
    uniform float uAoStrength;
    uniform float uExposure;

    // Flags
    uniform float uUnlit;
    uniform float uAlphaCutoff;
    uniform float uSelected;
    uniform float uSolidMode;
    uniform float uIsWireTint;
    uniform vec3 uWireColor;

    const float PI = 3.14159265359;

    vec3 safeNormalize(vec3 v, vec3 fallback) {
      float l2 = dot(v, v);
      return l2 > 1e-8 ? v * inversesqrt(l2) : fallback;
    }

    float unpackDepth(vec4 rgba) {
      const vec4 bitShift = vec4(1.0 / 16777216.0, 1.0 / 65536.0, 1.0 / 256.0, 1.0);
      return dot(rgba, bitShift);
    }

    float computeShadow() {
      if (uShadowsEnabled < 0.5) return 1.0;
      vec3 proj = vLightSpacePos.xyz / max(vLightSpacePos.w, 0.0001);
      proj = proj * 0.5 + 0.5;
      if (proj.x < 0.0 || proj.x > 1.0 || proj.y < 0.0 || proj.y > 1.0 || proj.z > 1.0) {
        return 1.0;
      }
      float texel = 1.0 / max(uShadowMapSize, 256.0);
      float bias = max(uShadowBias, 0.0012);
      float shadow = 0.0;
      float samples = 0.0;
      if (uShadowPcfRadius < 0.5) {
        float d = unpackDepth(texture2D(uShadowMap, proj.xy));
        return (proj.z - bias) <= d ? 1.0 : 0.22;
      }
      for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
          float d = unpackDepth(texture2D(uShadowMap, proj.xy + vec2(float(x), float(y)) * texel * max(uShadowPcfRadius, 1.0)));
          shadow += (proj.z - bias) <= d ? 1.0 : 0.20;
          samples += 1.0;
        }
      }
      return shadow / max(samples, 1.0);
    }

    vec3 sampleHdri(vec3 dir, float rough) {
      float ca = cos(uHdriRotRad);
      float sa = sin(uHdriRotRad);
      vec3 rDir = vec3(dir.x * ca - dir.z * sa, dir.y, dir.x * sa + dir.z * ca);
      float up = rDir.y * 0.5 + 0.5;
      vec3 env = rDir.y >= 0.0
        ? mix(uSkyHorizon, uSkyZenith, smoothstep(0.0, 0.85, rDir.y))
        : mix(uSkyHorizon, uSkyGround, smoothstep(0.0, -0.75, rDir.y));
      // Add subtle directional softbox lobes for metallic reflections
      vec3 nrDir = safeNormalize(rDir, vec3(0.0, 1.0, 0.0));
      float lobeDot = max(dot(nrDir, normalize(vec3(0.55, 0.68, 0.48))), 0.0001);
      float lobe = pow(lobeDot, mix(36.0, 3.0, rough));
      env += vec3(1.0, 0.96, 0.90) * lobe * mix(1.1, 0.15, rough);
      float fillDot = max(dot(nrDir, normalize(vec3(-0.75, 0.35, -0.45))), 0.0001);
      float fillLobe = pow(fillDot, mix(18.0, 2.0, rough));
      env += vec3(0.55, 0.72, 1.0) * fillLobe * mix(0.45, 0.08, rough);
      return env * (0.55 + 0.45 * up) * uHdriStrength;
    }

    vec3 evaluateLight(
      vec3 lPos,
      vec3 lDir,
      vec3 lColorRaw,
      vec4 params,
      vec2 areaInfo,
      vec3 N,
      vec3 V,
      vec3 albedo,
      float metal,
      float rough,
      vec3 F0
    ) {
      float lType = params.x;
      float intensity = params.y;
      float range = max(params.z, 0.1);
      float spotCosOuter = params.w;
      vec3 lColor = lColorRaw * intensity;

      vec3 L;
      float atten = 1.0;

      if (lType < 0.5) {
        // Point light
        vec3 toL = lPos - vWorldPos;
        float dist = length(toL);
        L = toL / max(dist, 0.0001);
        float dNorm = clamp(dist / range, 0.0, 1.0);
        float d2 = dNorm * dNorm;
        float dRatio = clamp(1.0 - d2 * d2, 0.0, 1.0);
        atten = (dRatio * dRatio) / (1.0 + dist * dist * 0.14);
      } else if (lType < 1.5) {
        // Directional / Sun light
        L = safeNormalize(-lDir, vec3(0.0, 1.0, 0.0));
        atten = 1.0;
      } else if (lType < 2.5) {
        // Spot light
        vec3 toL = lPos - vWorldPos;
        float dist = length(toL);
        L = toL / max(dist, 0.0001);
        float theta = dot(-L, safeNormalize(lDir, vec3(0.0, -1.0, 0.0)));
        float cosInner = min(spotCosOuter + max(areaInfo.x, 0.08) * 0.28, 0.999);
        float spotFactor = clamp((theta - spotCosOuter) / max(cosInner - spotCosOuter, 0.001), 0.0, 1.0);
        float dNorm = clamp(dist / range, 0.0, 1.0);
        float d2 = dNorm * dNorm;
        float dRatio = clamp(1.0 - d2 * d2, 0.0, 1.0);
        atten = spotFactor * (dRatio * dRatio) / (1.0 + dist * dist * 0.10);
      } else {
        // Area softbox approximation (broadened specular lobe)
        vec3 toL = lPos - vWorldPos;
        float dist = length(toL);
        L = toL / max(dist, 0.0001);
        float facing = max(dot(-L, safeNormalize(lDir, vec3(0.0, -1.0, 0.0))), 0.15);
        float areaSize = max(areaInfo.x * areaInfo.y, 0.5);
        atten = facing * clamp(areaSize * 0.25, 0.5, 2.2) / (1.0 + dist * dist * 0.12);
        rough = clamp(rough + clamp(sqrt(areaSize) * 0.08, 0.0, 0.35), 0.06, 1.0);
      }

      float NdotL = max(dot(N, L), 0.0);
      float NdotV = max(dot(N, V), 0.001);
      if (NdotL <= 0.0 || atten <= 0.0001) return vec3(0.0);

      vec3 H = safeNormalize(L + V, N);
      float NdotH = max(dot(N, H), 0.0);
      float HdotV = clamp(dot(H, V), 0.0, 1.0);

      // Cook-Torrance GGX distribution & Schlick Fresnel
      float a = rough * rough;
      float a2 = a * a;
      float denom = NdotH * NdotH * (a2 - 1.0) + 1.0;
      float D = a2 / max(PI * denom * denom, 0.0001);

      float k = ((rough + 1.0) * (rough + 1.0)) / 8.0;
      float Gv = NdotV / (NdotV * (1.0 - k) + k);
      float Gl = NdotL / (NdotL * (1.0 - k) + k);
      float G = Gv * Gl;

      float fOneMinus = clamp(1.0 - HdotV, 0.0, 1.0);
      float f2 = fOneMinus * fOneMinus;
      vec3 F = F0 + (1.0 - F0) * (f2 * f2 * fOneMinus);
      vec3 spec = (D * G * F) / max(4.0 * NdotV * NdotL, 0.001);

      vec3 kD = (vec3(1.0) - F) * (1.0 - metal);
      vec3 diff = kD * albedo / PI;

      return (diff * 1.45 + spec) * lColor * atten * NdotL;
    }

    void main() {
      if (uIsWireTint > 0.5) {
        gl_FragColor = vec4(uWireColor, 0.85);
        return;
      }

      vec4 texSample = uHasTexture > 0.5 ? texture2D(uBaseTexture, vTexCoord) : vec4(1.0);
      vec4 base = uSolidMode > 0.5 ? vec4(0.68, 0.71, 0.75, uBaseColor.a) : (uBaseColor * texSample);
      if (uAlphaCutoff > 0.0 && base.a < uAlphaCutoff) {
        discard;
      }

      if (uUnlit > 0.5 && uSolidMode < 0.5) {
        vec3 col = base.rgb + uEmissive;
        if (uSelected > 0.5) {
          col = mix(col, vec3(1.0, 0.52, 0.18), 0.18);
        }
        gl_FragColor = vec4(col, base.a);
        return;
      }

      vec3 N = safeNormalize(gl_FrontFacing ? vNormal : -vNormal, vec3(0.0, 1.0, 0.0));
      if (uHasNormalMap > 0.5 && uSolidMode < 0.5) {
        vec3 nTex = texture2D(uNormalMap, vTexCoord).xyz * 2.0 - 1.0;
        nTex.xy *= uNormalScale;
        vec3 upRef = abs(N.y) < 0.99 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
        vec3 T = safeNormalize(cross(upRef, N), vec3(1.0, 0.0, 0.0));
        vec3 B = safeNormalize(cross(N, T), vec3(0.0, 0.0, 1.0));
        N = safeNormalize(T * nTex.x + B * nTex.y + N * nTex.z, N);
      }
      vec3 V = safeNormalize(uCameraPos - vWorldPos, vec3(0.0, 0.0, 1.0));
      vec3 R = reflect(-V, N);

      float rough = clamp(uSolidMode > 0.5 ? 0.52 : uRoughness, 0.06, 1.0);
      float metal = clamp(uSolidMode > 0.5 ? 0.08 : uMetallic, 0.0, 1.0);
      vec3 F0 = mix(vec3(0.04), base.rgb, metal);

      float shadowFactor = computeShadow();

      // Accumulate up to 4 real cinematic lights with constant uniform indices (GLSL ES 1.00 safe)
      vec3 directLight = vec3(0.0);
      if (uLightCount > 0) {
        directLight += evaluateLight(uLightPos[0], uLightDir[0], uLightColor[0], uLightParams[0], uLightArea[0], N, V, base.rgb, metal, rough, F0) * shadowFactor;
      }
      if (uLightCount > 1) {
        directLight += evaluateLight(uLightPos[1], uLightDir[1], uLightColor[1], uLightParams[1], uLightArea[1], N, V, base.rgb, metal, rough, F0);
      }
      if (uLightCount > 2) {
        directLight += evaluateLight(uLightPos[2], uLightDir[2], uLightColor[2], uLightParams[2], uLightArea[2], N, V, base.rgb, metal, rough, F0);
      }
      if (uLightCount > 3) {
        directLight += evaluateLight(uLightPos[3], uLightDir[3], uLightColor[3], uLightParams[3], uLightArea[3], N, V, base.rgb, metal, rough, F0);
      }

      // Ambient Occlusion approximation (crevice + floor contact darkening)
      float ao = 1.0;
      if (uAoEnabled > 0.5) {
        float groundAO = smoothstep(-0.08, 0.85, vWorldPos.y);
        float hemiAO = 0.55 + 0.45 * clamp(N.y * 0.5 + 0.5, 0.0, 1.0);
        float occ = mix(0.45, 1.0, groundAO * 0.55 + hemiAO * 0.45);
        ao = mix(1.0, occ, clamp(uAoStrength, 0.0, 1.0));
      }

      // HDRI Image-Based Lighting (diffuse irradiance + roughness-blurred specular)
      vec3 envDiff = sampleHdri(N, 0.95) * base.rgb * (1.0 - metal * 0.85);
      vec3 envSpec = sampleHdri(R, rough) * mix(F0, base.rgb * 0.95, metal) * (1.0 - rough * 0.65);
      vec3 ambient = (envDiff * (0.48 + uAmbientStrength) + envSpec * 0.72) * ao;

      vec3 lighting = ambient + directLight + uEmissive;

      // Subtle orange Fresnel rim on selected objects
      if (uSelected > 0.5) {
        float rimBase = max(1.0 - max(dot(N, V), 0.0), 0.0001);
        float selRim = pow(rimBase, 2.1);
        lighting += vec3(0.96, 0.49, 0.19) * (selRim * 0.58 + 0.04);
      }

      // Distance atmospheric fade toward horizon
      float dist = length(uCameraPos - vWorldPos);
      float fog = clamp((dist - 28.0) / 70.0, 0.0, 0.55);
      lighting = mix(lighting, uSkyHorizon * (0.55 + 0.45 * uHdriStrength), fog);

      // Exposure + ACES Filmic tone mapping
      lighting *= uExposure;
      lighting = (lighting * (2.51 * lighting + 0.03)) / (lighting * (2.43 * lighting + 0.59) + 0.14);

      gl_FragColor = vec4(clamp(lighting, 0.0, 1.0), base.a);
    }
  """

  // Unlit vertex-color shader for floor grid, axes, helpers, wireframes, and 3D transform gizmos
  const val LINE_VERTEX = """
    uniform mat4 uMvp;
    uniform float uPointSize;
    attribute vec3 aPosition;
    attribute vec4 aColor;
    varying vec4 vColor;
    void main() {
      vColor = aColor;
      gl_PointSize = uPointSize;
      gl_Position = uMvp * vec4(aPosition, 1.0);
    }
  """

  const val LINE_FRAGMENT = """
    precision mediump float;
    varying vec4 vColor;
    uniform float uAlphaMultiplier;
    void main() {
      gl_FragColor = vec4(vColor.rgb, vColor.a * uAlphaMultiplier);
    }
  """

  // Solid shaded gizmo shader for arrows, rings, and scale cubes
  const val GIZMO_VERTEX = """
    uniform mat4 uMvp;
    uniform mat4 uModel;
    attribute vec3 aPosition;
    attribute vec3 aNormal;
    varying vec3 vNormal;
    void main() {
      vec3 nv = mat3(uModel[0].xyz, uModel[1].xyz, uModel[2].xyz) * aNormal;
      float l2 = dot(nv, nv);
      vNormal = l2 > 1e-8 ? nv * inversesqrt(l2) : vec3(0.0, 1.0, 0.0);
      gl_Position = uMvp * vec4(aPosition, 1.0);
    }
  """

  const val GIZMO_FRAGMENT = """
    precision mediump float;
    varying vec3 vNormal;
    uniform vec4 uColor;
    uniform float uUseLighting;
    void main() {
      vec3 col = uColor.rgb;
      if (uUseLighting > 0.5) {
        float l2 = dot(vNormal, vNormal);
        vec3 nn = l2 > 1e-8 ? vNormal * inversesqrt(l2) : vec3(0.0, 1.0, 0.0);
        float l = 0.72 + 0.28 * abs(dot(nn, normalize(vec3(0.4, 0.8, 0.5))));
        col *= l;
      }
      gl_FragColor = vec4(col, uColor.a);
    }
  """

  // Soft radial GPU particle shaders for VFX smoke, fire, water, fluid, and explosions
  const val PARTICLE_VERTEX = """
    uniform mat4 uMvp;
    attribute vec3 aPosition;
    attribute vec4 aColor;
    attribute float aSize;
    varying vec4 vColor;
    void main() {
      vColor = aColor;
      vec4 clip = uMvp * vec4(aPosition, 1.0);
      gl_Position = clip;
      float dist = max(clip.w, 0.35);
      gl_PointSize = clamp(aSize * 6.5 / dist, 2.0, 96.0);
    }
  """

  const val PARTICLE_FRAGMENT = """
    precision mediump float;
    varying vec4 vColor;
    void main() {
      vec2 c = gl_PointCoord - vec2(0.5);
      float r2 = dot(c, c);
      if (r2 > 0.25) discard;
      float soft = 1.0 - smoothstep(0.02, 0.25, r2);
      gl_FragColor = vec4(vColor.rgb, vColor.a * soft);
    }
  """

  fun compileProgram(vertexSrc: String, fragmentSrc: String): Int {
    val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
    val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
    val program = GLES20.glCreateProgram()
    GLES20.glAttachShader(program, vs)
    GLES20.glAttachShader(program, fs)
    GLES20.glLinkProgram(program)
    val linkStatus = IntArray(1)
    GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
    GLES20.glDeleteShader(vs)
    GLES20.glDeleteShader(fs)
    if (linkStatus[0] == 0) {
      val log = GLES20.glGetProgramInfoLog(program)
      GLES20.glDeleteProgram(program)
      throw RuntimeException("GL program link failed: $log")
    }
    return program
  }

  private fun compileShader(type: Int, source: String): Int {
    val shader = GLES20.glCreateShader(type)
    GLES20.glShaderSource(shader, source)
    GLES20.glCompileShader(shader)
    val status = IntArray(1)
    GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
    if (status[0] == 0) {
      val log = GLES20.glGetShaderInfoLog(shader)
      GLES20.glDeleteShader(shader)
      throw RuntimeException("GL shader compile failed: $log")
    }
    return shader
  }
}
