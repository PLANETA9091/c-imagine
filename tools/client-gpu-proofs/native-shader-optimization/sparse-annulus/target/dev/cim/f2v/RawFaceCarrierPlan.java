package dev.cim.f2v;
import java.util.*;

/** Safe, private reference plan for an optional medium-distance sparse tile.
 * The server enumerates raw owner cell/face carrier addresses only; all CT,
 * geometry crop, visibility, color and light calculation remain client-side.
 * The existing elected raw relay is mandatory for every refused plan. */
public final class RawFaceCarrierPlan {
    public static final int MAX_CARRIERS=48;
    public static final double RETAIN_MIN=14,ENTER_MIN=16,RETAIN_MAX=24,ENTER_MAX=22,REACH_MARGIN=2;
    private static final int CC_CASING=45903,CC_BASE=48305;
    public enum Mode {RAW,FACES,NONE}
    public record Eye(double x,double y,double z,double actualMaxReach,boolean ordinaryAttachedCamera){
        boolean valid(){return ordinaryAttachedCamera&&Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z)&&Double.isFinite(actualMaxReach)&&actualMaxReach>=0;}
    }
    public record Tile(int x,int y,int z){}
    /** Native Direction ordinal is DOWN=0, UP=1, NORTH=2, SOUTH=3, WEST=4, EAST=5.
     * Each orientation-zero stock map carrier remains physically inside its owner cell.
     * The shader decodes the opposite source face and the explicit piece overlay. */
    public record Face(int x,int y,int z,int direction,int piece){}
    public record Plan(Mode mode,Tile tile,boolean visible,List<Face> faces,List<Integer> pieces,String reason){
        public Plan{faces=List.copyOf(faces);pieces=List.copyOf(pieces);}
        public boolean direct(){return mode==Mode.FACES;}
    }
    public record Delta(boolean replaceMode,List<Face> remove,List<Face> add,List<Integer> retirePieces,List<Integer> addPieces){
        public Delta{remove=List.copyOf(remove);add=List.copyOf(add);retirePieces=List.copyOf(retirePieces);addPieces=List.copyOf(addPieces);}
    }
    private RawFaceCarrierPlan(){}
    static int r(byte[] b,int p,int n){return RawFacePieceFooter.read(b,p,n);}
    private static Tile tile(byte[] b){
        int[] a=new int[3];for(int i=0;i<3;i++){int q=r(b,12+4*i,4);if(q<0)return null;a[i]=q-64_000_000;if(a[i]< -30_000_000||a[i]>30_000_000||a[i]%8!=0)return null;}return new Tile(a[0],a[1],a[2]);
    }
    private static Plan raw(Tile tile,boolean visible,String why){return new Plan(Mode.RAW,tile,visible,List.of(),List.of(),why);}
    private static boolean fullProgram(byte[] b,int state){
        if(state==CC_CASING)return true;
        int g=r(b,122,2),gu=r(b,136,2),nf=r(b,g+9,2),np=r(b,g+11,2),fo=r(b,g+18,2),po=r(b,g+20,2);
        if(nf<0||nf>2251||np!=0||fo!=96||po!=fo+29*nf||r(b,g+28,2)!=gu||po>gu)return false;
        int lo=0,hi=nf-1;while(lo<=hi){int m=(lo+hi)/2,p=g+fo+29*m,id=r(b,p,3);if(id<1)return false;if(id<state){lo=m+1;continue;}if(id>state){hi=m-1;continue;}
            if(r(b,p+3,1)!=0||r(b,p+4,1)!=1)return false;
            for(int i=0;i<6;i++){int at=p+5+4*i,uv=r(b,at+2,1);if(r(b,at,2)<1||uv<0||uv>=12||r(b,at+3,1)!=1)return false;}return true;
        }return false;
    }
    private static int pieces(int state,int material,int aux,byte[] b){
        if(aux==1)return material==0&&fullProgram(b,state)?1:-1;
        if(aux!=5)return -1;
        if(material!=CC_CASING&&material!=CC_BASE)return -1;
        if((state&1)==0)return -1;
        if(state>=48307&&state<=48321)return 4;
        if(state>=48323&&state<=48333)return 2;
        return -1;
    }
    static double min2(Eye e,int x,int y,int z){
        double dx=Math.max(0,Math.max(x-e.x,e.x-(x+1))),dy=Math.max(0,Math.max(y-e.y,e.y-(y+1))),dz=Math.max(0,Math.max(z-e.z,e.z-(z+1)));return dx*dx+dy*dy+dz*dz;
    }
    static double max2(Eye e,int x,int y,int z){
        double dx=Math.max(Math.abs(x-e.x),Math.abs(x+1-e.x)),dy=Math.max(Math.abs(y-e.y),Math.abs(y+1-e.y)),dz=Math.max(Math.abs(z-e.z),Math.abs(z+1-e.z));return dx*dx+dy*dy+dz*dz;
    }
    public static Plan choose(byte[] canonical,Eye eye,boolean wasDirect){
        if(!RawFacePieceFooter.canonical(canonical))return raw(null,false,"uncertified canonical envelope");
        boolean visible=canonical[143]==1;Tile tile=tile(canonical);if(tile==null)return raw(null,visible,"tile coordinates");
        if(eye==null||!eye.valid())return raw(tile,visible,"detached or unknown camera/reach");
        // Existing far relay enforces reach exclusion. Keep ≥14 measured blocks,
        // including >1.25-block reanchor drift and configurable actual reach margin.
        double min=Math.max(wasDirect?RETAIN_MIN:ENTER_MIN,eye.actualMaxReach+REACH_MARGIN+(wasDirect?0:2));
        double max=wasDirect?RETAIN_MAX:ENTER_MAX;if(min>=max)return raw(tile,visible,"reach excludes face route");
        double minSq=min*min,maxSq=max*max;int used=r(canonical,134,2);var faces=new ArrayList<Face>();var pieceSet=new TreeSet<Integer>();
        for(int y=2;y<10;y++)for(int z=2;z<10;z++)for(int x=2;x<10;x++){
            int id=r(canonical,144+2*((y*12+z)*12+x),2);if(id<0||id>=used)return raw(tile,visible,"invalid cell index");
            int at=3600+10*id,state=r(canonical,at,3),w=r(canonical,at+3,2),mat=r(canonical,at+5,3),shape=r(canonical,at+8,2);
            if(state<0||w<0||mat<0||shape<0)return raw(tile,visible,"invalid dictionary cell");
            if(id==0||state==0)continue; // Unknown source cells remain explicit DDA refusals.
            int aux=w%18;if(aux==2||aux==3||aux==6||aux==7)continue; // Original raw DDA handles these exact contexts.
            if(aux!=1&&aux!=5)return raw(tile,visible,"unsupported owner geometry lane");
            if((shape&8192)!=0)return raw(tile,visible,"unknown owner shape");
            int pieces=pieces(state,mat,aux,canonical);if(pieces<1)return raw(tile,visible,"uncertified owner geometry");
            if(faces.size()+6*pieces>MAX_CARRIERS)return raw(tile,visible,"carrier budget");
            int wx=tile.x+x-2,wy=tile.y+y-2,wz=tile.z+z-2;
            if(min2(eye,wx,wy,wz)<minSq||max2(eye,wx,wy,wz)>maxSq)return raw(tile,visible,"reach or distance envelope");
            for(int p=0;p<pieces;p++){pieceSet.add(p);for(int d=0;d<6;d++)faces.add(new Face(wx,wy,wz,d,p));}
        }
        if(faces.isEmpty())return new Plan(Mode.NONE,tile,visible,List.of(),List.of(),"no raw owner geometry");
        return new Plan(Mode.FACES,tile,visible,faces,new ArrayList<>(pieceSet),"all owner cells in safe sparse envelope");
    }
    public static Delta delta(Plan prior,Plan next){
        boolean replace=prior==null||prior.mode!=next.mode||!Objects.equals(prior.tile,next.tile);
        List<Face> p=prior==null?List.of():prior.faces;List<Integer> q=prior==null?List.of():prior.pieces;
        var remove=new ArrayList<>(p);var add=new ArrayList<>(next.faces);var retirePiece=new ArrayList<>(q);var addPiece=new ArrayList<>(next.pieces);
        if(!replace){remove.removeAll(next.faces);add.removeAll(p);retirePiece.removeAll(next.pieces);addPiece.removeAll(q);}
        return new Delta(replace,remove,add,retirePiece,addPiece);
    }
}
