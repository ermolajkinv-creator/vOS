package org.vos.studio;

import org.vos.glass.ClockDesign;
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
    private static String with(String json,String fields) {
        return "{"+fields+","+json.substring(1);
    }
    private static String dial(String value) {return "\"dial\":\""+value+"\"";}
    private static String lockDial(String value) {return "\"lockDial\":\""+value+"\"";}

    private static void refraction(String legacy,String lock)throws IOException{
        String key="\"lockRefraction\":";
        VtsTheme old=VtsTheme.parse(legacy);
        check(old.lockRefraction==72&&!old.json().contains(key));
        String withLock=old.lock(lock).json();
        check(!withLock.contains(key)&&VtsTheme.parse(withLock).lockRefraction==72);
        for(int value:new int[]{0,68,72,100}){
            VtsTheme standalone=VtsTheme.parse(with(legacy,key+value));
            check(standalone.lockRefraction==value&&!standalone.json().contains(key));
            String json=standalone.lock(lock).json();
            check(json.contains(key)==(value!=72));
            VtsTheme saved=VtsTheme.parse(json);
            check(saved.lockRefraction==value&&lock.equals(saved.lockDial)&&saved.json().equals(json));
            check(!saved.refraction(72).json().contains(key));
            check(!saved.refraction(value).lock(null).json().contains(key));
        }
        invalid(with(withLock,key+"72,"+key+"86"));
        for(String bad:new String[]{"-1","101","72.0","7e1","\"72\"","true","false","null","[]","{}"}){
            invalid(with(legacy,key+bad));
            invalid(with(withLock,key+bad));
        }
    }

    private static void styles(String legacy)throws Exception{
        VtsTheme old=VtsTheme.parse(legacy);
        check(old.glassEnabled&&!old.frosted&&old.appearance==0&&old.dial==null&&old.lockDial==null);
        check(!old.json().contains("\"lockDial\""));
        for(boolean enabled:new boolean[]{false,true}){
            for(boolean frosted:new boolean[]{false,true}){
                VtsTheme theme=VtsTheme.parse(with(legacy,"\"glassEnabled\":"+enabled+",\"frosted\":"+frosted));
                VtsTheme restored=VtsTheme.parse(theme.json());
                check(restored.frosted==frosted&&restored.glassEnabled==enabled);
            }
        }
        invalid(with(legacy,"\"frosted\":false,\"frosted\":true"));
        for(String bad:new String[]{"0","1","null","\"true\"","\"false\""})
            invalid(with(legacy,"\"frosted\":"+bad));

        for(int mode=0;mode<=6;mode++){
            String field="\"appearance\":"+mode;
            VtsTheme simple=VtsTheme.parse(with(legacy,field));
            check(simple.appearance==mode&&simple.dial==null);
            check(VtsTheme.parse(simple.json()).appearance==mode);
            String recipe=ClockDesign.defaults(mode).encode();
            VtsTheme custom=VtsTheme.parse(with(legacy,field+","+dial(recipe)));
            check(custom.appearance==mode&&recipe.equals(custom.dial));
            VtsTheme restored=VtsTheme.parse(custom.json());
            check(restored.appearance==mode&&restored.dial.equals(recipe)&&restored.lockDial==null);
        }
        invalid(with(legacy,"\"appearance\":0,\"appearance\":1"));
        for(String bad:new String[]{"-1","7","1.0","1e0","\"1\"","true","null","{}","[]"})
            invalid(with(legacy,"\"appearance\":"+bad));

        // A dial is independent of appearance. Its weight need not be a multiple of 50.
        String recipe="5,4,0,100,701,58,57,50,18,FFE5B3,D5CDFF,77,1,0,FFDBAB";
        VtsTheme normalized=VtsTheme.parse(with(legacy,dial("00"+recipe.toLowerCase(java.util.Locale.ROOT))));
        check(normalized.appearance==0&&normalized.dial.equals(recipe));
        String lock="3,0,2,95,490,47,73,50,12,F5FCFF,BAD6FC,83,1,0,DAEEFF";
        refraction(legacy,lock);
        String sample="00"+lock.toLowerCase(java.util.Locale.ROOT);
        VtsTheme only=VtsTheme.parse(with(legacy,lockDial(sample)));
        check(only.dial==null&&lock.equals(only.lockDial));
        check(VtsTheme.parse(only.json()).lockDial.equals(lock));
        String before=normalized.json();
        VtsTheme both=VtsTheme.parse(normalized.lock(sample).json());
        check(lock.equals(both.lockDial)&&recipe.equals(both.dial));
        check(both.lock(null).json().equals(before));
        invalid(with(legacy,"\"lockdial\":\""+lock+"\""));
        for(String value:new String[]{"0,0,0,20,200,25,8,0,0,000000,000000,25,0,0,000000",
                "5,7,3,100,800,96,75,100,100,FFFFFF,FFFFFF,151,1,1,FFFFFF"}){
            VtsTheme edge=VtsTheme.parse(with(legacy,dial(value)+","+lockDial(value)));
            check(value.equals(edge.dial)&&value.equals(edge.lockDial));
        }
        invalid(with(legacy,dial(recipe)+","+dial(recipe)));
        invalid(with(legacy,lockDial(lock)+","+lockDial(lock)));
        for(String bad:new String[]{"null","true","0","[]","{}"}){
            invalid(with(legacy,"\"dial\":"+bad));
            invalid(with(before,"\"lockDial\":"+bad));
        }
        for(String bad:new String[]{"",recipe+",",recipe.substring(0,recipe.lastIndexOf(',')),
                new String(new char[101]).replace('\0','1')}){
            invalid(with(legacy,dial(bad)));
            invalid(with(before,lockDial(bad)));
        }
        int[] min={0,0,0,20,200,25,8,0,0,-1,-1,25,0,0,-1};
        int[] max={5,7,3,100,800,96,75,100,100,-1,-1,151,1,1,-1};
        for(int i=0;i<min.length;i++){
            String[] parts=recipe.split(",");
            String[] invalidValues=min[i]==-1
                    ?new String[]{"#AAFF00","FFFFFF00","FFF","00GGFF",""}
                    :new String[]{""+(min[i]-1),""+(max[i]+1),"0000"," 1","1.0","１",""};
            for(String value:invalidValues){
                parts[i]=value;
                invalid(with(legacy,dial(String.join(",",parts))));
                invalid(with(before,lockDial(String.join(",",parts))));
            }
        }
    }
    public static void main(String[] args)throws Exception{
        String name="🏝"+new String(new char[39]).replace('\0','я');
        VtsTheme exact=new VtsTheme("  "+name+"  ","#0dF278",4,100,6,1,800,true);
        check(exact.name.equals(name)&&exact.accent.equals("#0DF278"));
        String json=exact.json();
        check(exact.glassEnabled&&json.contains("\"glassEnabled\":true"));
        String legacy=json.replace(",\"glassEnabled\":true","");
        check(VtsTheme.parse(legacy).glassEnabled&&VtsTheme.parse(legacy).json().equals(json));
        styles(legacy);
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
        invalid(json.replace("\"wallpaper\":4","\"wallpaper\":12"));
        invalid(json.replace("\"wallpaper\":4","\"wallpaper\":-1"));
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
            String file=Paths.get(path).getFileName().toString();
            if(file.equals("height.vts")){
                check(theme.lockRefraction==86);
                check("1,1,2,100,360,85,75,50,12,FFFFFF,FFFFFF,35,0,0,E6F9FF".equals(theme.lockDial));
            }else if(file.equals("pearl.vts")){
                check(theme.lockRefraction==68);
                check("3,0,2,95,490,47,73,50,12,F5FCFF,BAD6FC,83,1,0,DAEEFF".equals(theme.lockDial));
            }else if(file.equals("horizon.vts")){
                check(theme.lockRefraction==74);
                check("0,0,2,100,490,84,25,50,13,FFECD6,FFECD6,85,1,0,FFEBD3".equals(theme.lockDial));
            }else if(file.equals("expressive.vts")||file.equals("dots.vts")){
                int mode=file.equals("expressive.vts")?1:2;
                check(theme.appearance==mode&&theme.wallpaper==mode+5&&theme.glassEnabled);
                check(theme.accent.equals(mode==1?"#B19AFF":"#E53D38"));
                check(ClockDesign.defaults(mode).encode().equals(theme.dial));
            }else if(theme.appearance>=3){
                int mode=theme.appearance;
                String[] ids={"neon","paper","arcade","silk"};
                check(file.equals(ids[mode-3]+".vts")&&theme.wallpaper==mode+5);
                check(ClockDesign.defaults(mode).encode().equals(theme.dial));
            }else if(file.equals("frost.vts")){
                check(theme.appearance==0&&theme.frosted&&theme.glassEnabled);
                check(theme.wallpaper==5&&theme.glass==58);
            }
            System.out.println(theme.name+" OK");
        }
        System.out.println("VTS v1 validation and round trips OK");
    }
}
