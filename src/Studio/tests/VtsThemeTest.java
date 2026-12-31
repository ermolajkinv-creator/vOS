package org.vos.studio;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/** Plain JVM checks. Pass paths to any bundled VTS files as arguments. */
public final class VtsThemeTest {
    private static void check(boolean value){
        if(!value)throw new AssertionError();
    }
    private static VtsTheme parse(byte[] value)throws IOException{
        return VtsTheme.parse(new ByteArrayInputStream(value));
    }
    private static void invalid(byte[] value){
        try{parse(value);}catch(IOException expected){return;}
        throw new AssertionError("Unexpectedly accepted invalid input");
    }
    private static void invalid(String value){invalid(value.getBytes(StandardCharsets.UTF_8));}
    public static void main(String[] args)throws Exception{
        String name="🏝"+new String(new char[39]).replace('\0','я');
        VtsTheme exact=new VtsTheme("  "+name+"  ","#0dF278",4,100,6,1,800,true);
        check(exact.name.equals(name)&&exact.accent.equals("#0DF278"));
        String json=exact.json();
        check(exact.glassEnabled&&json.contains("\"glassEnabled\":true"));
        String legacy=json.replace(",\"glassEnabled\":true","");
        check(VtsTheme.parse(legacy).glassEnabled&&VtsTheme.parse(legacy).json().equals(json));
        VtsTheme flat=new VtsTheme(name,"#0DF278",4,100,6,1,800,true,false);
        check(flat.json().contains("\"glassEnabled\":false"));
        VtsTheme restored=VtsTheme.parse(flat.json());
        check(!restored.glassEnabled&&restored.glass==100&&restored.themedIcons);
        invalid(json.replace("{","{\"glassEnabled\":false,"));
        invalid(json.replace("\"themedIcons\":true,",""));
        for(String bad:new String[]{"0","1","null","\"false\""})
            invalid(json.replace("\"glassEnabled\":true","\"glassEnabled\":"+bad));
        byte[] raw=json.getBytes(StandardCharsets.UTF_8);
        byte[] large=Arrays.copyOf(raw,VtsTheme.LIMIT);
        Arrays.fill(large,raw.length,large.length,(byte)' ');
        check(parse(large).json().equals(json));
        invalid(Arrays.copyOf(large,large.length+1));
        invalid("\ufeff"+json);
        invalid(new byte[]{(byte)0xff});
        invalid(json+"{}");
        invalid(json.replace("{","{\"weight\":200,"));
        invalid(json.replace("{","{\"unknown\":1,"));
        invalid(json.replace("\"version\":1,",""));
        invalid(json.replace("\"version\":1","\"version\":2"));
        invalid(json.replace("true","1"));
        invalid(json.replace("true","\"true\""));
        invalid(json.replace("#0DF278","#AABBCCDD"));
        for(String bad:new String[]{"800.0","801","225","\"800\"","8e2","0800","true","null","[]","{}"})
            invalid(json.replace("800",bad));
        for(String bad:new String[]{"","  ",name+"x","\\u0000","\\u0085","\\ud800","\\u202e","\\u2066"})
            invalid(json.replace(name,bad));
        VtsTheme quote=new VtsTheme("Тема \"А\" \\ Б","#00aa22",0,0,4,0,200,false);
        check(VtsTheme.parse(quote.json()).name.equals(quote.name));
        for(String path:args)try(InputStream input=Files.newInputStream(Paths.get(path))){
            VtsTheme theme=VtsTheme.parse(input);
            check(VtsTheme.parse(theme.json()).json().equals(theme.json()));
            System.out.println(theme.name+" OK");
        }
        System.out.println("VTS v1 validation and round trips OK");
    }
}
