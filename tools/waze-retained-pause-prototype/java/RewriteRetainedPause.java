import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import org.jf.dexlib2.*;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.*;
import org.jf.dexlib2.iface.reference.*;
import org.jf.dexlib2.immutable.*;
import org.jf.dexlib2.immutable.reference.*;
import org.jf.dexlib2.builder.*;
import org.jf.dexlib2.builder.instruction.*;
import org.jf.baksmali.*;
import org.jf.baksmali.Adaptors.*;
import org.jf.baksmali.formatter.*;

/** Isolated exact-artifact rewrite. Does not package, sign or install an APK. */
public final class RewriteRetainedPause {
    static final String INPUT_SHA = "ea298138180cff30f8c50f9fb031c66b6ce44f7ee9a46d5b98f2cfaa160ffadf";
    static final String HOOK = "Lcom/byd/waze/pause/RetainedHooks;";
    static final Set<String> TARGETS = Set.of(
        "Lcom/byd/waze/warmup/WarmupHooks;->install(Landroid/app/Application;)V",
        "Lcom/byd/waze/warmup/WarmupHooks;->onInitializerSuccess()V",
        "Lcom/waze/NativeManagerExt;->onNativeLooperPrepared()V",
        "Lcom/waze/NativeManagerBase;->onAppBackground$lambda$0(Lcom/waze/NativeManagerBase;)Lh/ab;",
        "Lcom/waze/NativeManagerBase;->onAppForeground$lambda$0(Lcom/waze/NativeManagerBase;)Lh/ab;",
        "Lcom/waze/NativeManagerBase;->handleDeepLink$lambda$0(Lcom/waze/NativeManagerBase;Ljava/lang/String;)Ljava/lang/Boolean;",
        "Lcom/waze/NativeManagerBase;->handleDeepLinkImmediate$lambda$0(Lcom/waze/NativeManagerBase;Ljava/lang/String;)Ljava/lang/Boolean;",
        "Lcom/waze/NativeManager;->navigateFromDeepLink(Lcom/waze/jni/protos/VenueOrPlace;Z)V",
        "Lcom/waze/NativeManager;->shutDown()V",
        "Lcom/waze/NativeManager;->onNativeLayerShutDown(Z)V",
        "Lcom/waze/lg;->t()V",
        "Lcom/waze/ch/a/a;->start()V",
        "Lcom/waze/ch/a/a;->stop()V",
        "Lcom/waze/location/bl;->run()V",
        "Lcom/waze/map/du;->surfaceCreated(Landroid/view/SurfaceHolder;)V",
        "Lcom/waze/map/du;->surfaceDestroyed(Landroid/view/SurfaceHolder;)V",
        "Lcom/waze/bl/e;->b(Lcom/waze/bl/r;)V",
        "Lcom/waze/bl/e;->f(Lcom/waze/bl/e;Lcom/waze/bl/r;)V",
        "Lcom/waze/navigate/NavigationInfoNativeManager;->onNavigationStateChanged(ZI)V",
        "Lcom/waze/navigate/DriveToNativeManagerBase;->navigate$lambda$0(Lcom/waze/navigate/DriveToNativeManagerBase;IILjava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;ZZZZ)Lh/ab;",
        "Lcom/waze/navigate/DriveToNativeManagerBase;->resumeNavigation$lambda$0(Lcom/waze/navigate/DriveToNativeManagerBase;I)Lh/ab;");
    static void require(boolean value, String error) { if (!value) throw new IllegalStateException(error); }
    static String sha(byte[] input) throws Exception { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input)); }
    static String id(Method m) { return m.getDefiningClass()+"->"+m.getName()+"("+String.join("",m.getParameterTypes())+")"+m.getReturnType(); }
    static String ref(Instruction i) { return i instanceof ReferenceInstruction ? ((ReferenceInstruction)i).getReference().toString() : ""; }
    static String text(ClassDef owner, Method method) throws Exception {
        BaksmaliOptions options = new BaksmaliOptions(); options.debugInfo = false; options.sequentialLabels = true;
        ClassDefinition definition = new ClassDefinition(options, owner);
        StringWriter text = new StringWriter(); BaksmaliWriter writer = new BaksmaliWriter(text);
        if (method.getImplementation() == null) MethodDefinition.writeEmptyMethodTo(writer, method, definition);
        else new MethodDefinition(definition, method, method.getImplementation()).writeTo(writer);
        return text.toString();
    }
    static BuilderInstruction35c hook(String name, String result, List<String> types, int... registers) {
        require(registers.length == types.size(), "Hook parameter count");
        int[] r = new int[5]; System.arraycopy(registers, 0, r, 0, registers.length);
        for (int reg : registers) require(reg >= 0 && reg < 16, "Hook register cannot use 35c");
        return new BuilderInstruction35c(Opcode.INVOKE_STATIC, registers.length, r[0],r[1],r[2],r[3],r[4],
            new ImmutableMethodReference(HOOK, name, types, result));
    }
    static BuilderInstruction35c hook(String name) { return hook(name,"V",List.of()); }
    static Method rewrite(Method old) {
        var original = old.getImplementation(); var code = new MutableMethodImplementation(original);
        int p = original.getRegisterCount() - old.getParameterTypes().size() - ((old.getAccessFlags() & AccessFlags.STATIC.getValue()) == 0 ? 1 : 0);
        String key = id(old), name = old.getName(), cls = old.getDefiningClass();
        if (cls.equals("Lcom/byd/waze/warmup/WarmupHooks;")) {
            code.addInstruction(0, name.equals("install") ? hook("install","V",List.of("Landroid/app/Application;"),p) : hook("initialized"));
        } else if (cls.equals("Lcom/waze/NativeManagerExt;")) {
            code.addInstruction(0, hook("bind","V",List.of("Ljava/lang/Object;"),p));
        } else if (cls.equals("Lcom/waze/NativeManagerBase;")) {
            if (name.startsWith("onAppBackground")) {
                int at = -1;
                for (int i=0;i<code.getInstructions().size();i++) if (ref(code.getInstructions().get(i)).equals("Lcom/waze/NativeManager;->onAppBackgroundNTV()V")) { require(at == -1, "Repeated background JNI"); at=i; }
                require(at >= 0, "Missing native background entry");
                code.addInstruction(at+1, hook("background"));
            } else code.addInstruction(0, hook(name.startsWith("onAppForeground") ? "foreground" : "navigationRequested"));
        } else if (cls.equals("Lcom/waze/navigate/DriveToNativeManagerBase;")) {
            code.addInstruction(0, hook("navigationRequested"));
        } else if (cls.equals("Lcom/waze/NativeManager;")) {
            code.addInstruction(0, hook(name.equals("navigateFromDeepLink") ? "navigationRequested" : "shutdown"));
        } else if (cls.equals("Lcom/waze/lg;")) {
            require(original.getRegisterCount()==6,"Coordinator register pin");
            int dedupe = -1;
            for (int i=0;i<code.getInstructions().size();i++) {
                Instruction candidate = code.getInstructions().get(i);
                if (candidate.getOpcode()==Opcode.IF_EQ && ((TwoRegisterInstruction)candidate).getRegisterA()==0
                    && ((TwoRegisterInstruction)candidate).getRegisterB()==3) {
                    require(dedupe==-1,"Repeated coordinator dedupe"); dedupe=i;
                }
            }
            require(dedupe>=0,"Missing coordinator dedupe");
            Label originalReturn=((BuilderInstruction22t)code.getInstructions().get(dedupe)).getTarget();
            require(originalReturn.getLocation().getInstruction().getOpcode()==Opcode.RETURN_VOID,"Coordinator dedupe return pin");
            require(ref(code.getInstructions().get(dedupe-1)).equals("Lcom/waze/lg;->i:Z"),"Coordinator cache read pin");
            // Its constructor starts i=true, so headless startup can otherwise skip native BG forever.
            // Keep the original BG/FG bodies and main-thread queue order; no synthetic foreground.
            code.addInstruction(dedupe+1,new BuilderInstruction21t(Opcode.IF_EQZ,0,originalReturn));
            code.addInstruction(dedupe+2,hook("claimInitialBackgroundReplay","Z",List.of()));
            code.addInstruction(dedupe+3,new BuilderInstruction11x(Opcode.MOVE_RESULT,3));
            code.addInstruction(dedupe+4,new BuilderInstruction21t(Opcode.IF_EQZ,3,originalReturn));
            code.replaceInstruction(dedupe,new BuilderInstruction22t(Opcode.IF_NE,0,3,code.newLabelForIndex(dedupe+5)));
            code.addInstruction(0,hook("coordinator","V",List.of("Ljava/lang/Object;"),p));
        } else if (cls.equals("Lcom/waze/ch/a/a;")) {
            require(p != 0, "Provider gate needs unused v0");
            code.addInstruction(0,hook(name.equals("start") ? "providerStarting" : "providerStopping","Z",List.of("Ljava/lang/Object;"),p));
            code.addInstruction(1,new BuilderInstruction11x(Opcode.MOVE_RESULT,0));
            code.addInstruction(2,new BuilderInstruction10x(Opcode.NOP));
            code.addInstruction(3,new BuilderInstruction10x(Opcode.RETURN_VOID));
            code.replaceInstruction(2,new BuilderInstruction21t(Opcode.IF_NEZ,0,code.newLabelForIndex(4)));
        } else if (cls.equals("Lcom/waze/location/bl;")) {
            require(original.getRegisterCount()==4 && ref(code.getInstructions().get(1)).equals("Lcom/waze/location/bm;->a:Lcom/waze/location/LocationSensorListener;"),"Watchdog provider alias pin");
            require(((TwoRegisterInstruction)code.getInstructions().get(1)).getRegisterA()==0,"Watchdog v0 provider");
            code.addInstruction(2,hook("skipWatchdog","Z",List.of("Ljava/lang/Object;"),0));
            code.addInstruction(3,new BuilderInstruction11x(Opcode.MOVE_RESULT,1));
            code.addInstruction(4,new BuilderInstruction10x(Opcode.NOP));
            code.addInstruction(5,new BuilderInstruction10x(Opcode.RETURN_VOID));
            code.replaceInstruction(4,new BuilderInstruction21t(Opcode.IF_EQZ,1,code.newLabelForIndex(6)));
        } else if (cls.equals("Lcom/waze/map/du;")) {
            if (name.equals("surfaceCreated")) code.addInstruction(0,hook("legacySurfaceAdd","V",List.of("Ljava/lang/Object;"),p));
            else { int last=code.getInstructions().size()-1; require(code.getInstructions().get(last).getOpcode()==Opcode.RETURN_VOID,"Legacy return shape"); code.addInstruction(last,hook("legacySurfaceRemoved","V",List.of("Ljava/lang/Object;"),p)); }
        } else if (cls.equals("Lcom/waze/bl/e;")) {
            if (name.equals("b")) code.addInstruction(0,hook("surfaceAdd","V",List.of("Ljava/lang/Object;","Ljava/lang/Object;"),p,p+1));
            else {
                require(original.getRegisterCount()==2,"Registry remove register count");
                require(ref(code.getInstructions().get(0)).equals("Lcom/waze/bl/e;->e:Ljava/util/List;"),"Registry list alias pin");
                int last=code.getInstructions().size()-1; require(code.getInstructions().get(last).getOpcode()==Opcode.RETURN_VOID,"Registry remove final return");
                code.addInstruction(last,hook("surfaceRemoved","V",List.of("Ljava/lang/Object;","Ljava/lang/Object;"),0,1));
            }
        } else if (cls.equals("Lcom/waze/navigate/NavigationInfoNativeManager;")) {
            code.addInstruction(0,hook("navigation","V",List.of("Z","I"),p+1,p+2));
        } else throw new IllegalStateException("Missing rewrite "+key);
        require(original.getRegisterCount()==code.getRegisterCount(),"Register count changed");
        return new ImmutableMethod(old.getDefiningClass(),old.getName(),old.getParameters(),old.getReturnType(),old.getAccessFlags(),old.getAnnotations(),old.getHiddenApiRestrictions(),code);
    }
    public static void main(String[] args) throws Exception {
        require(args.length==3,"Usage: RewriteRetainedPause INPUT_APK METHOD_PINS NEW_OUTPUT_DIR");
        Path input=Path.of(args[0]), pins=Path.of(args[1]), output=Path.of(args[2]);
        require(sha(Files.readAllBytes(input)).equals(INPUT_SHA),"Unsupported APK SHA-256");
        require(!Files.exists(output),"Refusing existing output directory");
        Properties expected=new Properties(); try(Reader reader=Files.newBufferedReader(pins)){expected.load(reader);}
        require(expected.stringPropertyNames().equals(TARGETS),"Method pin allowlist mismatch");
        var container=DexFileFactory.loadDexContainer(input.toFile(),Opcodes.getDefault());
        Set<String> changed=new TreeSet<>();int verified=0;List<String> outputs=new ArrayList<>();
        Files.createDirectories(output);
        for(String entry:container.getDexEntryNames()) {
            if (!Set.of("classes5.dex","classes6.dex","classes7.dex","classes11.dex").contains(entry)) continue;
            DexFile dex=container.getEntry(entry).getDexFile();List<ClassDef> classes=new ArrayList<>();boolean touched=false;
            Map<String,String> before=new HashMap<>();
            for(ClassDef cls:dex.getClasses()) {
                List<Method> methods=new ArrayList<>();boolean classTouched=false;
                for(Method m:cls.getMethods()) {
                    String key=id(m), original=text(cls,m);before.put(key,original);
                    if(TARGETS.contains(key)) {
                        require(sha(original.getBytes(java.nio.charset.StandardCharsets.UTF_8)).equals(expected.getProperty(key)),"Method code pin mismatch: "+key);
                        methods.add(rewrite(m));changed.add(key);classTouched=true;touched=true;
                        Files.writeString(output.resolve(key.substring(1,key.indexOf(';')).replace('/','_')+"-"+m.getName()+"-before.smali"), original);
                    } else methods.add(m);
                }
                classes.add(classTouched ? new ImmutableClassDef(cls.getType(),cls.getAccessFlags(),cls.getSuperclass(),cls.getInterfaces(),cls.getSourceFile(),cls.getAnnotations(),cls.getFields(),methods) : cls);
            }
            if(!touched)continue;
            Path rewritten=output.resolve(entry);DexFileFactory.writeDexFile(rewritten.toString(),new ImmutableDexFile(dex.getOpcodes(),classes));
            DexFile result=DexFileFactory.loadDexFile(rewritten.toFile(),dex.getOpcodes());
            for(ClassDef cls:result.getClasses())for(Method m:cls.getMethods()) {
                String key=id(m), old=before.remove(key);require(old!=null,"Unexpected new method");
                if(!TARGETS.contains(key)) { require(old.equals(text(cls,m)),"Untouched method differs: "+key);verified++; }
                else Files.writeString(output.resolve(key.substring(1,key.indexOf(';')).replace('/','_')+"-"+m.getName()+"-after.smali"),text(cls,m));
            }
            require(before.isEmpty(),"Original method missing");outputs.add(entry);
        }
        require(changed.equals(TARGETS),"Missing target methods: "+changed);
        String report="{\"input_sha256\":\""+INPUT_SHA+"\",\"rewritten_dex\":["+String.join(",",outputs.stream().map(s->"\""+s+"\"").toList())+"],\"changed_methods\":"+changed.size()+",\"untouched_methods_verified\":"+verified+",\"register_counts_preserved\":true,\"method_pins_verified\":true}\n";
        Files.writeString(output.resolve("rewrite-report.json"),report);System.out.print(report);
    }
}
