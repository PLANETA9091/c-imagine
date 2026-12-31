# Original source shader/material command ABI front-end

Newly authored generic CPU-only source audit/compiler-front-end. Reads only the user's authorized local installed native client and mod archives supplied at invocation; no downloads, graphics, native game launch, source asset redistribution, source decompilation output, owner repo changes, or server changes.

1. Uses actual original native core/effect preprocessor and actual installed custom source-component parser to resolve original imports in memory.
2. Parses exact original preprocessed stages using CPU-only glslang and links original config stage pairs for active typed source bindings. Typed AST vocabulary front-end emits normalized operation/type digests, not original shader source or literal tables.
3. Builds original source shader command ABI and source post chain ordered draw/input/output/depth dependency graph. Native source bytecode ASM census and direct operand-flow identifies actual shader/material/GL state command entry boundaries. Unsupported/dynamic flows remain explicit, not treated as equivalent.
4. Runtime source generated custom shader assembly, actual source state uniforms and resource texture bindings, ordered draw/depth/blend/cull, target client transport and target image parity still need independent proof. The code is not an implemented universal renderer.

Run `python run_native_shader_corpus.py --classpath-file <authorized original classpath incl native custom parser and ASM> --resource-jars <native+installed original resource archives> --class-jars <native+installed original class archives> --out <new private evidence directory>`. Original temporary preprocessed shader files deleted automatically. Requires Java21 and glslangValidator.
