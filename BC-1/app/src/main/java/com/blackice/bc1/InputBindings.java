package com.blackice.bc1;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Android-independent binding format. Existing numeric key:modifier entries remain valid. */
final class InputBindings {
    private InputBindings() {}
    static final int SHIFT=1, ALT=2, CTRL=4096, META=65536;
    static final int PRIMARY=1, SECONDARY=2, MIDDLE=4, BACK=8, FORWARD=16, WHEEL_UP=32, WHEEL_DOWN=64;
    static final int[] MOUSE_INPUTS={PRIMARY,SECONDARY,MIDDLE,WHEEL_UP,WHEEL_DOWN,BACK,FORWARD};

    static String key(int code,int modifiers){return code+":"+modifiers;}
    static String mouse(int button,int modifiers){return "m"+button+":"+modifiers;}
    static boolean isMouse(String token){return token!=null&&token.startsWith("m");}
    static int code(String token){String[] pieces=token.split(":",-1);return Integer.parseInt(isMouse(token)?pieces[0].substring(1):pieces[0]);}
    static int modifiers(String token){return Integer.parseInt(token.split(":",-1)[1]);}
    static boolean valid(String token){
        if(token==null)return false;
        String[] pieces=token.split(":",-1);if(pieces.length!=2)return false;
        try{
            int code=code(token),mod=modifiers(token);
            if(mod<0||(mod&~(CTRL|SHIFT|ALT|META))!=0)return false;
            if(isMouse(token)){for(int button:MOUSE_INPUTS)if(code==button)return true;return false;}
            return code>0&&code<4096;
        }catch(RuntimeException invalid){return false;}
    }
    static List<String> tokens(String value){
        LinkedHashSet<String> result=new LinkedHashSet<>();
        if(value!=null)for(String raw:value.split(",")){String token=raw.trim();if(valid(token))result.add(isMouse(token)?mouse(code(token),modifiers(token)):key(code(token),modifiers(token)));}
        return new ArrayList<>(result);
    }
    static String clean(String value){return String.join(",",tokens(value));}
    static boolean contains(String value,String token){return tokens(value).contains(token);}
    static String append(String value,String token){List<String> all=tokens(value);for(String entry:tokens(token))if(!all.contains(entry))all.add(entry);return String.join(",",all);}
    static String remove(String value,String removed){List<String> all=tokens(value);all.removeAll(tokens(removed));return String.join(",",all);}

    /** New defaults cannot claim an input already customized in an older app version. */
    static Map<String,String> withDefaults(Map<String,String> defaults,Map<String,String> customized){
        LinkedHashSet<String> claimed=new LinkedHashSet<>();
        for(String command:defaults.keySet())if(customized.containsKey(command))claimed.addAll(tokens(customized.get(command)));
        Map<String,String> effective=new LinkedHashMap<>();
        for(Map.Entry<String,String> entry:defaults.entrySet()){
            if(customized.containsKey(entry.getKey()))effective.put(entry.getKey(),clean(customized.get(entry.getKey())));
            else{List<String> available=tokens(entry.getValue());available.removeAll(claimed);effective.put(entry.getKey(),String.join(",",available));}
        }
        return effective;
    }

    static List<String> conflicts(Map<String,String> bindings,String target,String wanted){
        List<String> result=new ArrayList<>(),inputs=tokens(wanted);
        for(Map.Entry<String,String> entry:bindings.entrySet())if(!entry.getKey().equals(target)){
            for(String token:tokens(entry.getValue()))if(inputs.contains(token)){result.add(entry.getKey());break;}
        }
        return result;
    }
    /** Reassignment removes only conflicting inputs; the other command's aliases stay intact. */
    static Map<String,String> reassign(Map<String,String> bindings,String target,String wanted,boolean append){
        Map<String,String> result=new LinkedHashMap<>(bindings);String clean=clean(wanted);
        for(String conflict:conflicts(bindings,target,clean))result.put(conflict,remove(bindings.get(conflict),clean));
        result.put(target,append?append(bindings.get(target),clean):clean);return result;
    }
    static Map<String,String> resetInput(Map<String,String> bindings,Map<String,String> defaults,String token){
        Map<String,String> result=new LinkedHashMap<>();
        for(Map.Entry<String,String> entry:bindings.entrySet()){
            String value=remove(entry.getValue(),token);
            if(contains(defaults.get(entry.getKey()),token))value=append(value,token);
            result.put(entry.getKey(),value);
        }
        return result;
    }
}
