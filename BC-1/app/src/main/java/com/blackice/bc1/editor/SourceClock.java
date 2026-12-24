package com.blackice.bc1.editor;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

/** Checked source-time mapping for authored keyframes, shared by parameter,
 * strength and layer curves. Do not change the edit until all clocks fit. */
final class SourceClock {
    private SourceClock() {}
    static void checkRatio(double ratio) {
        if(!Double.isFinite(ratio)||ratio<=0d)
            throw new IllegalArgumentException("Invalid source-time scale");
    }
    static long time(long sourceMs,long fromMs,long toMs,double ratio) {
        checkRatio(ratio);
        try {
            long elapsed=Math.subtractExact(sourceMs,fromMs);
            if(ratio==1d)return Math.addExact(toMs,elapsed);
            double scaled=elapsed*ratio;
            // Preserve ordinary clip arithmetic and Math.round tie behavior.
            if(Math.abs((double)elapsed)<=0x1.0p53 && Math.abs(scaled)<0x1.0p53)
                return Math.addExact(toMs,Math.round(scaled));
        }catch(ArithmeticException wide){
            // The difference can overflow even when the mapped destination fits.
        }
        try {
            BigInteger elapsed=BigInteger.valueOf(sourceMs).subtract(BigInteger.valueOf(fromMs));
            BigInteger offset=ratio==1d?elapsed:new BigDecimal(elapsed)
                    .multiply(new BigDecimal(ratio)).add(new BigDecimal("0.5"))
                    .setScale(0,RoundingMode.FLOOR).toBigIntegerExact();
            BigInteger result=BigInteger.valueOf(toMs).add(offset);
            // BigInteger.longValueExact is Android API 31, but BLACK ICE
            // supports API 26+. bitLength excludes the sign bit, so 63 bits
            // represent exactly the signed long domain (including MIN_VALUE).
            if(result.bitLength()>63)throw new ArithmeticException("source clock overflow");
            return result.longValue();
        }catch(ArithmeticException invalid){
            throw new IllegalArgumentException("Key is outside the destination source clock",invalid);
        }
    }

    static Motion motion(Motion source,long from,long to,double ratio,boolean dropBeforeTrim) {
        checkRatio(ratio);
        Motion mapped=new Motion();
        for(int p=0;p<Motion.COUNT;p++)for(Motion.Key key:source.curves.get(p)){
            Motion.Key copy=key.copy();
            copy.timeMs=time(key.timeMs,from,to,ratio);
            // Reverse's existing transform policy drops pre-trim keys, while
            // strength, named controls and overlay-local curves retain endpoints.
            if(dropBeforeTrim && copy.timeMs<0 && p!=Motion.INTENSITY)continue;
            mapped.put(p,copy);
        }
        mapped.validate();
        return mapped;
    }

    static void replace(Motion dest,Motion staged) {
        for(int p=0;p<Motion.COUNT;p++){
            dest.curves.get(p).clear();
            dest.curves.get(p).addAll(staged.curves.get(p));
        }
    }
}
