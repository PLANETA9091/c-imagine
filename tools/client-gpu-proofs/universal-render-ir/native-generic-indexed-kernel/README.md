# Compact generic indexed stock renderer (private diagnostic)
This source-only architecture uses one generic CIJ1 immutable geometry/material 
bank, a GIK1 raw source binding footer, and a single bounded indexed BVH query.
The vertex validates the original source directory and exact binding once; the
fragment reconstructs its header from flat 16-bit words. Native text fallbacks
are retained. It is intentionally not full common-renderer feature parity.

The pack builder consumes the authorized locally installed stock client jar,
the authored native map palette reader and authored CIJ1 source reader as
arguments. It extracts original native OIT helpers locally and parameterizes
reconstructed depth rather than publishing original files. No native jar, 
texture, source world, source recordings, generated shader pack or output 
receipts are stored here.

GIK1 mode 0 is data-only/invisible. Mode 1 is qualified private QA source
geometry/material-only, not source world AO/light, virtual model selection,
pose evaluation, source translucent ordering or original fog/mip fidelity.
It must not be used as automatic production admission. The original source
bank compiler and independent control compare canonical geometry/material 
bits and synthetic ray results against actual authorized source data.

The native shader-only gate linked this narrower architecture on a real 
NVIDIA GL3.3 driver; no Minecraft visual, FPS or full-runtime claim follows 
from a successful link. Run the separate native driver supervisor with strict
actual memory/RSS/timeout guards. Large aggregate link failures are distinct.

The reversible-post relay is a separate capability QA: it only preserves 
main color/depth for a post-owned producer after an unbiased snapshot.
Its static TextureInput is not a dynamic MapTextureManager binding and 
cannot restore world pixels overwritten before the snapshot.
