package dev.cim.f2v;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
/** Narrow transport/host-thread boundary control, not a game simulation. */
public final class NativeBehaviorSourcePumpProof{
 public static void main(String[] args)throws Exception{
    ExecutorService host=Executors.newSingleThreadExecutor(r->new Thread(r,"host-test-main"));
    CountDownLatch acknowledged=new CountDownLatch(1);
    AtomicLong cursor=new AtomicLong(),applied=new AtomicLong();
    AtomicReference<Throwable> fail=new AtomicReference<>();
    NativeBehaviorSourcePump p=new NativeBehaviorSourcePump(host,request->{
      if(Thread.currentThread().getName().equals("host-test-main"))throw new IllegalStateException("I/O on host");
      if(request.equals("poll\t0\t256"))return "first";
      if(request.equals("poll\t1\t256"))return "second";
      if(request.equals("ack\t2")){
        if(applied.get()!=2)throw new IllegalStateException("Premature ack");
        acknowledged.countDown();return "{\"status\":\"ok\"}";
      }
      return "empty";
    },cursor::get,response->{
      if(!Thread.currentThread().getName().equals("host-test-main"))throw new IllegalStateException("Wrong host thread");
      if(response.equals("first")){cursor.set(1);return null;}
      if(response.equals("second")){cursor.set(2);return "{\"through\":2}";}
      return null;
    },cohort->{if(!Thread.currentThread().getName().equals("host-test-main"))throw new IllegalStateException("Application outside host thread");},applied::set,fail::set);
    try{host.submit(p::start).get(1,TimeUnit.SECONDS);if(!acknowledged.await(2,TimeUnit.SECONDS)||fail.get()!=null)throw new AssertionError("Native pump failed",fail.get());}
    finally{p.close();host.shutdownNow();}
    System.out.println("PASS nonblocking source poll, partial frame hold, main-thread atomic apply, post-commit ack");
 }
}
