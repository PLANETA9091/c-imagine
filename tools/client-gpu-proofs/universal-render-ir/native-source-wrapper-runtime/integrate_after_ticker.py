#!/usr/bin/env python3
"""Create a PRIVATE copy of the exact source ticker fixture with an optional
source-only wrapper graph job after all eight ticker captures. Original ticker
capture loop, camera, atlas readback and snapshots are unchanged. Never launch.
"""
import argparse,pathlib
p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();s=a.source.read_text();old='Path out;long last=Long.MIN_VALUE;int snapshots;boolean done;';assert s.count(old)==1;s=s.replace(old,old+'private dev.cim.wrappercapture.NativeWrapperCaptureAll.Job wrappers;private int tickerCountAtEight;')
old='  long time=mc.level.getGameTime();if(time==last)return;';assert s.count(old)==1
s=s.replace(old,'''  if(snapshots>=8){
   boolean success=false,finished=false;
   try{
    if(wrappers==null){String plan=System.getProperty("cim.wrapperCapturePlan"),registry=System.getProperty("cim.wrapperCaptureRegistry"),meta=System.getProperty("cim.wrapperCaptureMetadata");if(plan==null||registry==null||meta==null)throw new IllegalStateException("source wrapper capture inputs absent");wrappers=new dev.cim.wrappercapture.NativeWrapperCaptureAll.Job(mc,out.resolve("wrapper-resources"),Path.of(plan),Path.of(registry),Path.of(meta));}
    if(wrappers.step(2048)){success=true;finished=true;}
   }catch(Throwable failure){Files.writeString(out.resolve("wrapper-failure.txt"),failure.toString(),StandardOpenOption.CREATE_NEW);finished=true;}
   if(finished){Files.writeString(out.resolve("complete.json"),JSON.toJson(Map.of("actualSourceNativeReadback",true,"snapshots",snapshots,"nativeTickerCount",tickerCountAtEight,"sourceWorldModified",false,"actualSourceWrapperResourceCaptureComplete",success)),StandardOpenOption.CREATE_NEW);done=true;}
   return;
  }
  long time=mc.level.getGameTime();if(time==last)return;''')
old='if(snapshots>=8){Files.writeString(out.resolve("complete.json"),JSON.toJson(Map.of("actualSourceNativeReadback",true,"snapshots",snapshots,"nativeTickerCount",tickers.size(),"sourceWorldModified",false)),StandardOpenOption.CREATE_NEW);done=true;}';assert s.count(old)==1
s=s.replace(old,'''if(snapshots>=8){tickerCountAtEight=tickers.size();Files.writeString(out.resolve("ticker-complete.json"),JSON.toJson(Map.of("actualSourceNativeReadback",true,"snapshots",snapshots,"nativeTickerCount",tickers.size(),"sourceWorldModified",false)),StandardOpenOption.CREATE_NEW);}''')
assert not a.out.exists();a.out.parent.mkdir(parents=True,exist_ok=True);a.out.write_text(s)
