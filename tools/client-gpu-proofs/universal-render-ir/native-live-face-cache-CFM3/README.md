# Generic original native live cached face resources / CFM3

Source-only interoperability and independent proof code, no original mod/game assets,
world snapshots, proprietary binaries, account data, or captured source outputs.

- `NativeFaceCacheCensus.java` is a private source fixture component. It does not
  implement mod geometry: for actual native state cache arrays, it directly calls
  original native `getFaceOcclusionShape` and requires exact object identity with
  original cached array values. Fallback states remain unknown. It depends on
  existing source fixture `NativeRawStateBinding` / `RuntimeModelIdentity` helpers.
- `GenericNativeFaceCacheDispatchProof.java` uses original source runtime class
  resource SHA receipts and local installed source classes with ASM and Gson.
  Only exact two-instruction constant-false pair callbacks are admitted by the
  default profile. Native original cache branch is independently bytecode bound.
- `verify_native_live_face_cache_census.py` compares actual source cached shapes
  with prior original native shape census and exact original JVM pair relation.
  No fallback geometric approximation; unknown shape IDs use 65535.
- `compile_native_live_cfm3_profile.py` accepts actual raw source state keys and
  source-qualified resource bank. It emits big-endian u24 plus base192 symbols,
  native direction order down/up/north/south/west/east. The source pair relation
  is an immutable local subset of original native JVM ONLY_FIRST relation, not
  a coordinate-grid recomputation. Runtime checks source raw state + original
  callback qualification; unknown state/required shape/default callback refuses.
- `compile_native_face_relation_v3.py` retains existing CFM2 custom typed source
  pair rule data and replaces shape grid masks with independent original native
  JVM relation after exact live source resource and shape hash qualification.
- `native_face_relation_visibility_v3.glsl` is optional source shader function
  `cimNativeFaceRelationVisibilityV3`, reuses the CFM2 generic typed skip VM and
  existing resident raw context adapters, to compute native face visibility in
  the client vertex/prepass. No chosen world geometry or per-mod shader.
- `compile_native_wrapper_leaf_geometry_programs.py` binds all candidate neutral
  original child leaf resource q, materials, AO metadata and native source layer
  policy, not actual selected child or world output. Source scene qualification
  remains external. Existing generic native geometry/atlas/BVH compiler needed.
- `discover_native_animated_world_models.py` finds actual native static animated
  candidate model source states from source resource censuses/ticker receipts;
  independent fresh native source fixture must qualify actual world.
- `NativeAnimatedLightRecipeWitness.java`, `NativeAnimatedLightTextureMixin.java`
  are a private actual native QA read-only LightTexture method entry/return
  witness, not production shader or source palette mutation. They require the
  original native Minecraft/NeoForge classpath, Mixin, and private opt-in source
  fixture. `verify-native-animated-world.py` validates private original source
  native atlas/geometry/lighting/synchronized screenshots from actual captures.

Original source runtime resource generation/lifetime requalification is always
required. No production/world deployment by these diagnostic source programs.
