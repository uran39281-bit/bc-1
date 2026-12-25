package com.blackice.bc1.editor;

import java.util.Locale;

/** UI uses RGBA order, while the project and renderer store packed ARGB. */
public final class FillColor {
    private FillColor() {}

    public static String hex(int color) {
        return String.format(Locale.US, "#%06X%02X", color & 0xffffff, color >>> 24);
    }
    public static int parseHex(String input) {
        String text=input.trim();
        if(text.startsWith("#"))text=text.substring(1);
        if(!text.matches("[a-fA-F0-9]{6}([a-fA-F0-9]{2})?"))
            throw new IllegalArgumentException("Use #RRGGBB or #RRGGBBAA");
        long value=Long.parseLong(text,16);
        return text.length()==6 ? 0xff000000|(int)value : Integer.rotateRight((int)value,8);
    }
    public static String rgba(int color) {
        return (color>>16&255)+", "+(color>>8&255)+", "+(color&255)+", "+(color>>>24);
    }
    public static int parseRgba(String input) {
        String[] fields=input.split(",",-1);
        String error="Enter R, G, B, A from 0 to 255";
        if(fields.length!=4)throw new IllegalArgumentException(error);
        int packed=0;
        for(String field:fields){
            String text=field.trim();
            if(!text.matches("[0-9]{1,3}")||Integer.parseInt(text)>255)
                throw new IllegalArgumentException(error);
            packed=packed<<8|Integer.parseInt(text);
        }
        return Integer.rotateRight(packed,8);
    }

    public static double brightness(int color) {
        return Math.max((color>>16)&255,Math.max((color>>8)&255,color&255))/255d;
    }
    /** Replace HSV value, preserving hue and saturation. Zero starts on the grey axis. */
    public static int adjust(int color,double brightness,double alpha) {
        if(alpha>=0)color=(color&0xffffff)|((int)Math.round(alpha*255)<<24);
        if(brightness<0)return color;
        double original=brightness(color);
        if(original==0)return (color&0xff000000)|((int)Math.round(brightness*255)*0x010101);
        double ratio=brightness/original;
        int r=(int)Math.round((color>>16&255)*ratio);
        int g=(int)Math.round((color>>8&255)*ratio);
        int b=(int)Math.round((color&255)*ratio);
        return (color&0xff000000)|(r<<16)|(g<<8)|b;
    }
}
