#!/bin/bash
# Explicit root-authorized single warmed native client. Never touches owner world.
set -Eeuo pipefail
[[ ${1:-} == --root-authorized-exclusive-native-visible-map && $# == 4 ]]
ulimit -c 0
R=$(realpath "$2"); SOURCE_PACK=$(realpath "$3"); EXPECTED_SHA=$4;Q=/mnt/shared/ntfs-data/CIM-QA-generated
[[ "$R" == "$Q/"* && -f "$R/stage-receipt.json" && "$EXPECTED_SHA" =~ ^[0-9a-f]{40}$ && "$(sha1sum "$SOURCE_PACK" |cut -d' ' -f1)" == "$EXPECTED_SHA" ]]
python "$(dirname "$(realpath "$0")")/lint_native_renderpearl_candidate.py" "$SOURCE_PACK"
E="$R/private-server"; G="$R/private-game"; A=/mnt/data/cim-native-target-occlusion-audit; PACK="$G/resourcepacks/CIM-COMBINED-QA.zip"
[[ "$(realpath "$E")" == "$E" && "$(realpath "$G")" == "$G" && -f "$E/.cim-combined-native-fixture" && -f "$E/.cim-private-animation-wire-qa" && ! -e "$PACK" ]]
[[ "$(sed -n 's/^server-ip=//p' "$E/server.properties")" == 127.0.0.1 && "$(sed -n 's/^server-port=//p' "$E/server.properties")" == 25581 ]]
python - "$R" "$SOURCE_PACK" <<'PY'
import json,pathlib,sys,hashlib,zipfile
r=pathlib.Path(sys.argv[1]);s=json.loads((r/'stage-receipt.json').read_text());plugins=r/'private-server/plugins';assert {p.name:hashlib.sha256(p.read_bytes()).hexdigest()for p in plugins.glob('*.jar')}==s['pluginHashes']
with zipfile.ZipFile(sys.argv[2])as z:
 assert 'assets/minecraft/shaders/core/text.vsh' in z.namelist() and 'assets/minecraft/shaders/core/text.fsh' in z.namelist()
 if s['opaqueDepth']:assert all(f'assets/c-imagine/{t}/cim_opaque_actor/{n}.{ext}'in z.namelist()for n in ('5e08fcec66dc5c66283aeb45','ffeb5a55cd1b777dc335f572')for t,ext in [('items','json'),('models','json'),('textures/block','png')])
PY
[[ ! -S /tmp/.X11-unix/X77 && ! -S /tmp/.X11-unix/X78 && ! -S /tmp/.X11-unix/X79 ]]
if ss -ltn | awk '{print $4}'|grep -Eq ':2558(1|4)$';then echo private-port-busy;exit 1;fi
[[ "$(df -B1 --output=avail /mnt/data|tail -1)" -ge 2500000000 ]]
O="$R/live-$(date +%Y%m%d-%H%M%S)"; mkdir "$O"
[[ ! -e "$R/active.lock" ]];(set -o noclobber; echo $$ >"$R/active.lock")
client= server= monitor= runtime= installed=0
cleanup(){
 set +e; test -z "$monitor"||kill "$monitor" 2>/dev/null
 test -z "$client"||{ kill -TERM -- "-$client" 2>/dev/null;for i in {1..20};do kill -0 "$client" 2>/dev/null||break;sleep .25;done;kill -KILL -- "-$client" 2>/dev/null;wait "$client" 2>/dev/null; }
 if test -n "$server";then echo stop >&3;for i in {1..60};do kill -0 "$server" 2>/dev/null||break;sleep .25;done;kill "$server" 2>/dev/null;wait "$server" 2>/dev/null;fi
 if [[ "$runtime" == /tmp/cim-gs.* && -d "$runtime" && -f "$runtime/.cim-private-owned" ]];then
  rm -f "$runtime/.cim-private-owned";find "$runtime" -mindepth 1 -maxdepth 1 -type s -delete;find "$runtime" -mindepth 1 -maxdepth 1 -type f -name 'gamescope-*.lock' -delete;rmdir "$runtime" 2>/dev/null||true
 fi
 if [[ "$installed" == 1 ]];then cmp -s "$SOURCE_PACK" "$PACK"&&rm "$PACK";fi
 [[ "$(cat "$R/active.lock")" == $$ ]]&&rm "$R/active.lock"
}
trap cleanup EXIT;trap 'exit 9' TERM INT
stable(){ local floor=$1 count=0;for i in {1..120};do
 if awk -v f="$floor" '/MemAvailable:/{exit($2<f)}' /proc/meminfo;then count=$((count+1));else count=0;fi
 echo "preflight available floor $floor stable checks $count" >>"$O/preflight.log";test "$count" -lt 3||return 0;sleep 1;done;return 1; }
stable 4500000
nvidia-smi --query-gpu=memory.total,memory.used,memory.free,utilization.gpu --format=csv,noheader,nounits >"$O/gpu-preflight.txt"
awk -F, '{exit($3<2700)}' "$O/gpu-preflight.txt"
cp "$SOURCE_PACK" "$PACK";installed=1;sha1sum "$PACK" >"$O/actual-pack-sha.txt";ls /tmp/.X11-unix/ >"$O/pre-existing-x-displays.txt"
boss=$$; (while kill -0 "$boss" 2>/dev/null;do awk '/MemAvailable:/{exit($2<850000)}' /proc/meminfo||{ echo memory-floor;kill -TERM "$boss";exit;};[[ "$(df -B1 --output=avail /mnt/data|tail -1)" -ge 2500000000 ]]||{ echo disk-free-floor;kill -TERM "$boss";exit;};gpuFree=$(nvidia-smi --query-gpu=memory.free --format=csv,noheader,nounits|head -1);[[ "$gpuFree" =~ ^[[:space:]]*[0-9]+[[:space:]]*$ && "$gpuFree" -ge 400 ]]||{ echo vram-floor;kill -TERM "$boss";exit;};sleep 1;done) >"$O/guard.log" 2>&1 & monitor=$!
mkfifo "$O/console.fifo";exec 3<>"$O/console.fifo"
CP="$A/versions/26.3/paper-26.3.jar:$(find "$A/libraries" -name '*.jar' -printf '%p:'|sed 's/:$//')"
(cd "$E";exec nice -n 4 /usr/lib/jvm/java-25-openjdk/bin/java -Xms256m -Xmx750m -XX:ActiveProcessorCount=2 -Dcim.nativeVisibleMapPrivateFixture=true -Dcim.nativePrivatePackSha1="$EXPECTED_SHA" -Dpaper.disablePluginRemapping=true -cp "$CP" org.bukkit.craftbukkit.Main --nogui) <&3 >"$O/server.log" 2>&1 & server=$!
for i in {1..180};do grep -Fq 'Done (' "$O/server.log"&&grep -Fq 'CIM_VISIBLE_READY actualNativePalette=192 rawPageCount=54' "$O/server.log"&&grep -Fq 'CIM_VISIBLE_READY actualNativePalette=192 rawPageCount=90' "$O/server.log"&&break;kill -0 "$server";sleep 1;done
grep -Fq 'Done (' "$O/server.log";grep -Fq 'CIM_VISIBLE_READY actualNativePalette=192 rawPageCount=54' "$O/server.log";grep -Fq 'CIM_VISIBLE_READY actualNativePalette=192 rawPageCount=90' "$O/server.log"
if [[ -d "$R/opaque" ]];then grep -Fq "CIM_OPAQUE_READY sourceNativeCohorts=2 pack=$EXPECTED_SHA" "$O/server.log";fi
stable 1800000
runtime=$(mktemp -d /tmp/cim-gs.XXXXXXXX);chmod 700 "$runtime";touch "$runtime/.cim-private-owned";printf '%s\n' "$runtime" >"$O/private-runtime-path.txt"
( unset DISPLAY WAYLAND_DISPLAY XAUTHORITY LIBGL_ALWAYS_SOFTWARE GALLIUM_DRIVER LP_NUM_THREADS __GLX_VENDOR_LIBRARY_NAME __EGL_VENDOR_LIBRARY_FILENAMES JAVA_TOOL_OPTIONS _JAVA_OPTIONS JDK_JAVA_OPTIONS;export PIPEWIRE_RUNTIME_DIR="$XDG_RUNTIME_DIR" XDG_RUNTIME_DIR="$runtime" ALSOFT_DRIVERS=null;exec setsid gamescope --backend headless -W 720 -H 405 -w 720 -h 405 -r 15 -- "$R/start-hardware-private-client-verified-pipewire.sh" "$O" "$R" ) >"$O/client.log" 2>&1 & client=$!
for i in {1..60};do test -s "$O/private-display"&&break;kill -0 "$client";sleep .4;done
test -s "$O/private-display"; privateDisplay=$(cat "$O/private-display")
[[ "$privateDisplay" =~ ^:[0-9]+$ && "$privateDisplay" != :0 && "$privateDisplay" != :98 ]]
! grep -Fxq "X${privateDisplay#:}" "$O/pre-existing-x-displays.txt";grep -Fiq NVIDIA "$O/actual-hardware-glx.txt"
JOIN=${CIM_COMBINED_JOIN_SECONDS:-240};[[ "$JOIN" =~ ^[0-9]+$ && "$JOIN" -ge 150 && "$JOIN" -le 300 ]]
for ((i=0;i<JOIN;i++));do if grep -Fq "Couldn't compile pipeline" "$O/client.log" 2>/dev/null;then grep -A2 -F "Couldn't compile pipeline" "$O/client.log" | tail -15 >"$O/native-pipeline-refusal.log";echo native-pipeline-refused;exit 42;fi;grep -Fq 'cimviewer joined the game' "$O/server.log"&&break;kill -0 "$client";kill -0 "$server";sleep 1;done
grep -Fq 'cimviewer joined the game' "$O/server.log";grep -F 'Reloading ResourceManager:' "$O/client.log"|grep CIM-COMBINED-QA >"$O/resource.log"
phase(){ mkdir "$O/$1";for n in server.log console.fifo private-display;do ln -s "$O/$n" "$O/$1/$n";done;}
T=$(python - "$R" <<'PY'
import json,sys,pathlib
print(json.load(open(pathlib.Path(sys.argv[1])/'stage-receipt.json'))['terrainRoot'])
PY
)
phase terrain; DISPLAY="$privateDisplay" timeout 110s python "$T/sample-native-nine-root.py" "$O/terrain" >"$O/terrain/readiness.log";grep -Fq 'CIM_GIK_HIDE_DONE' "$O/server.log"
python "$T/verify_native_nine_root_projection.py" "$O/terrain" >"$O/terrain/source-projection.log"
if python - "$R/stage-receipt.json" <<'PYL'
import json,sys
raise SystemExit(0 if json.load(open(sys.argv[1])).get('sourceRawOpticalTerrain') else 1)
PYL
then
  LIGHT_CHECK="$(dirname "$(realpath "$0")")/verify_native_terrain_lighting.py"; PRIOR="$Q/native-combined-end-to-end-v1/live-20270101-124041/terrain"
  LIGHT_ARGS=();[[ ! -d "$PRIOR" ]]||LIGHT_ARGS=(--previous-raw "$PRIOR")
  ORACLE=$(python - "$R/stage-receipt.json" <<'PYORACLE'
import pathlib,json,sys
r=json.load(open(sys.argv[1]));print(r.get('terrainSourceOracle',str(pathlib.Path(r['terrainRoot']).parent)))
PYORACLE
)
  if [[ "$ORACLE" != "$(dirname "$T")" ]];then LIGHT_ARGS+=(--source-era-recipe);fi
  python "$LIGHT_CHECK" "$O/terrain" "$ORACLE" "${LIGHT_ARGS[@]}" >"$O/terrain/source-light-rgb.log"
fi
phase actor; DISPLAY="$privateDisplay" timeout 80s python "$R/actor/sample-complete-actor-smoke.py" "$O/actor" >"$O/actor/readiness.log"
python "$R/actor/verify-complete-actor-smoke-wire.py" "$O/actor" >"$O/actor/proof.log"
if [[ -d "$R/opaque" ]];then
 grep -Fq 'CIM_VISIBLE_REMOVAL_DONE' "$O/server.log";phase opaque;DISPLAY="$privateDisplay" timeout 90s python "$R/opaque/sample-opaque-depth-smoke.py" "$O/opaque" >"$O/opaque/readiness.log"
fi
MOVING=$(python - "$R/stage-receipt.json" <<'PYMOV'
import json,sys
print(json.load(open(sys.argv[1])).get('movingFixture') or '')
PYMOV
)
if [[ -n "$MOVING" ]];then
 phase moving; DISPLAY="$privateDisplay" timeout 65s python "$MOVING/sample-moving.py" "$O/moving" >"$O/moving/readiness.log"
fi
GROUND=$(python - "$R/stage-receipt.json" <<'PYGROUND'
import json,sys
print(json.load(open(sys.argv[1])).get('groundFixture') or '')
PYGROUND
)
if [[ -n "$GROUND" ]];then
 phase ground; DISPLAY="$privateDisplay" timeout 80s python "$GROUND/sample-native-random-item.py" "$O/ground" >"$O/ground/readiness.log"
 python "$GROUND/verify-native-random-item-wire.py" "$O/ground" >"$O/ground/proof.log"
fi
VOXY=$(python - "$R/stage-receipt.json" <<'PYVOXY'
import json,sys
print(json.load(open(sys.argv[1])).get('voxyFixture') or '')
PYVOXY
)
if [[ -n "$VOXY" ]];then
 phase voxy; DISPLAY="$privateDisplay" timeout 65s python "$VOXY/sample-voxy-frame45.py" "$O/voxy" >"$O/voxy/readiness.log"
fi
python - "$O" "$EXPECTED_SHA" <<'PY'
import pathlib,sys,json
p=pathlib.Path(sys.argv[1]);o={'actualStockClientPackSHA1':sys.argv[2],'oneWarmClientSession':True,'terrain':json.load(open(p/'terrain/actual-nine-root-source-projection-proof.json')),'actors':json.load(open(p/'actor/actual-complete-actor-smoke-readiness.json')),'actorWire':json.load(open(p/'actor/actual-complete-actor-native-wire-proof.json'))};f=p/'opaque/actual-opaque-depth-proof.json'
if f.exists():o['opaqueDepth']=json.load(open(f))
for key,name in [('terrainLighting','terrain/actual-native-terrain-lit-comparison.json'),('actorShadowFallback','actor/actual-native-shadow-fallback-proof.json'),('voxy','voxy/actual-voxy-frame45-visibility.json'),('moving','moving/actual-gik-smoke-proof.json'),('ground','ground/actual-native-random-item-wire-proof.json')]:
 f=p/name
 if f.is_file():o[key]=json.load(open(f))
(p/'combined-native-result.json').write_text(json.dumps(o,indent=2));print(p)
PY
