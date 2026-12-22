import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.*;
import org.jf.dexlib2.iface.*;
public final class PinMethods {
 public static void main(String[] args)throws Exception {
  Path input=Path.of(args[0]),out=Path.of(args[1]);
  RewriteRetainedPause.require(RewriteRetainedPause.sha(Files.readAllBytes(input)).equals(RewriteRetainedPause.INPUT_SHA),"Input pin");
  RewriteRetainedPause.require(!Files.exists(out),"Refuse pin overwrite");
  var container=DexFileFactory.loadDexContainer(input.toFile(),Opcodes.getDefault());var pins=new TreeMap<String,String>();
  for(String entry:container.getDexEntryNames())for(ClassDef cls:container.getEntry(entry).getDexFile().getClasses())for(Method m:cls.getMethods()) {
   String key=RewriteRetainedPause.id(m);if(RewriteRetainedPause.TARGETS.contains(key))pins.put(key,RewriteRetainedPause.sha(RewriteRetainedPause.text(cls,m).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
  }
  RewriteRetainedPause.require(pins.keySet().equals(RewriteRetainedPause.TARGETS),"Missing pin targets "+pins.keySet());
  StringBuilder text=new StringBuilder("# Exact quiet-background-car.apk method pins; canonical baksmali without debug info.\n");
  for(var e:pins.entrySet())text.append(e.getKey()).append('=').append(e.getValue()).append('\n');Files.writeString(out,text.toString());System.out.println("Pinned "+pins.size()+" methods");
 }
}
