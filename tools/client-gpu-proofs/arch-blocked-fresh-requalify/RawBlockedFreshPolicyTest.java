package dev.cim.f2v;
import java.util.*;
public final class RawBlockedFreshPolicyTest {
 public static void main(String[] args) {
  int checks=0;
  for(int m=0;m<64;m++){
   boolean[] v=new boolean[6]; for(int i=0;i<6;i++)v[i]=(m&(1<<i))!=0;
   if(RawBlockedFreshPolicy.request(v[0],v[1],v[2],v[3],v[4],v[5])!=(m==63))throw new AssertionError(m);checks++;
  }
  UUID a=new UUID(1,1),b=new UUID(1,2),c=new UUID(1,3);
  Map<Integer,UUID> old=Map.of(5,a,6,b);
  for(int live=0;live<4;live++)for(int x=0;x<3;x++)for(int y=0;y<3;y++){
   final int mask=live;
   Map<Integer,UUID> fresh=new HashMap<>();
   if(x!=0)fresh.put(5,x==1?a:c);if(y!=0)fresh.put(6,y==1?b:c);
   fresh.put(7,c); // new original exact display is permitted
   boolean expected=((mask&1)==0||x==1)&&((mask&2)==0||y==1);
   if(RawBlockedFreshPolicy.hiddenCovered(old,fresh,(id,uuid)->id==5?(mask&1)!=0:(mask&2)!=0)!=expected)
    throw new AssertionError("hidden originals "+mask+" "+x+" "+y);checks++;
  }
  // Archived OFF timeline after seq2: blocked only (not active), missing fallback
  // authority may not prevent asking new full exact source; stale receiver alone
  // must never activate. Fresh all-conditions request is opt-in only.
  if(!RawBlockedFreshPolicy.request(true,true,true,true,true,true)||RawBlockedFreshPolicy.request(false,true,true,true,true,true)||
     RawBlockedFreshPolicy.request(true,true,false,true,true,true)||RawBlockedFreshPolicy.request(true,true,true,true,false,true))throw new AssertionError("arch state");
  checks+=4;System.out.println("RawBlockedFreshPolicy actual Java "+checks+" checks passed (64 guard combinations, 36 identity combinations, 4 archived policy cases).");
 }
}
