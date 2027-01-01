# Native immutable rank validation at provoking vertices

This is an opt-in source-only performance candidate, not an actual GPU
timing/FPS or parity claim. Execute NativeMapProvokingProof.java against exact
stock 26.3 native client and dependencies (JVM CPU only), then run the
stage script against the latest merged shader pack and its expanded native
variants. The exact original source Mth sine table is a private source input,
never copied into the repository.

Actual stock MapRenderer emits UV(0,1),(1,1),(1,0),(0,0); actual native
RenderSystem quad index generation yields 0,1,2,2,3,0. Both first and last
provoking conventions select vertices 0/2. With aligned base IDs, only these
two execute the complete 192 occupied key validation; with odd base IDs all
four execute it. The exact non-provoking UV and odd vertex ID conjunction is
used only in the independently recognized GIK/particle native map marker
branch. Ordinary native maps and glyphs are unchanged. Invalid flat sentinel
explicitly discards recognized malformed source pages on both triangles; no
raw carrier color or depth may leak. Source map words and key membership
remain exact, and immutable host page admission remains the same. No broad
non-stock draw order claim; these are actual stock MapRenderer/index controls.

Original mode6 inactive paddle opcode already refuses active input and
requires runtime-zero source footer. Exact original native Mth table gives
sin(-0) = +0 and sin(1) = 0x3f57695c; after the original f32 round sequence,
factors are 0x3f000000 and 0x3f6bb4ae. Only these two static source callsites
are folded. Dynamic original actor scalar/pose VM remains untouched.

All 13 offline stock text interfaces link; seven unaffected native variants
preprocess to token-exact text. All other resource bytes unchanged. The
stage can apply after the terrain source-era light recipe stage. Current
merged base 0d28e0a31f33f9c49ce65b14201c47d3bbd873cd yielded private candidate
8d470347981ab6c8b9663fcbd163ed378dc7eef8; no original source/pack outputs
are in this source-only commit.
