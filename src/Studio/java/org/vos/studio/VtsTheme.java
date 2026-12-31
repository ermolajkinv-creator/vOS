package org.vos.studio;

import org.vos.glass.Looks;

import org.vos.glass.ClockDesign;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** v1 themes are a fixed set of plain values. Never dereference a string from a theme. */
final class VtsTheme {
    static final int LIMIT=32768;
    static final String MIME="application/vnd.vos.theme";
    final String name,accent;
    final int wallpaper,glass,columns,clock,weight;
    final boolean themedIcons,glassEnabled;
    int appearance;
    boolean frosted;
    VtsTheme frost(boolean matte){frosted=matte;return this;}
    String material(){
        if(appearance!=0)return Looks.name(appearance);
        return glassEnabled?(frosted?"Матовое ":"Жидкое ")+glass+" %":"Без стекла";
    }
    String dial;
    String lockDial;
    static final int DEFAULT_REFRACTION=72;
    int lockRefraction=DEFAULT_REFRACTION;
    VtsTheme refraction(int value)throws IOException{
        lockRefraction=range(value,0,100);return this;
    }
    VtsTheme customize(int mode,String face)throws IOException{
        appearance=range(mode,0,Looks.COUNT-1);dial=face==null?null:ClockDesign.decode(face).encode();return this;
    }
    VtsTheme lock(String face)throws IOException{
        lockDial=face==null?null:ClockDesign.decode(face).encode();return this;
    }

    VtsTheme(String name,String accent,int wallpaper,int glass,int columns,int clock,
             int weight,boolean themedIcons) throws IOException {
        this(name,accent,wallpaper,glass,columns,clock,weight,themedIcons,true);
    }

    VtsTheme(String name,String accent,int wallpaper,int glass,int columns,int clock,
             int weight,boolean themedIcons,boolean glassEnabled) throws IOException {
        this.name=cleanName(name);
        if(!accent.matches("#[A-Fa-f0-9]{6}"))throw new IOException("accent");
        this.accent=accent.toUpperCase(Locale.ROOT);
        this.wallpaper=range(wallpaper,0,Looks.WALLPAPERS-1);this.glass=range(glass,0,100);
        this.columns=range(columns,4,6);this.clock=range(clock,0,1);
        this.weight=range(weight,200,800);
        if(weight%50!=0)throw new IOException("weight");
        this.themedIcons=themedIcons;
        this.glassEnabled=glassEnabled;
    }

    private static int range(int n,int min,int max) throws IOException {
        if(n<min||n>max)throw new IOException("range");
        return n;
    }
    private static String cleanName(String name) throws IOException {
        int begin=-1,end=0;
        for(int i=0;i<name.length();){
            int c=name.codePointAt(i);
            if(Character.isISOControl(c)||Character.getType(c)==Character.SURROGATE||
                    (c>=0x202a&&c<=0x202e)||(c>=0x2066&&c<=0x2069))
                throw new IOException("name");
            int next=i+Character.charCount(c);
            if(!Character.isWhitespace(c)&&!Character.isSpaceChar(c)){
                if(begin<0)begin=i;
                end=next;
            }
            i=next;
        }
        if(begin<0||name.codePointCount(begin,end)>40)throw new IOException("name");
        return name.substring(begin,end);
    }

    String json(){
        String escaped=name.replace("\\","\\\\").replace("\"","\\\"");
        return "{\"version\":1,\"name\":\""+escaped+"\",\"accent\":\""+accent+"\",\"wallpaper\":"+wallpaper+
               ",\"glass\":"+glass+",\"columns\":"+columns+",\"clock\":"+clock+
               ",\"weight\":"+weight+",\"themedIcons\":"+themedIcons+
               ",\"glassEnabled\":"+glassEnabled+(frosted?",\"frosted\":true":"")+(appearance==0?"":",\"appearance\":"+appearance)+
               (dial==null?"":",\"dial\":\""+dial+"\"")+
               (lockDial==null?"":",\"lockDial\":\""+lockDial+"\"")+
               (lockDial!=null&&lockRefraction!=DEFAULT_REFRACTION?",\"lockRefraction\":"+lockRefraction:"")+"}\n";
    }

    static VtsTheme parse(InputStream input) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] chunk=new byte[2048];
        while(true){
            int n=input.read(chunk,0,Math.min(chunk.length,LIMIT+1-out.size()));
            if(n==-1)break;
            if(n==0||out.size()+n>LIMIT)throw new IOException("size");
            out.write(chunk,0,n);
        }
        return parse(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(out.toByteArray())).toString());
    }
    static VtsTheme parse(String json) throws IOException {
        if(json.length()>LIMIT||json.getBytes(StandardCharsets.UTF_8).length>LIMIT)throw new IOException("size");
        return new Reader(json).theme();
    }

    // Only the flat v1 grammar is accepted. No nesting, comments, coercions or duplicate keys.
    private static final class Reader {
        final String text;
        int pos;
        Reader(String text){this.text=text;}
        IOException error(){return new IOException("Invalid VTS at "+pos);}
        void space(){
            while(pos<text.length()&&" \t\r\n".indexOf(text.charAt(pos))>=0)pos++;
        }
        boolean take(char c){
            space();
            if(pos>=text.length()||text.charAt(pos)!=c)return false;
            pos++;return true;
        }
        void require(char c)throws IOException{if(!take(c))throw error();}
        String string()throws IOException {
            require('"');
            StringBuilder result=new StringBuilder();
            while(pos<text.length()){
                char c=text.charAt(pos++);
                if(c=='"')return result.toString();
                if(c<32)throw error();
                if(c=='\\'){
                    if(pos==text.length())throw error();
                    char escape=text.charAt(pos++);
                    if(escape=='u'){
                        int code=0;
                        for(int i=0;i<4;i++){
                            if(pos==text.length())throw error();
                            char digit=text.charAt(pos++);
                            int value=Character.digit(digit,16);
                            if(digit>127||value<0)throw error();
                            code=(code<<4)+value;
                        }
                        c=(char)code;
                    }else if(escape=='/'||escape=='\\'||escape=='"')c=escape;
                    else throw error(); // Escaped control characters cannot occur in any v1 field.
                }
                result.append(c);
            }
            throw error();
        }
        int number()throws IOException{
            space();int start=pos;
            if(pos<text.length()&&text.charAt(pos)=='-')pos++;
            int digits=pos;
            while(pos<text.length()&&text.charAt(pos)>='0'&&text.charAt(pos)<='9')pos++;
            int count=pos-digits;
            if(count==0||count>3||(count>1&&text.charAt(digits)=='0'))throw error();
            return Integer.parseInt(text.substring(start,pos));
        }
        boolean flag()throws IOException{
            space();
            if(text.startsWith("true",pos)){pos+=4;return true;}
            if(text.startsWith("false",pos)){pos+=5;return false;}
            throw error();
        }
        VtsTheme theme()throws IOException{
            Map<String,Object> fields=new HashMap<>();
            require('{');
            do{
                String key=string();
                if(fields.containsKey(key))throw error();
                require(':');
                switch(key){
                    case "name":case "accent":case "dial":case "lockDial":fields.put(key,string());break;
                    case "frosted":case "themedIcons":case "glassEnabled":fields.put(key,flag());break;
                    case "version":case "wallpaper":case "glass":case "columns":
                    case "clock":case "weight":case "appearance":case "lockRefraction":fields.put(key,number());break;
                    default:throw error();
                }
            }while(take(','));
            require('}');space();
            Integer mode=(Integer)fields.remove("appearance");
            String dial=(String)fields.remove("dial");
            String lockDial=(String)fields.remove("lockDial");
            Integer refraction=(Integer)fields.remove("lockRefraction");
            Boolean matte=(Boolean)fields.remove("frosted");
            Boolean glassEnabled=(Boolean)fields.remove("glassEnabled");
            if(pos!=text.length()||fields.size()!=9||!Integer.valueOf(1).equals(fields.get("version")))throw error();
            return new VtsTheme((String)fields.get("name"),(String)fields.get("accent"),
                (Integer)fields.get("wallpaper"),(Integer)fields.get("glass"),
                (Integer)fields.get("columns"),(Integer)fields.get("clock"),
                (Integer)fields.get("weight"),(Boolean)fields.get("themedIcons"),
                glassEnabled==null||glassEnabled).customize(mode==null?0:mode,dial)
                .lock(lockDial).refraction(refraction==null?DEFAULT_REFRACTION:refraction)
                .frost(Boolean.TRUE.equals(matte));
        }
    }
}
