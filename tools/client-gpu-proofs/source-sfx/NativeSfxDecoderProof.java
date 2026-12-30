import com.google.gson.*;
import java.nio.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.ZipFile;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.client.sounds.JOrbisAudioStream;
import org.lwjgl.BufferUtils;
import static org.lwjgl.openal.AL10.*;
import static org.lwjgl.openal.ALC10.*;
import org.lwjgl.openal.*;
import static org.lwjgl.openal.SOFTLoopback.*;
/** Actual stock 26.3 native sound registration/decoder and OpenAL loopback.
 * Does not open a real output device, nor claim in-game world delivery. */
public class NativeSfxDecoderProof{
    record Pcm(byte[] bytes,int channels,int rate){}
    static int checks;
    static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(b));}
    static Pcm decode(ZipFile zip,String path)throws Exception{
        var e=zip.getEntry(path);
        check(e!=null,"native sound resource absent "+path);
        byte[] raw=zip.getInputStream(e).readAllBytes();
        String id=path.substring(path.lastIndexOf('/')+1,path.length()-4);
        check(sha(raw).equals(id),"exact source local OggS identity");
        try(var stream=new JOrbisAudioStream(zip.getInputStream(e))){
            var fmt=stream.getFormat();var b=stream.readAll();byte[] pcm=new byte[b.remaining()];b.get(pcm);
            check(pcm.length>0&&pcm.length%2==0&&fmt.getSampleSizeInBits()==16,"native PCM format");
            return new Pcm(pcm,fmt.getChannels(),(int)fmt.getSampleRate());
        }
    }
    static double correlate(short[] x,short[] y){
        int n=Math.min(x.length,8192);double best=-1;
        for(int shift=0;shift<512&&shift+n<=y.length;shift++){
            double xx=0,yy=0,xy=0,ax=0,ay=0;
            for(int i=0;i<n;i++){double a=x[i],b=y[i+shift];xx+=a*a;yy+=b*b;xy+=a*b;ax+=a;ay+=b;}
            double d=Math.sqrt(Math.max(0,xx-ax*ax/n)*Math.max(0,yy-ay*ay/n));
            if(d>0)best=Math.max(best,(xy-ax*ay/n)/d);
        }
        return best;
    }
    static Map<String,Object> loop(Pcm pcm)throws Exception{
        check(pcm.channels()==1,"mono local source SFX expected");
        // Explicit loopback extension: do not call alcOpenDevice or enumerate physical output.
        ALC.createCapabilities(0L);
        long dev=alcLoopbackOpenDeviceSOFT((ByteBuffer)null);
        check(dev!=0,"OpenAL isolated loopback available");long ctx=0;int source=0,buffer=0;
        try{
            ALCCapabilities caps=ALC.createCapabilities(dev);
            check(alcIsRenderFormatSupportedSOFT(dev,pcm.rate(),ALC_MONO_SOFT,ALC_SHORT_SOFT),"actual loopback format");
            var attr=BufferUtils.createIntBuffer(7);
            attr.put(ALC_FORMAT_CHANNELS_SOFT).put(ALC_MONO_SOFT).put(ALC_FORMAT_TYPE_SOFT).put(ALC_SHORT_SOFT).put(ALC_FREQUENCY).put(pcm.rate()).put(0).flip();
            ctx=alcCreateContext(dev,attr);check(ctx!=0&&alcMakeContextCurrent(ctx),"private loopback context");
            AL.createCapabilities(caps);
            buffer=alGenBuffers();source=alGenSources();
            var in=BufferUtils.createByteBuffer(pcm.bytes().length).order(ByteOrder.nativeOrder());in.put(pcm.bytes()).flip();
            alBufferData(buffer,AL_FORMAT_MONO16,in,pcm.rate());
            alSourcei(source,AL_BUFFER,buffer);alSourcei(source,AL_SOURCE_RELATIVE,AL_TRUE);alSourcef(source,AL_GAIN,1);alSourcef(source,AL_PITCH,1);alSourcef(source,AL_ROLLOFF_FACTOR,0);
            alSourcePlay(source);check(alGetError()==AL_NO_ERROR,"actual native playback starts");
            short[] out=new short[pcm.bytes().length/2+2048];
            alcRenderSamplesSOFT(dev,out,out.length);
            check(alGetError()==AL_NO_ERROR,"actual loopback playback sample");
            var sb=ByteBuffer.wrap(pcm.bytes()).order(ByteOrder.nativeOrder()).asShortBuffer();short[] original=new short[sb.remaining()];sb.get(original);
            double c=correlate(original,out);int peak=0;for(short v:out)peak=Math.max(peak,Math.abs((int)v));
            check(c>.95&&peak>0,"actual decoded source SFX reaches loopback");
            return Map.of("samples",out.length,"originalSamples",original.length,"correlation",c,"peak",peak,"sampleRate",pcm.rate(),"physicalOutputOpened",false);
        }finally{
            if(source!=0)alDeleteSources(source);if(buffer!=0)alDeleteBuffers(buffer);
            if(ctx!=0){alcMakeContextCurrent(0L);alcDestroyContext(ctx);}alcCloseDevice(dev);
        }
    }
    public static void main(String[] args)throws Exception{
        Path pack=Path.of(args[0]),out=Path.of(args[1]);
        var gson=new GsonBuilder().registerTypeAdapter(SoundEventRegistration.class,new SoundEventRegistrationSerializer()).create();
        var paths=new TreeSet<String>();var eventFiles=new TreeMap<String,List<String>>();int eventRefs=0;long pcmBytes=0;var decoderRows=new TreeMap<String,Object>();
        try(var zip=new ZipFile(pack.toFile())){
            var defs=JsonParser.parseString(new String(zip.getInputStream(zip.getEntry("assets/cim-audio/sounds.json")).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            for(var e:defs.entrySet()){
                check(e.getKey().startsWith("source_1211/"),"only scoped source effects");
                var registered=gson.fromJson(e.getValue(),SoundEventRegistration.class);
                var files=new ArrayList<String>();
                for(var s:registered.getSounds()){
                    eventRefs++;
                    if(s.getType()==Sound.Type.SOUND_EVENT){check(defs.has(s.getLocation().getPath()),"native nested event exists");continue;}
                    var p=s.getPath();String path="assets/"+p.getNamespace()+"/"+p.getPath();
                    check(zip.getEntry(path)!=null,"native parsed resource path exists");paths.add(path);files.add(path);
                }
                eventFiles.put(e.getKey(),files);
            }
            check(defs.size()==516&&paths.size()==958,"full exact source SFX definitions/bytes");
            for(String p:paths){
                Pcm pcm=decode(zip,p);pcmBytes+=pcm.bytes().length;
                decoderRows.put(p,Map.of("decodedPCMBytes",pcm.bytes().length,"channels",pcm.channels(),"sampleRate",pcm.rate(),"decodedPCMSha256",HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pcm.bytes()))));
            }
            var b=decode(zip,eventFiles.get("source_1211/biomesoplenty/block.pus_bubble.pop").get(0));
            var wood=decode(zip,eventFiles.get("source_1211/minecraft/block.wood.hit").get(0));
            var o=new LinkedHashMap<String,Object>();o.put("nativeDefinitions",defs.size());o.put("nativeEventRefs",eventRefs);o.put("nativeDecodedFiles",paths.size());o.put("totalNativePCMBytes",pcmBytes);
            o.put("bopLoopback",loop(b));o.put("woodLoopback",loop(wood));o.put("checks",checks);o.put("sourceFiles",decoderRows);
            Files.writeString(out,new Gson().toJson(o));System.out.println("PASS "+checks+" actual stock native registration/decoder + two isolated OpenAL loopback samples; PCM bytes="+pcmBytes);
        }
    }
}
