#!/usr/bin/env python3
"""Generate private Java native wire constants dynamically from compiled source lifetime receipt; no data hardcoded in authored deliverable."""
import json,pathlib,sys
r=json.loads(pathlib.Path(sys.argv[1]).read_text());q=lambda xs:','.join(map(str,xs));s='final class ParticleWireStatic { static final String SHA="'+r['wireSha256']+'";\n static final int[] PACKET={'+q(r['packetPalette'])+'};\n static final int[] RGB={'+q(r['paletteRgb'])+'};\n static final int[] ORIGIN={'+q(r['worldOrigin'])+'};\n static final int[] LOW={'+q(r['airBoundsLocal'][0])+'}; static final int[] HIGH={'+q(r['airBoundsLocal'][1])+'};\n static final int PAGES='+str(len(r['pages']))+';}\n';pathlib.Path(sys.argv[2]).write_text(s)
