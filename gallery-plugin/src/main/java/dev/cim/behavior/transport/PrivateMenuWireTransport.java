package dev.cim.behavior.transport;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * One independently authenticated original source actor's private menu wire.
 * Distinct listener, secret, domain and capability from the public behavior
 * ledger. No registry/world/other-viewer operation or unauthenticated actor
 * allocation is representable. Never expose this loopback credential to the
 * Minecraft client. Pure Java wire shared by source and target JVMs.
 */
public final class PrivateMenuWireTransport {
 private static final InetAddress LOOPBACK;
 static{try{LOOPBACK=InetAddress.getByAddress(new byte[]{127,0,0,1});}catch(UnknownHostException x){throw new ExceptionInInitializerError(x);}}
 private static final int NONCE=32,TAG=32,REQUEST_MAX=1536,RESPONSE_MAX=3*1024*1024,TIMEOUT_MS=2500;
 private static final SecureRandom RNG=new SecureRandom();
 private static final Set<PosixFilePermission> FILE_MODE=Set.of(PosixFilePermission.OWNER_READ,PosixFilePermission.OWNER_WRITE);
 private static final Set<PosixFilePermission> DIR_MODE=Set.of(PosixFilePermission.OWNER_READ,PosixFilePermission.OWNER_WRITE,PosixFilePermission.OWNER_EXECUTE);
 private static final String REQUEST_DOMAIN="CIM-PRIVATE-ACTOR-MENU-REQ-1",RESPONSE_DOMAIN="CIM-PRIVATE-ACTOR-MENU-RESP-1";
 private PrivateMenuWireTransport(){}
 public record Identity(UUID worldUUID,UUID sourceLifetime,String registrySHA256,String resourceGenerationSHA256,
                         String menuRegistrySHA256,UUID viewer,UUID channel){
  public Identity{
   Objects.requireNonNull(worldUUID);Objects.requireNonNull(sourceLifetime);Objects.requireNonNull(viewer);Objects.requireNonNull(channel);
   if(!sha(registrySHA256)||!sha(resourceGenerationSHA256)||!sha(menuRegistrySHA256))throw new IllegalArgumentException("Invalid private native source identity");
  }
  public String wire(){return worldUUID+"/"+sourceLifetime+"/"+registrySHA256+"/"+resourceGenerationSHA256+"/"+menuRegistrySHA256+"/"+viewer+"/"+channel;}
  static Identity parse(String x){
   String[] p=x.split("/",-1);if(p.length!=7)throw new IllegalArgumentException("Private actor identity extent");
   var r=new Identity(UUID.fromString(p[0]),UUID.fromString(p[1]),p[2],p[3],p[4],UUID.fromString(p[5]),UUID.fromString(p[6]));
   if(!r.wire().equals(x))throw new IllegalArgumentException("Noncanonical private actor identity");return r;
  }
 }
 public record Endpoint(Identity identity,int port){
  public Endpoint{Objects.requireNonNull(identity);if(port<1024||port>65535)throw new IllegalArgumentException("Private loopback port extent");}
 }
 public record Lease(String dimension,long nativeEpoch,int nativeContainerId,int nativeStateRevision,String originalMenuKey,String contentSHA256){
  public Lease{
   if(dimension==null||dimension.length()>256||!dimension.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||nativeEpoch<1||nativeContainerId<0||nativeStateRevision<0||
       originalMenuKey==null||originalMenuKey.length()>256||(!originalMenuKey.equals("@source-player-inventory")&&!originalMenuKey.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))||!sha(contentSHA256))throw new IllegalArgumentException("Invalid original source menu lease");
  }
  String wire(){return dimension+"\t"+nativeEpoch+"\t"+nativeContainerId+"\t"+nativeStateRevision+"\t"+originalMenuKey+"\t"+contentSHA256;}
 }
 public enum Input{PICKUP,QUICK_MOVE,SWAP,CLONE,THROW,QUICK_CRAFT,PICKUP_ALL}
 public sealed interface Request permits Poll,Acknowledge,CorrectedClick,NativeButton,CloseMenu{
  String wire();
 }
 public record Poll(long after,int limit) implements Request{
  public Poll{if(after<0||limit<1||limit>16)throw new IllegalArgumentException("Private poll extent");}
  public String wire(){return "poll\t"+after+"\t"+limit;}
 }
 public record Acknowledge(long through) implements Request{
  public Acknowledge{if(through<0)throw new IllegalArgumentException("Private ack extent");}
  public String wire(){return "ack\t"+through;}
 }
 public record CorrectedClick(long sourceInputSequence,Lease lease,int originalSourceSlot,int button,Input input)implements Request{
  public CorrectedClick{Objects.requireNonNull(lease);Objects.requireNonNull(input);if(sourceInputSequence<1||!((originalSourceSlot>=0&&originalSourceSlot<4096)||originalSourceSlot==-999||originalSourceSlot==-1)||button<Byte.MIN_VALUE||button>Byte.MAX_VALUE)throw new IllegalArgumentException("Original source click extent");}
  public String wire(){return "corrected-click\t"+sourceInputSequence+"\t"+lease.wire()+"\t"+originalSourceSlot+"\t"+button+"\t"+input.name();}
 }
 public record NativeButton(long sourceInputSequence,Lease lease,int originalNativeButtonId)implements Request{
  public NativeButton{Objects.requireNonNull(lease);if(sourceInputSequence<1||originalNativeButtonId<0)throw new IllegalArgumentException("Original native menu button extent");}
  public String wire(){return "native-button\t"+sourceInputSequence+"\t"+lease.wire()+"\t"+originalNativeButtonId;}
 }
 public record CloseMenu(long sourceInputSequence,Lease lease)implements Request{
  public CloseMenu{Objects.requireNonNull(lease);if(sourceInputSequence<1)throw new IllegalArgumentException("Original source menu close extent");}
  public String wire(){return "close-menu\t"+sourceInputSequence+"\t"+lease.wire();}
 }
 @FunctionalInterface public interface AuthenticatedHandler{String handle(Request typedRequest);}
 private static boolean sha(String x){return x!=null&&x.matches("[0-9a-f]{64}");}
 private static Lease lease(String[] p,int i){return new Lease(p[i],Long.parseLong(p[i+1]),Integer.parseInt(p[i+2]),Integer.parseInt(p[i+3]),p[i+4],p[i+5]);}
 private static Request parse(byte[] raw,Identity identity)throws IOException{
  try{
   String s=StandardCharsets.US_ASCII.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(raw)).toString();
   String prefix=identity.wire()+"\n";if(!s.startsWith(prefix))throw new IOException("Foreign private actor identity");
   String cmd=s.substring(prefix.length());String[] p=cmd.split("\\t",-1);
   Request r;
   if(p.length==3&&p[0].equals("poll"))r=new Poll(Long.parseLong(p[1]),Integer.parseInt(p[2]));
   else if(p.length==2&&p[0].equals("ack"))r=new Acknowledge(Long.parseLong(p[1]));
   else if(p.length==11&&p[0].equals("corrected-click"))r=new CorrectedClick(Long.parseLong(p[1]),lease(p,2),Integer.parseInt(p[8]),Integer.parseInt(p[9]),Input.valueOf(p[10]));
   else if(p.length==9&&p[0].equals("native-button"))r=new NativeButton(Long.parseLong(p[1]),lease(p,2),Integer.parseInt(p[8]));
   else if(p.length==8&&p[0].equals("close-menu"))r=new CloseMenu(Long.parseLong(p[1]),lease(p,2));
   else throw new IOException("Unsupported private actor operation");
   if(!r.wire().equals(cmd))throw new IOException("Noncanonical private actor request");return r;
  }catch(IllegalArgumentException|CharacterCodingException refused){throw new IOException("Private actor request refused",refused);}
 }
 private static byte[] mac(byte[] secret,String domain,byte[] challenge,byte[] request,byte[] response){
  if(secret.length!=32||challenge.length!=NONCE)throw new IllegalArgumentException("Private actor auth extent");
  try{
   Mac m=Mac.getInstance("HmacSHA256");m.init(new SecretKeySpec(secret,"HmacSHA256"));
   byte[] d=domain.getBytes(StandardCharsets.US_ASCII);m.update((byte)d.length);m.update(d);m.update(challenge);
   m.update(ByteBuffer.allocate(4).putInt(request.length).array());m.update(request);m.update(ByteBuffer.allocate(4).putInt(response.length).array());m.update(response);return m.doFinal();
  }catch(GeneralSecurityException x){throw new IllegalStateException(x);}
 }
 private static byte[] frame(DataInputStream in,int max)throws IOException{
  int n=in.readInt();if(n<1||n>max)throw new IOException("Private frame extent");byte[] b=in.readNBytes(n);if(b.length!=n)throw new EOFException();return b;
 }
 private static void send(DataOutputStream out,byte[] b,int max)throws IOException{if(b.length<1||b.length>max)throw new IOException("Private frame extent");out.writeInt(b.length);out.write(b);}
 private static boolean verify(byte[] actual,byte[] expected){return actual.length==TAG&&MessageDigest.isEqual(actual,expected);}
 private static void requireDirectory(Path d)throws IOException{
  if(!Files.isDirectory(d,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(d)||!Files.getPosixFilePermissions(d,LinkOption.NOFOLLOW_LINKS).equals(DIR_MODE))throw new IOException("Private credential directory must be owner-only mode0700");
 }
 private static Path freshDirectory(Path requested)throws IOException{
  Objects.requireNonNull(requested);Path abs=requested.toAbsolutePath().normalize();Path parent=Objects.requireNonNull(abs.getParent()).toRealPath();
  Path fresh=parent.resolve(abs.getFileName());
  Files.createDirectory(fresh,PosixFilePermissions.asFileAttribute(DIR_MODE));
  try{requireDirectory(fresh);return fresh;}catch(IOException|RuntimeException refused){try{Files.deleteIfExists(fresh);}catch(IOException ignored){}throw refused;}
 }
 private static void createPrivateFile(Path p,byte[] bytes)throws IOException{
  try(var out=Files.newByteChannel(p,Set.of(StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS),PosixFilePermissions.asFileAttribute(FILE_MODE))){
   var b=ByteBuffer.wrap(bytes);while(b.hasRemaining())out.write(b);
  }
  if(!Files.getPosixFilePermissions(p,LinkOption.NOFOLLOW_LINKS).equals(FILE_MODE))throw new IOException("Private credential permissions");
 }
 private static byte[] readPrivateFile(Path dir,String filename,int min,int max)throws IOException{
  requireDirectory(dir);Path p=dir.resolve(filename);
  if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(p)||
     !Files.getPosixFilePermissions(p,LinkOption.NOFOLLOW_LINKS).equals(FILE_MODE)||!Files.getOwner(p,LinkOption.NOFOLLOW_LINKS).equals(Files.getOwner(dir,LinkOption.NOFOLLOW_LINKS)))throw new IOException("Private credential file permissions/owner");
  try(var input=Files.newByteChannel(p,Set.of(StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS))){
   long n=input.size();if(n<min||n>max)throw new IOException("Private credential extent");ByteBuffer dst=ByteBuffer.allocate((int)n);while(dst.hasRemaining()){if(input.read(dst)<0)throw new EOFException();}
   if(input.read(ByteBuffer.allocate(1))!=-1)throw new IOException("Private credential changed");return dst.array();
  }
 }
 /** Trusted local session adapter only. Generates a distinct, owner-only
  * random secret in a NEW mode0700 directory and publishes exact endpoint
  * identity mode0600. No remote login/lookup/configuration endpoint. */
 public static final class Server implements AutoCloseable{
  private final Identity identity;
  private final AuthenticatedHandler handler;
  private final byte[] secret=new byte[32];
  private final ServerSocket listener;
  private final Path directory;
  private final Endpoint endpoint;
  private final Semaphore admittedConnections=new Semaphore(2);
  private final Set<Socket> connections=ConcurrentHashMap.newKeySet();
  private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"cim-private-actor-menu-io");t.setDaemon(true);return t;});
  private final Thread accept;
  private volatile boolean closed;
  public Server(Identity exactAuthenticatedActorIdentity,Path freshOwnerOnlyDirectory,AuthenticatedHandler alreadyBoundActorHandler)throws IOException{
   identity=Objects.requireNonNull(exactAuthenticatedActorIdentity);handler=Objects.requireNonNull(alreadyBoundActorHandler);directory=freshDirectory(freshOwnerOnlyDirectory);
   ServerSocket l=null;Endpoint e;
   try{
    RNG.nextBytes(secret);createPrivateFile(directory.resolve("auth.bin"),secret);
    l=new ServerSocket();l.setReuseAddress(false);l.bind(new InetSocketAddress(LOOPBACK,0),2);
    e=new Endpoint(identity,l.getLocalPort());
    createPrivateFile(directory.resolve("endpoint.txt"),(e.port()+"\n"+identity.wire()+"\n").getBytes(StandardCharsets.US_ASCII));
   }catch(IOException|RuntimeException fail){if(l!=null)try{l.close();}catch(IOException ignored){};cleanup();worker.shutdownNow();Arrays.fill(secret,(byte)0);throw fail;}
   listener=l;endpoint=e;
   accept=new Thread(this::acceptLoop,"cim-private-actor-menu-accept");accept.setDaemon(true);accept.start();
  }
  public Endpoint endpoint(){return endpoint;}
  public boolean available(){return !closed;}
  private void acceptLoop(){
   while(!closed)try{
    Socket s=listener.accept();
    if(closed||!s.getInetAddress().equals(LOOPBACK)||!admittedConnections.tryAcquire()){s.close();continue;}
    connections.add(s);try{worker.execute(()->{try(s){serve(s);}catch(IOException|RuntimeException ignored){}finally{connections.remove(s);admittedConnections.release();}});}
    catch(RejectedExecutionException stopped){connections.remove(s);admittedConnections.release();s.close();}
   }catch(IOException failure){if(!closed)close();break;}
  }
  private void serve(Socket s)throws IOException{
   s.setSoTimeout(TIMEOUT_MS);s.setTcpNoDelay(true);
   try(var in=new DataInputStream(s.getInputStream());var out=new DataOutputStream(s.getOutputStream())){
    byte[] challenge=new byte[NONCE];RNG.nextBytes(challenge);out.write(challenge);out.flush();
    byte[] request=frame(in,REQUEST_MAX),signature=in.readNBytes(TAG);
    if(closed||!verify(signature,mac(secret,REQUEST_DOMAIN,challenge,request,new byte[0])))return;
    Request typed=parse(request,identity);
    String response=handler.handle(typed);if(closed||response==null)return;
    byte[] encoded=response.getBytes(StandardCharsets.UTF_8);if(encoded.length>RESPONSE_MAX)throw new IOException("Private reply extent");
    send(out,encoded,RESPONSE_MAX);out.write(mac(secret,RESPONSE_DOMAIN,challenge,request,encoded));out.flush();
   }
  }
  // Directory is created fresh and mode0700 by this instance. Never remove
  // any pre-existing directory or arbitrary remote-selected path.
  private void cleanup(){
   for(String p:List.of("endpoint.txt","auth.bin"))try{Files.deleteIfExists(directory.resolve(p));}catch(IOException ignored){}
   try{Files.deleteIfExists(directory);}catch(IOException ignored){}
  }
  @Override public synchronized void close(){
   if(closed)return;closed=true;try{listener.close();}catch(IOException ignored){};for(Socket s:connections)try{s.close();}catch(IOException ignored){};connections.clear();
   worker.shutdownNow();Arrays.fill(secret,(byte)0);cleanup();
  }
 }
 /** Existing authenticated target actor adapter owns only its own exact
  * endpoint directory, independently verified source identity and viewer.
  * No credentials/ports accepted from a remote game client. */
 public static final class Client implements AutoCloseable{
  private final Endpoint endpoint;
  private final byte[] secret;
  private boolean closed;
  public Client(Path authenticatedPrivateDirectory,Identity independentlyVerifiedIdentity)throws IOException{
   Path d=authenticatedPrivateDirectory.toAbsolutePath().normalize();requireDirectory(d);
   String[] lines=new String(readPrivateFile(d,"endpoint.txt",1,1024),StandardCharsets.US_ASCII).split("\n",-1);
   if(lines.length!=3||!lines[2].isEmpty())throw new IOException("Private endpoint descriptor");
   try{
    Identity got=Identity.parse(lines[1]);if(!got.equals(independentlyVerifiedIdentity))throw new IOException("Foreign independently verified private actor identity");
    endpoint=new Endpoint(got,Integer.parseInt(lines[0]));
   }catch(IllegalArgumentException x){throw new IOException("Private endpoint descriptor refused",x);}
   secret=readPrivateFile(d,"auth.bin",32,32);
  }
  public Endpoint endpoint(){return endpoint;}
  /** Never automatically retry actions on IO failure. Actor sequence and
   * original source snapshots are authoritative; outcome may be unknown. */
  public synchronized String query(Request typedRequest)throws IOException{
   if(closed)throw new IOException("Private actor session closed");byte[] request=(endpoint.identity().wire()+"\n"+Objects.requireNonNull(typedRequest).wire()).getBytes(StandardCharsets.US_ASCII);parse(request,endpoint.identity());
   try(Socket s=new Socket()){
    s.connect(new InetSocketAddress(LOOPBACK,endpoint.port()),TIMEOUT_MS);s.setSoTimeout(TIMEOUT_MS);s.setTcpNoDelay(true);
    try(var in=new DataInputStream(s.getInputStream());var out=new DataOutputStream(s.getOutputStream())){
     byte[] challenge=in.readNBytes(NONCE);if(challenge.length!=NONCE)throw new EOFException("Private source actor challenge");
     send(out,request,REQUEST_MAX);out.write(mac(secret,REQUEST_DOMAIN,challenge,request,new byte[0]));out.flush();
     byte[] response=frame(in,RESPONSE_MAX),tag=in.readNBytes(TAG);
     if(!verify(tag,mac(secret,RESPONSE_DOMAIN,challenge,request,response)))throw new IOException("Private source actor reply authentication failed");
     try{return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(response)).toString();}
     catch(CharacterCodingException invalid){throw new IOException("Private source actor reply invalid UTF-8");}
    }
   }
  }
  @Override public synchronized void close(){closed=true;Arrays.fill(secret,(byte)0);}
 }
}
