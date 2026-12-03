package com.xupertv.plus.tv;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/** One writing engine per process; playback decoders never join this queue. */
final class MediaJobCoordinator {
 static final MediaJobCoordinator shared=new MediaJobCoordinator(Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"nook-media-jobs");t.setDaemon(true);return t;}));
 final Executor executor;final LinkedHashMap<String,Runnable> waiting=new LinkedHashMap<>();String active;
 MediaJobCoordinator(Executor executor){this.executor=executor;}
 synchronized boolean enqueue(String id,Runnable start){if(Objects.equals(active,id)||waiting.containsKey(id))throw new IllegalStateException("Duplicate media job");waiting.put(id,start);boolean queued=active!=null;dispatch();return queued;}
 synchronized void dispatch(){if(active!=null||waiting.isEmpty())return;Map.Entry<String,Runnable> next=waiting.entrySet().iterator().next();active=next.getKey();waiting.remove(active);executor.execute(next.getValue());}
 synchronized void finish(String id){if(!Objects.equals(active,id))return;active=null;dispatch();}
 synchronized boolean cancelQueued(String id){return waiting.remove(id)!=null;}
 synchronized boolean busy(){return active!=null;}
}
