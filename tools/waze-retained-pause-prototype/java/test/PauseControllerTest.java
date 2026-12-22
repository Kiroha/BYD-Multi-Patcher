import com.byd.waze.pause.PauseController;
import java.util.*;
import java.util.concurrent.CountDownLatch;

/** Exercises the actual controller with a deterministic dispatcher and owned providers. */
public final class PauseControllerTest {
    static int checks;
    static void check(boolean value, String why) { checks++; if (!value) throw new AssertionError(why); }
    static void runThread(Runnable action) {
        java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
        Thread thread=new Thread(()->{try{action.run();}catch(Throwable t){failure.set(t);}});
        thread.start();try{thread.join(3000);}catch(InterruptedException e){throw new AssertionError(e);}
        check(!thread.isAlive(),"Worker joined");
        if(failure.get()!=null)throw new AssertionError("Worker failed",failure.get());
    }
    static final class Provider { boolean started=true; }
    static final class Fake implements PauseController.Backend {
        Thread thread=Thread.currentThread();
        final Deque<Runnable> queue=new ArrayDeque<>();
        final List<String> events=new ArrayList<>();
        Provider current=new Provider();
        PauseController c=new PauseController(this);
        boolean permitted=true, nativeOk=true, shutdown, accepting=true, power;
        int starts, stops, retains, releases;
        Runnable stopping;
        public boolean isNativeThread(){return Thread.currentThread()==thread;}
        public boolean post(Runnable r,boolean priority){if(!accepting)return false; synchronized(queue){if(priority)queue.addFirst(r);else queue.addLast(r);}return true;}
        public boolean retain(){retains++;return power=nativeOk;}
        public boolean release(boolean rearm){releases++;power=false;return true;}
        public boolean isShutdown(){return shutdown;}
        public Object currentProvider(){return current;}
        public boolean supported(Object p){return p instanceof Provider;}
        public boolean started(Object p){return ((Provider)p).started;}
        public boolean permitted(){return permitted;}
        public void stop(Object p){check(isNativeThread(),"Stop off dispatcher");if(c.allowProviderStop(p)){stops++;((Provider)p).started=false;if(stopping!=null){Runnable r=stopping;stopping=null;r.run();}}}
        public void start(Object p){check(isNativeThread(),"Start off dispatcher");if(c.allowProviderStart(p)){starts++;((Provider)p).started=permitted;}}
        public void event(String s){events.add(s);}
        void drain(){for(int i=0;;i++){check(i<100,"Unexpected dispatcher loop");Runnable r;synchronized(queue){r=queue.pollFirst();}if(r==null)return;r.run();}}
        void ready(){c.coordinator(false);c.nativeBackground();c.initialized();}
        void idle(){c.navigation(false,6);}
    }
    static void initialBackgroundReplay() {
        Fake f=new Fake();
        f.c.coordinator(false);
        check(!f.c.claimInitialBackgroundReplay(true,false),"Pre-init replay refused");
        f.c.initialized();
        check(!f.c.claimInitialBackgroundReplay(true,false),"App not started cannot replay");
        check(!f.c.claimInitialBackgroundReplay(false,true),"Actual coordinator visible despite stale snapshot blocks replay");
        check(f.c.claimInitialBackgroundReplay(true,true),"Ready headless unknown-route session can replay original BG");
        check(!f.power && f.c.snapshot().contains("background=false"),"Claim never invents actual native background");
        check(!f.c.claimInitialBackgroundReplay(true,true),"Double t while wrapper queued cannot replay twice");
        f.c.nativeBackground();
        check(f.power && f.current.started,"Actual background hook retains unknown route without pausing GPS");
        check(!f.c.claimInitialBackgroundReplay(true,true),"Acknowledged actual background stays deduped");
        for(int blocker=0;blocker<6;blocker++) {
            f=new Fake();f.c.coordinator(false);f.c.initialized();
            switch(blocker) {
                case 0: f.c.activityStarted(new Object());break;
                case 1: f.c.surfaceAdded(new Object(),new Object());break;
                case 2: f.c.coordinator(true);break;
                case 3: f.c.shutdown();break;
                case 4: f.c.failAwake();break;
                case 5: f.c.disable();break;
            }
            check(!f.c.claimInitialBackgroundReplay(true,true),"Visibility/shutdown/fault/disabled blocks claim "+blocker);
        }
        f=new Fake();f.c.coordinator(false);f.c.initialized();
        Object cluster=new Object();f.c.activityStarted(cluster);
        check(!f.c.claimInitialBackgroundReplay(true,true),"Cluster before claim prevents replay");
        f.c.activityStopped(cluster);check(f.c.claimInitialBackgroundReplay(true,true),"Last cluster stop permits original BG");
        f.c.activityStarted(cluster);f.c.nativeBackground();f.c.nativeForeground();
        check(f.current.started && !f.power && f.c.snapshot().contains("background=false"),"Original FIFO BG then foreground leaves visible session awake");
        f.c.coordinator(true);check(!f.c.claimInitialBackgroundReplay(false,true),"Dedupe foreground never claims background");
    }
    static void baselineGates() {
        Fake f=new Fake();f.ready();check(f.current.started,"Unknown route cannot sleep");check(f.power,"Unknown route still retained");
        f.c.navigation(false,0);check(f.current.started,"Initial reason0 stays awake");
        for(int reason:new int[]{2,3,4,5,8,9}){f.idle();check(!f.current.started,"Idle pauses");f.c.navigation(false,reason);check(f.current.started,"Ambiguous/route reason wakes: "+reason);}
        f.idle();f.c.navigation(true,6);check(f.current.started,"Navigating overrides idle reason");
        f.idle();f.c.navigationRequested();check(f.current.started,"Request wakes before native work");
        check(f.c.snapshot().contains("shutdown=false"),"Route terminate never poisons app shutdown");
    }
    static void allDisplays() {
        Fake f=new Fake();Object primary=new Object(),cluster=new Object(),owner=new Object(),surface=new Object();
        f.ready();f.idle();check(!f.current.started,"Hidden idle pauses");
        f.c.activityStarted(primary);check(f.current.started,"Main starts wakes");
        f.c.activityStarted(primary);f.c.activityStarted(cluster);f.c.activityStopped(primary);check(f.current.started,"Cluster STARTED blocks despite primary stopped");
        f.c.activityStopped(cluster);check(!f.current.started,"Both stopped pauses");
        f.c.surfaceAdded(owner,surface);check(f.current.started,"Pending surface request wakes");
        f.c.surfaceAdded(owner,surface);f.c.surfaceRemoved(owner,surface);check(f.current.started,"Duplicate surface count not falsely zero");
        f.c.surfaceRemoved(owner,surface);check(!f.current.started,"Last actual removal pauses");
        f.c.surfaceRemoved(owner,surface);check(f.current.started,"Unbalanced removal fails awake");
        f.idle();check(f.current.started,"Sticky balance fault cannot be reenabled by idle event");
    }
    static void gpsOwnership() {
        Fake f=new Fake();f.ready();f.current.started=false;f.idle();f.c.nativeForeground();check(f.starts==0,"Do not acquire stopped provider");
        f=new Fake();f.ready();f.idle();Provider old=f.current;f.current=new Provider();f.c.activityStarted(new Object());check(!old.started&&f.starts==0,"Never restart a replaced provider");
        f=new Fake();f.ready();f.idle();f.permitted=false;f.c.activityStarted(new Object());check(f.starts==0,"Permission loss is respected");
        f=new Fake();f.ready();f.idle();check(f.c.skipWatchdog(f.current),"Queued watchdog suppressed while owned");
        f.c.providerStopping(f.current);f.c.activityStarted(new Object());check(f.starts==0,"Waze own stop cancels ownership");
        f=new Fake();f.ready();f.idle();f.start(f.current);check(f.current.started,"Ordinary Waze start wakes");check(f.c.snapshot().contains("idle=false"),"Ordinary start invalidates idle proof");
    }
    static void retentionAndShutdown() {
        Fake f=new Fake();f.ready();f.idle();int retained=f.retains;f.c.nativeBackground();check(f.retains>retained,"Native background re-cancels exact timeout");
        f.c.nativeForeground();check(f.current.started&&!f.power,"Foreground restores GPS and releases retention");
        f=new Fake();f.ready();f.idle();f.c.disable();check(f.current.started&&!f.power,"Disable restores and releases");
        f.c.enable();check(!f.current.started&&f.power,"Reenable uses preserved strict idle proof");
        f.c.shutdown();check(!f.current.started&&!f.power,"Explicit shutdown never rearms GPS");
        f.c.activityStarted(new Object());check(!f.current.started,"Late foreground cannot restart shutdown session");
        f=new Fake();f.nativeOk=false;f.ready();f.idle();check(f.current.started,"Unsupported native helper must not pause GPS");
    }
    static void races() throws Exception {
        Fake f=new Fake();f.thread=null;Object a=new Object();f.c.activityStarted(a);f.c.coordinator(true);f.c.activityStopped(a);f.c.coordinator(false);f.c.nativeBackground();
        f.thread=Thread.currentThread();f.c.initialized();f.idle();check(!f.current.started,"Lifecycle before bind does not poison readiness");
        f=new Fake();f.ready();final Fake race=f;
        f.stopping=()->runThread(()->race.c.activityStarted(new Object()));
        f.idle();check(f.current.started,"Generation invalidation during stop restores before return");f.drain();check(f.current.started,"Queued wake remains safe");
        f=new Fake();f.ready();f.idle();final Fake offThread=f;
        runThread(()->check(!offThread.c.allowProviderStart(offThread.current),"Owned off-thread start rerouted"));f.drain();check(f.current.started,"Rerouted start succeeds on dispatcher");
        f.idle();runThread(()->check(!offThread.c.allowProviderStop(offThread.current),"Owned off-thread stop rerouted"));f.drain();f.c.activityStarted(new Object());check(!f.current.started,"Rerouted Waze stop is not undone");
        f=new Fake();f.ready();f.idle();final Fake stale=f;Provider old=f.current;
        runThread(()->check(!stale.c.allowProviderStop(old),"Old stop queued"));
        f.c.navigation(true,9);f.current=new Provider();f.idle();check(!f.current.started,"New provider owns new pause");
        f.drain();check(f.c.snapshot().contains("gpsOwned=true"),"Old stop does not clear new provider ownership");
        f.c.nativeForeground();check(f.current.started,"New provider still resumes after old stop");
    }
    public static void main(String[] args) throws Exception {initialBackgroundReplay();baselineGates();allDisplays();gpsOwnership();retentionAndShutdown();races();System.out.println("PauseControllerTest PASS checks="+checks);}
}
