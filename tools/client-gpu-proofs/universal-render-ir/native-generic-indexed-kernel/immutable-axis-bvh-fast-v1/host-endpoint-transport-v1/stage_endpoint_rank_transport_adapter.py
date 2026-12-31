#!/usr/bin/env python3
"""Strict source-only optional endpoint wire adapter. Original source-specific
admissions and original Generation.transcode/reverse/transcodePatch untouched.
Call the new Page-specific patch converter for an endpoint wire; never old
Generation.transcodePatch, which cannot know this page's immutable encoding.
"""
import argparse,hashlib,pathlib
P=pathlib.Path
EXPECTED='f9254bcf3054019f96e02f7ca456284cee63a4d0b09741e58ad781d3eebc0eb4'
def once(s,a,b):
 if s.count(a)!=1:raise ValueError('exact original rank transport anchor drift: '+a[:100])
 return s.replace(a,b)
def transform(s):
 s=once(s,'        public Page transcode(byte[] source,String trustedOriginalMapSha){','''        /** Optional immutable source endpoint wire encoding. Preserve the
         * canonical original source ABI1 identity and checks; no source visual
         * operation is performed. Use Page.transcodePatch for this page. */
        public Page transcodeEndpoint(byte[] source,String trustedOriginalMapSha){
            if(source.length!=MAP||!hash(source).equals(trustedOriginalMapSha))throw new IllegalArgumentException("Canonical source GIK endpoint receipt digest");
            verifyGik(source,oldInverse);
            var endpoint=NativeGikEndpointGeometryAdmission.qualify(source,original,trustedOriginalMapSha);
            byte[] out=endpoint.rankWire(rank,tail);
            if(!Arrays.equals(source,NativeGikEndpointGeometryAdmission.reverseRank(out,original,rank,tail,trustedOriginalMapSha)))
                throw new IllegalArgumentException("Canonical source endpoint wire reverse mismatch");
            return new Page(this,trustedOriginalMapSha,out,endpoint);
        }
        public byte[] reverseEndpoint(byte[] wire,String expectedOriginalSha){
            byte[] canonical=NativeGikEndpointGeometryAdmission.reverseRank(wire,original,rank,tail,expectedOriginalSha);
            verifyGik(canonical,oldInverse);return canonical;
        }
        public Page transcode(byte[] source,String trustedOriginalMapSha){''')
 s=once(s,'private final Generation generation;private final String originalMapSha;private final byte[] nativeMap;','private final Generation generation;private final String originalMapSha;private final byte[] nativeMap;private final NativeGikEndpointGeometryAdmission.Qualified endpoint;')
 s=once(s,'private Page(Generation g,String source,byte[] wire){generation=g;originalMapSha=source;nativeMap=wire.clone();}','''private Page(Generation g,String source,byte[] wire){this(g,source,wire,null);}
        private Page(Generation g,String source,byte[] wire,NativeGikEndpointGeometryAdmission.Qualified endpoint){generation=g;originalMapSha=source;nativeMap=wire.clone();this.endpoint=endpoint;}
        public int geometryABI(){return endpoint==null?1:endpoint.geometryABI();}
        /** Page-specific conversion is mandatory for endpoint-encoded pages.
         * Even unchanged original source cells in a dirty rectangle must
         * preserve this page's immutable endpoint wire bytes. */
        public NativeRenderPageSession.Patch transcodePatch(NativeRenderPageSession.Patch p){
            if(endpoint==null)return generation.transcodePatch(p);
            return new NativeRenderPageSession.Patch(p.x(),p.y(),p.width(),p.height(),endpoint.rankPatch(p.x(),p.y(),p.width(),p.height(),p.colors(),generation.rank,generation.tail));
        }''')
 return s

def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('original',type=P);ap.add_argument('out',type=P);a=ap.parse_args();b=a.original.read_bytes()
 if hashlib.sha256(b).hexdigest()!=EXPECTED:raise ValueError('exact root original source rank transport digest mismatch')
 s=transform(b.decode());a.out.parent.mkdir(parents=True,exist_ok=True);a.out.write_text(s);print('private authored source adapter SHA256',hashlib.sha256(a.out.read_bytes()).hexdigest())
if __name__=='__main__':main()
