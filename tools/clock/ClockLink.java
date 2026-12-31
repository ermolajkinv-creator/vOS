import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.immutable.*;
import java.util.*;
import java.io.File;

/** Link the freshly compiled callbacks with a precompiled Lineage SystemUI.
 * No opcode edits. Reject any other class layout or method signature. */
public class ClockLink {
    private static final String HOST="Lcom/android/systemui/shared/clocks/view/FlexClockViewGroup;";
    private static final String SIZE="updateMeasuredSize-itKAJC4";
    private static final Map<String,String> STOCK=Map.of(
            "onDraw(Landroid/graphics/Canvas;)V","drawDigits",
            "onMeasure(II)V","measureDigits",
            SIZE+"(Z)V","measureDigitSize",
            "setDozeFraction(F)V","dozeDigits");
    static String signature(Method m){
        return m.getName()+"("+String.join("",m.getParameterTypes())+")"+m.getReturnType();
    }
    static Method named(Method m,String name){
        return new ImmutableMethod(HOST,name,m.getParameters(),m.getReturnType(),m.getAccessFlags(),
                m.getAnnotations(),m.getHiddenApiRestrictions(),m.getImplementation());
    }
    static ClassDef combine(ClassDef base,ClassDef callbacks){
        if(!"Landroid/view/ViewGroup;".equals(base.getSuperclass())||
           !base.getSuperclass().equals(callbacks.getSuperclass()))throw new IllegalStateException("base");
        List<Field> fields=new ArrayList<>();
        List<Method> methods=new ArrayList<>();
        Set<String> names=new HashSet<>(),sigs=new HashSet<>(),required=new HashSet<>(STOCK.keySet());
        Set<String> placeholders=new HashSet<>();
        for(ClassDef c:List.of(base,callbacks))for(Field f:c.getFields()){
            if(!names.add(f.getName()))throw new IllegalStateException("duplicate field");
            fields.add(f);
        }
        for(Method m:base.getMethods()){
            if(required.remove(signature(m))){
                if(m.getAccessFlags()!=17)throw new IllegalStateException("unexpected host method");
                m=named(m,STOCK.get(signature(m)));
            }
            methods.add(m);
            sigs.add(signature(m));
        }
        if(!required.isEmpty())throw new IllegalStateException(required.toString());
        for(Method m:callbacks.getMethods()){
            if(m.getName().equals("<init>"))continue;
            if(m.getImplementation()==null){
                if(!sigs.contains(signature(m)))throw new IllegalStateException(signature(m));
                placeholders.add(m.getName());continue;
            }
            if(m.getName().equals("updateDigitSize"))m=named(m,SIZE);
            if(!sigs.add(signature(m)))throw new IllegalStateException(signature(m));
            methods.add(m);
        }
        if(!sigs.containsAll(STOCK.keySet())||!placeholders.equals(new HashSet<>(STOCK.values())))
            throw new IllegalStateException("incomplete ABI");
        return new ImmutableClassDef(HOST,base.getAccessFlags(),base.getSuperclass(),base.getInterfaces(),
                base.getSourceFile(),base.getAnnotations(),fields,methods);
    }
    public static void main(String[] args)throws Exception{
        File out=new File(args[2]);
        var container=DexFileFactory.loadDexContainer(new File(args[0]),null);
        var code=DexFileFactory.loadDexFile(args[1],null);
        ClassDef callbacks=null;
        List<ClassDef> extra=new ArrayList<>();
        for(ClassDef c:code.getClasses()){
            if(c.getType().equals(HOST))callbacks=c;
            else if(c.getType().startsWith("Lorg/vos/"))extra.add(c);
            else throw new IllegalStateException(c.getType());
        }
        int count=0;
        for(String name:container.getDexEntryNames()){
            if(!name.matches("classes[23]?\\.dex"))throw new IllegalStateException(name);
            var original=container.getEntry(name).getDexFile();
            List<ClassDef> rest=new ArrayList<>();
            ClassDef face=null;
            for(ClassDef c:original.getClasses()){
                if(c.getType().equals(HOST))face=c;else rest.add(c);
            }
            if(face==null)continue;
            count++;
            extra.add(combine(face,callbacks));
            DexFileFactory.writeDexFile(new File(out,name).getPath(),new ImmutableDexFile(original.getOpcodes(),rest));
            System.out.printf("%s retained %d classes, rebuilt %s%n",name,rest.size(),HOST);
        }
        if(count!=1)throw new IllegalStateException("clock host count "+count);
        DexFileFactory.writeDexFile(new File(out,"classes4.dex").getPath(),new ImmutableDexFile(code.getOpcodes(),extra));
    }
}
