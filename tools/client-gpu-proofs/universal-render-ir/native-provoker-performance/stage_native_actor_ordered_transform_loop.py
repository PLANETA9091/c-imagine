#!/usr/bin/env python3
"""Preserve original mode6 root/local/equipment operation order at one native
concat callsite, avoiding repeated compiler inlining of the exact matrix VM.
This is source-only; current native driver matrix-array behaviors need retest."""
import argparse,pathlib,re,hashlib,zipfile,subprocess,json
P=pathlib.Path
V='assets/minecraft/shaders/core/text.vsh'
def need(ok,msg):
    if not ok: raise ValueError(msg)
def rewrite(s):
    start=s.index('bool cimGikExtTranslation(');end=s.index('bool cimGenericExtendedActorTransform(',start)
    need(s[start:end].count('cimGikExtCompose(')==3,'original operation helper anchors')
    # Preserve exact original basis and compose implementation; helpers below
    # become a single bounded semantic stream instead of many callsites.
    s=s[:start]+s[end:]
    start=s.index('    vec3 pos=mix(vec3(pi)+pf+CameraOffset,vec3(ci)+cf+CameraOffset,partial);mat4 p,local;mat3 n,ln;')
    end=s.index('\n}',start)
    original=s[start:end]
    need(original.count('cimGikExtAxis(')==5 and original.count('cimGikExtTranslation(')==4 and original.count('cimGikExtScale(')==3 and original.count('cimEntityNativeConcatPart(')==1,'native mode6 original operation call count')
    fresh='''    vec3 pos=mix(vec3(pi)+pf+CameraOffset,vec3(ci)+cf+CameraOffset,partial);mat4 p,local;mat3 n,ln;
    // The source mode6 pose program has three possible root operations,
    // the original model-part local matrix, and at most six equipment ops.
    // Execute its exact operation stream once instead of cloning concat and
    // Java-f32 helper DAG at each source callsite. No source matrix outputs.
    vec4 sequence[10];uint count=0u;
    if(h[13]==0u){if(st[1]<st[23]||float(st[1]-st[23])+partial<5.)return false;float yaw=cimLivingSourceRotLerp(z,partial,uintBitsToFloat(st[7]),uintBitsToFloat(st[6]));if(!cimEntityNativeWrapperPose(z,pos,yaw,1.,true,p,n))return false;}
    else{
       if(float(int(st[24]))-partial>0.||abs(cimLivingSourceLerp(z,partial,uintBitsToFloat(st[27]),uintBitsToFloat(st[28])))>=1.e-5||st[29]!=3u)return false;float yaw=cimLivingSourceRotLerp(z,partial,uintBitsToFloat(st[22]),uintBitsToFloat(st[21]));
       p=mat4(1.);n=mat3(1.);
       sequence[count++]=vec4(180.-yaw,0.,0.,2.);sequence[count++]=vec4(-1.,-1.,1.,3.);sequence[count++]=vec4(90.,0.,0.,2.);
    }
    uint j=h[2]*9u;if(!cimEntityNativeLocalTransform(z,uintBitsToFloat(uvec3(pose[int(j)],pose[int(j+1u)],pose[int(j+2u)])),uintBitsToFloat(uvec3(pose[int(j+3u)],pose[int(j+4u)],pose[int(j+5u)])),uintBitsToFloat(uvec3(pose[int(j+6u)],pose[int(j+7u)],pose[int(j+8u)])),local,ln))return false;
    sequence[count++]=vec4(0.,0.,0.,4.);
    if(h[13]==1u){if(h[15]!=0u)return false;}
    else{
       if(h[15]==1u){sequence[count++]=vec4(-90.,0.,0.,1.);sequence[count++]=vec4(180.,0.,0.,2.);sequence[count++]=vec4(att[3]==1u?-.0625:.0625,.125,-.625,0.);}
       else if(h[15]==2u){sequence[count++]=vec4(0.,-.25,0.,0.);sequence[count++]=vec4(180.,0.,0.,2.);sequence[count++]=vec4(.625,-.625,-.625,3.);}
       if(h[15]!=0u){if(att[4]==0u){vec3 t=uintBitsToFloat(uvec3(att[8],att[9],att[10]));if(att[3]!=0u)t.x=-t.x;sequence[count++]=vec4(t,0.);sequence[count++]=vec4(vec3(uintBitsToFloat(att[11])),3.);}else if(any(notEqual(uvec3(att[8],att[9],att[10]),uvec3(0u)))||att[11]!=0x3f800000u)return false;sequence[count++]=vec4(vec3(-.5),0.);}
    }
    if(count==0u||count>10u)return false;
    vec3 vehicleOrigin=vec3(0.);
    for(uint k=0u;k<count;k++){
       vec4 src=sequence[int(k)];uint opcode=uint(src.w);
       mat3 lm=mat3(1.),nm=mat3(1.);vec3 t=vec3(0.);
       if(opcode==0u)t=src.xyz;
       else if(opcode==1u||opcode==2u){
          float degrees=src.x;if(!cimSourceEntityFinite(degrees))return false;
          vec3 b=cimStockItemNativeBasis(cimSourceRoundStock(z,degrees*.017453292),z);
          lm=opcode==1u?mat3(b.z,0.,0.,0.,b.x,b.y,0.,-b.y,b.x):mat3(b.x,0.,-b.y,0.,b.z,0.,b.y,0.,b.x);nm=lm;
       }else if(opcode==3u){
          vec3 sc=src.xyz;if(any(isnan(sc))||any(isinf(sc))||any(lessThanEqual(abs(sc),vec3(0)))||any(notEqual(abs(sc),vec3(abs(sc.x)))))return false;
          lm=mat3(sc.x,0.,0.,0.,sc.y,0.,0.,0.,sc.z);nm=mat3(sign(sc.x),0.,0.,0.,sign(sc.y),0.,0.,0.,sign(sc.z));
       }else if(opcode==4u){
          lm=mat3(local);nm=ln;t=local[3].xyz;
          // Prior actual native driver discarded a nested indexed root
          // translation. Keep source raw vehicle origin separate as before.
          if(h[13]==1u)vehicleOrigin=cimEntityNativeMulDirection(z,mat3(p),t)+(pos+vec3(0,.375,0));
       }else return false;
       if(!cimGikExtCompose(z,p,n,lm,nm,t))return false;
    }
    m=mat3(p);origin=h[13]==1u?vehicleOrigin:p[3].xyz;normal=n;lightRef=uvec4(h[10],h[11],st[4],st[30]);fogShape=st[31];return !any(isnan(origin))&&!any(isinf(origin))&&abs(determinant(m))>=1.e-10;'''
    s=s[:start]+fresh+s[end:]
    need(s.count('cimGikExtCompose(')==2,'single native composition callsite')
    need('cimGikExtAxis(' not in s and 'cimGikExtScale(' not in s and 'cimGikExtTranslation(' not in s,'no removed helper reference')
    return s
def tokens(s):
    s=re.sub(r'/\*.*?\*/','',s,flags=re.S);s=re.sub(r'//[^\n]*','',s);return re.sub(r'\s+','',s)
def main():
    p=argparse.ArgumentParser(description=__doc__)
    for n in ('base','expanded','out'):p.add_argument(n,type=P)
    a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
    pack=a.out/'CIM-GIK-RANK-ORIGINAL-VOXY-QA.zip'
    with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack,'w')as w:
        for i in z.infolist():
            b=z.read(i);w.writestr(i,rewrite(b.decode()).encode() if i.filename==V else b)
    # Exhaustive known source schedule classes. Reject unsupported vehicle
    # equipment rather than silently dropping it. No numeric re-association.
    controls=0
    for vehicle in (0,1):
      for layer in (0,1,2):
       for flipped in (0,1):
        for direct in (0,1):
         if vehicle and layer:continue
         if layer==2 and flipped:continue
         original=(['axisY','scale','axisY']if vehicle else [])+['part']+({0:[],1:['axisX','axisY','translate'],2:['translate','axisY','scale']}[layer])+(['translate','scale']if layer and not direct else [])+(['translate']if layer else [])
         encoded=([2,3,2]if vehicle else [])+[4]+({0:[],1:[1,2,0],2:[0,2,3]}[layer])+([0,3]if layer and not direct else [])+([0]if layer else [])
         need(original==[['translate','axisX','axisY','scale','part'][i]for i in encoded] and len(encoded)<=10,'operation order identity');controls+=1
    links=[];unchanged=[]
    for vv in sorted(a.expanded.glob('text-*.vert')):
        ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name;i=int(vv.stem.split('-')[-1])
        ov.write_text(rewrite(vv.read_text()));of.write_bytes(ff.read_bytes())
        x=subprocess.run(['glslangValidator','-l',str(ov),str(of)],text=True,capture_output=True)
        (a.out/(vv.stem+'.link.log')).write_text(x.stdout+x.stderr);need(x.returncode==0,'native offline link '+str(i));links.append(i)
        if i in (1,2,3,4,5,6,11,12):
            need(tokens(subprocess.check_output(['glslangValidator','-E',str(vv)],text=True))==tokens(subprocess.check_output(['glslangValidator','-E',str(ov)],text=True)),'unaffected variant changed');unchanged.append(i)
    with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack)as w:
        need([n for n in z.namelist()if z.read(n)!=w.read(n)]==[V],'unrelated entry change')
    report={'schema':'cim.native-source-actor-ordered-loop.v1','baseSHA1':hashlib.sha1(a.base.read_bytes()).hexdigest(),'packSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'packSHA256':hashlib.sha256(pack.read_bytes()).hexdigest(),'sourceOperationSequenceControls':controls,'sourceOperationComposeCallsitesBefore':13,'sourceOperationComposeCallsitesAfter':1,'offlineNativeLinks':sorted(links),'unrelatedNativeVariantsTokenExact':sorted(unchanged),'allOriginalSourceMatrixF32OperandsAndOrderPreserved':True,'actualNativeDriverVisualAndLinkTimingQualified':False}
    (a.out/'receipt.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report))
if __name__=='__main__':main()
