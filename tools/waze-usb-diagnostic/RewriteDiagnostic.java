import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import org.jf.dexlib2.*;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.*;
import org.jf.dexlib2.immutable.*;
import org.jf.dexlib2.immutable.reference.*;
import org.jf.dexlib2.builder.*;
import org.jf.dexlib2.builder.instruction.*;
import org.jf.baksmali.*;
import org.jf.baksmali.Adaptors.*;
import org.jf.baksmali.formatter.*;

/** Two append-only observation calls on one exact, complete release. */
public final class RewriteDiagnostic {
    static final String SHA = "ee7ebc80c402542d372be43ac7c78ffcd5b8485d20e26e5b44c7f698ddab0ffe";
    static final String HOOK = "Lcom/byd/waze/warmup/WarmupHooks;";
    static final Set<String> TARGETS = Set.of(HOOK+"->install(Landroid/app/Application;)V", HOOK+"->event(Ljava/lang/String;Ljava/lang/Throwable;)V");
    static void require(boolean ok, String message) { if (!ok) throw new IllegalStateException(message); }
    static String id(Method m) { return m.getDefiningClass()+"->"+m.getName()+"("+String.join("", m.getParameterTypes())+")"+m.getReturnType(); }
    static String text(ClassDef c, Method m) throws Exception {
        BaksmaliOptions options = new BaksmaliOptions(); options.debugInfo=false; options.sequentialLabels=true;
        ClassDefinition definition = new ClassDefinition(options,c); StringWriter text=new StringWriter(); BaksmaliWriter writer=new BaksmaliWriter(text);
        if(m.getImplementation()==null) MethodDefinition.writeEmptyMethodTo(writer,m,definition);
        else new MethodDefinition(definition,m,m.getImplementation()).writeTo(writer);
        return text.toString();
    }
    static Method rewrite(Method m) {
        require((m.getAccessFlags() & AccessFlags.STATIC.getValue()) != 0, "Static ABI required");
        var code = new MutableMethodImplementation(m.getImplementation());
        int p = code.getRegisterCount() - m.getParameterTypes().size();
        require(p>=0 && p+m.getParameterTypes().size()<=16, "Pinned small registers required");
        var ref = new ImmutableMethodReference("Lcom/byd/waze/diagnostic/DiagnosticRecorder;",m.getName(),m.getParameterTypes(),"V");
        code.addInstruction(0,new BuilderInstruction35c(Opcode.INVOKE_STATIC,m.getParameterTypes().size(),p,p+1,0,0,0,ref));
        return new ImmutableMethod(m.getDefiningClass(),m.getName(),m.getParameters(),m.getReturnType(),m.getAccessFlags(),m.getAnnotations(),m.getHiddenApiRestrictions(),code);
    }
    public static void main(String[] args) throws Exception {
        require(args.length==2,"Usage: RewriteDiagnostic SOURCE_COMPLETE_APK NEW_OUTPUT_DIR");
        Path input=Path.of(args[0]),out=Path.of(args[1]);
        String sha=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(input)));
        require(SHA.equals(sha),"Unsupported source APK"); require(!Files.exists(out),"Refuse output overwrite");
        var container=DexFileFactory.loadDexContainer(input.toFile(),Opcodes.getDefault());
        DexFile dex=container.getEntry("classes11.dex").getDexFile();
        List<ClassDef> classes=new ArrayList<>(); Set<String> modified=new TreeSet<>(); Map<String,String> original=new HashMap<>();
        for(ClassDef c:dex.getClasses()) {
            List<Method> methods=new ArrayList<>(); boolean changed=false;
            for(Method m:c.getMethods()) {
                original.put(id(m),text(c,m));
                if(TARGETS.contains(id(m))) { methods.add(rewrite(m)); modified.add(id(m)); changed=true; }
                else methods.add(m);
            }
            classes.add(changed?new ImmutableClassDef(c.getType(),c.getAccessFlags(),c.getSuperclass(),c.getInterfaces(),c.getSourceFile(),c.getAnnotations(),c.getFields(),methods):c);
        }
        require(modified.equals(TARGETS),"Missing target methods"); Files.createDirectories(out);
        Path output=out.resolve("classes11.dex"); DexFileFactory.writeDexFile(output.toString(),new ImmutableDexFile(dex.getOpcodes(),classes));
        int preserved=0;
        for(ClassDef c:DexFileFactory.loadDexFile(output.toFile(),dex.getOpcodes()).getClasses()) for(Method m:c.getMethods()) {
            String before=original.remove(id(m)); require(before!=null,"Unexpected method");
            if(!TARGETS.contains(id(m))) { require(before.equals(text(c,m)),"Unexpected code change: "+id(m)); preserved++; }
        }
        require(original.isEmpty(),"Methods lost");
        Files.writeString(out.resolve("verification.json"),"{\"changed_methods\":2,\"untouched_methods\":"+preserved+",\"source_sha256\":\""+SHA+"\"}\n");
        System.out.println("Pinned diagnostic hooks: 2 changed, "+preserved+" unchanged methods");
    }
}
