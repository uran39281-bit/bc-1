package com.blackice.bc1.core;
import java.util.*;
/** Display groups only; serialized IDs and the existing processing taxonomy remain unchanged. See {@link EffectGroups}. */
public final class EffectCatalogBrowser {
    public static final String[] CATEGORIES=EffectGroups.CATEGORIES;
    private EffectCatalogBrowser(){}
    /** Navigation result only. Presets author transform keys, never an effect slot. */
    public static boolean matchesMotionLab(String query,String[] presets){
        String term=query.trim().replaceAll("[-_\\s]+"," ").toLowerCase(Locale.ROOT);
        if(term.equals("motion")||term.equals("motion lab")||term.equals("motion labs"))return true;
        if(term.length()<3)return false;
        for(String name:presets)if(name.toLowerCase(Locale.ROOT).contains(term))return true;
        return false;
    }
    public static List<EffectGroups.Entry> entries(int category,String query){return EffectGroups.entries(category,query);}
}
