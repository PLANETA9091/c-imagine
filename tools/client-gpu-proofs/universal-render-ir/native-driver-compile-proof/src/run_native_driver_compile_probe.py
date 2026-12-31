#!/usr/bin/env python3
"""Single private RTX driver shader-only probe. No window, draw, game, pack changes."""
import argparse,hashlib,json,os,pathlib,re,resource,signal,subprocess,tempfile,time
P=pathlib.Path
D=P(__file__).resolve().parent.parent
T=D.parent
BASE=T/'common-aggregate-speed-v1'/'candidate-v1'
PACK=BASE/'CIM-LIVE-NATIVE-RENDERER-SOURCE-OPTIMIZED-QA.zip'
EXPECTED_PACK='a900a4401bb58dd7d77dc9cd0aa89459ca4ea1d4'
EXPECTED={
 'text-7.vert':'c097cbee0d162327d00a42bee9435ba1c90dc69962d36239d27a33ccd6cb1557',
 'text-7.frag':'1631b41c7e91c8650f5aef12dce92c2857af555f03fd6ac46cebd96f24d833a7'}
BINARY=D/'native_driver_compile_probe'
NVIDIA= P('/usr/share/glvnd/egl_vendor.d/10_nvidia.json')
HARD_MEM_KIB=850000
MAX_RSS_KIB=2800000
MAX_SECONDS=60
def sha(p,which='sha256'):
    h=hashlib.new(which)
    with p.open('rb') as f:
        for b in iter(lambda:f.read(1024*1024),b''):h.update(b)
    return h.hexdigest()
def mem_available():
    return int(next(x.split()[1] for x in open('/proc/meminfo') if x.startswith('MemAvailable:')))
def proc_rss(pid):
    try:
        lines=P(f'/proc/{pid}/status').read_text().splitlines()
        return int(next(x.split()[1] for x in lines if x.startswith('VmRSS:')))
    except (OSError,StopIteration,ValueError):return 0
def preflight():
    assert sha(PACK,'sha1')==EXPECTED_PACK
    for name,digest in EXPECTED.items(): assert sha(BASE/name)==digest
    assert NVIDIA.is_file()and BINARY.is_file()
    assert mem_available()>=4200000, 'not enough real host memory for bounded probe'
    gpu=subprocess.check_output(['nvidia-smi','--query-gpu=name,memory.free,driver_version','--format=csv,noheader,nounits'],text=True).strip()
    assert gpu.startswith('NVIDIA GeForce RTX 4050 Laptop GPU,') and int(gpu.split(',')[1].strip())>=1500, 'not enough actual GPU memory'
    return {'preflightPassed':True,'exactPackSHA1':EXPECTED_PACK,'expandedActiveVariant':7,
        'stageInputSHA256':EXPECTED,'probeBinarySHA256':sha(BINARY),'gpu':gpu,
        'hostMemAvailableKiB':mem_available(),'hardHostFloorKiB':HARD_MEM_KIB,'probeRSSCapKiB':MAX_RSS_KIB,'hardDeadlineSeconds':MAX_SECONDS,
        'nativeDriverCallsOnly':['EGL surfaceless 1x1 pbuffer','glCompileShader vertex','glCompileShader fragment','glLinkProgram'],
        'scope':'Actual stock native OpenGL path supports GL_ARB_clip_control (native GlDevice and GlHeuristics); use exact RENDERPEARL_DEPTH_IS_ZERO_TO_ONE variant. No actual Minecraft/game/window/draw/owner state.'}
def main():
    global BASE,PACK,EXPECTED_PACK,EXPECTED
    a=argparse.ArgumentParser(description=__doc__)
    a.add_argument('--run',action='store_true')
    a.add_argument('--candidate',choices=('frozen-a900','reserved-alpha-rename-v1','final-main-sine-stream','generic-indexed-small','generic-indexed-lit','generic-indexed-lit-legacy','generic-indexed-moving-lit-recipe','generic-indexed-raw-scene-pose'),default='frozen-a900')
    a=a.parse_args()
    if a.candidate=='reserved-alpha-rename-v1':
        BASE=D/'reserved-alpha-rename-v1'
        PACK=BASE/'CIM-LIVE-NATIVE-RENDERER-RESERVED-IDENTIFIER-QA.zip'
        EXPECTED_PACK='50ab1d8e05ad775bd31b78aad762f0123d6244d5'
        EXPECTED={'text-7.vert':'d6256f70a1daaa0df0a5a943bf9bae3238945cc2ada18c8c9924948977e1ed27',
                  'text-7.frag':'8767630d73a34cd5bda5d77e1aa95d14bca7a5ea244550ce48b1b23e54070c1e'}
    if a.candidate=='final-main-sine-stream':
        BASE=D/'cime-stream-vm'/'candidate-final-main-sine-stream'
        PACK=BASE/'CIM-LIVE-NATIVE-RENDERER-STREAM-VM-QA.zip'
        EXPECTED_PACK='ec17e9f43d8307f20f86c191cda7ee4e7098ba31'
        EXPECTED={'text-7.vert':'213c601e5bf4ac7ee274a05f018401ab2a313a8457512a9185f818ec5c6de553',
                  'text-7.frag':'34990a9f4837c947ed958fdf86b4d3559584d59660e97134d95bf567bf9af300'}
    if a.candidate=='generic-indexed-small':
        BASE=T/'generic-native-indexed-kernel-v1'/'private-small-candidate'
        PACK=BASE/'CIM-GENERIC-NATIVE-INDEXED-KERNEL-QA.zip'
        EXPECTED_PACK='0400b204939099ee6f677095c00bcc864221aa2f'
        EXPECTED={'text-7.vert':'05fa27d0d901599dcf251552612f018b8c011089dbef59a9b9882820726497a5',
                  'text-7.frag':'5fcbea0626caad4bd9bc68d9234a0c8306c68e0b207765294a88818a55b29784'}
    if a.candidate=='generic-indexed-lit':
        BASE=T/'generic-native-indexed-kernel-v1'/'source-light-extension-v1'/'stage-lowercase-native'
        PACK=BASE/'CIM-GENERIC-NATIVE-INDEXED-LIT-QA.zip'
        EXPECTED_PACK='d959914343a9db6945d24ee0b09b6a3a3e667f63'
        EXPECTED={'text-7.vert':'7bfa11827b614625f81e00df78767dee90168090ed30eb594d0b08496a531305',
                  'text-7.frag':'38f67f5ff860576ab2ad22de9a3d09c4c30967101d2b5cbfbcb6674f3e4f0521'}
    if a.candidate=='generic-indexed-lit-legacy':
        BASE=T.parent/'client-native-page-runtime-proof'/'compact-lit-legacy-hud-qa-v1'
        PACK=BASE/'CIM-LEGACY-HUD-COMPACT-QA.zip'
        EXPECTED_PACK='855c8afae136ed7ad25193f144f602cda82d9526'
        EXPECTED={'text-7.vert':'170ea84985328c1165ee93b4627aa872194e3c15fe9d96829870bccc8ad3916c',
                  'text-7.frag':'642d1986ebf4ed357e9b4c16d943c756403c4435cacde76d906c4b4c9222f88c'}
    if a.candidate=='generic-indexed-moving-lit-recipe':
        BASE=T/'generic-native-indexed-kernel-v1'/'source-light-recipe-speed-v1'/'stage'
        PACK=BASE/'CIM-GENERIC-NATIVE-MOVING-LIT-RECIPE-SPEED-QA.zip'
        EXPECTED_PACK='33f595550fbadc5ee1d280ef0e14349b7043351b'
        EXPECTED={'text-7.vert':'64150d932f00ff41c2b2cbab226a451e9540c8be7acc574a8cb082cdd1dd23be',
                  'text-7.frag':'11e324fc430543431faf54c6fe40cea6a683e0e4ff59fb2ef9abcf9b7ede3100'}
    if a.candidate=='generic-indexed-raw-scene-pose':
        BASE=T/'generic-native-indexed-kernel-v1'/'raw-source-pose-v1'/'stage'
        PACK=BASE/'CIM-GENERIC-NATIVE-RAW-SCENE-POSE-QA.zip'
        EXPECTED_PACK='ace57cc0509f2210728b2e2103ef95cda23ad2ef'
        EXPECTED={'text-7.vert':'f2a1a115e8f1e1c3c1a1ca4809b38776d1562363f6b13d425605bf7f1a3f0f09',
                  'text-7.frag':'11e324fc430543431faf54c6fe40cea6a683e0e4ff59fb2ef9abcf9b7ede3100'}
    report=preflight();report['candidate']=a.candidate;print(json.dumps(report,indent=2),flush=True)
    (D/(a.candidate+'-preflight.json')).write_text(json.dumps(report,indent=2)+'\n')
    if not a.run:return
    assert os.environ.get('CIM_PRIVATE_DRIVER_PROBE_CLEARANCE')=='root-authorized','explicit root clearance required'
    # Block core dumps and owner shader cache changes. An actual cold compiler
    # run may allocate substantial RAM, so stop only this process group.
    resource.setrlimit(resource.RLIMIT_CORE,(0,0))
    out=D/('run-'+str(time.time_ns()));out.mkdir()
    with tempfile.TemporaryDirectory(prefix='cim-native-compile-',dir='/tmp')as temp:
        env=dict(os.environ)
        for k in ('DISPLAY','WAYLAND_DISPLAY','XAUTHORITY','LIBGL_ALWAYS_SOFTWARE','GALLIUM_DRIVER','LP_NUM_THREADS','__GLX_VENDOR_LIBRARY_NAME','__EGL_VENDOR_LIBRARY_FILENAMES'):
            env.pop(k,None)
        env.update(__EGL_VENDOR_LIBRARY_FILENAMES=str(NVIDIA),EGL_PLATFORM='surfaceless',
                   __GL_SHADER_DISK_CACHE='0',__GL_SHADER_DISK_CACHE_PATH=temp,
                   MESA_SHADER_CACHE_DISABLE='true')
        start=time.monotonic();peak=0;low=mem_available();stop=None
        with (out/'native-driver.log').open('wb')as log,(out/'memory-trace.tsv').open('w',buffering=1)as trace:
            trace.write('seconds\tpid_rss_KiB\thost_available_KiB\n')
            child=subprocess.Popen([str(BINARY),str(BASE/'text-7.vert'),str(BASE/'text-7.frag')],env=env,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
            try:
                while child.poll() is None:
                    rss=proc_rss(child.pid);avail=mem_available();elapsed=time.monotonic()-start
                    peak=max(peak,rss);low=min(low,avail)
                    trace.write(f'{elapsed:.4f}\t{rss}\t{avail}\n')
                    if avail<HARD_MEM_KIB:stop='HOST_HARD_FLOOR';break
                    if rss>MAX_RSS_KIB:stop='PROBE_RSS_CAP';break
                    if elapsed>MAX_SECONDS:stop='PROBE_DEADLINE';break
                    time.sleep(.10)
            finally:
                if child.poll() is None:
                    os.killpg(child.pid,signal.SIGTERM)
                    try:child.wait(.5)
                    except subprocess.TimeoutExpired:os.killpg(child.pid,signal.SIGKILL);child.wait()
        logText=(out/'native-driver.log').read_text(errors='replace')
        peaks=[int(x)for x in re.findall(r'peakRSSKiB=(\d+)',logText)]
        report.update({'returncode':child.returncode,'stopReason':stop,'elapsedSeconds':time.monotonic()-start,
            'peakObservedProbeRSSKiB':max([peak]+peaks),'lowestHostMemAvailableKiB':low,
            'actualNativeNvidiaDriverVerified':'RENDERER NVIDIA' in logText,
            'actualDriverCompileLinkPassed':child.returncode==0 and 'PASS_SHADER_ONLY_NO_DRAW' in logText,
            'nativeDriverStageEvents':[x for x in logText.splitlines()if x.startswith(('RENDERER ','GL ','START_','END_','PASS_','FAIL '))],
            'actualGameLaunch':False,'actualDrawMeasured':False,'ownerPackChanged':False})
        (out/'proof.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report,indent=2),flush=True)
if __name__=='__main__':main()
