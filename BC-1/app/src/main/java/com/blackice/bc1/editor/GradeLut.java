package com.blackice.bc1.editor;

import java.io.InputStream;
import java.io.IOException;
import java.util.Base64;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Portable color grades attached to the existing Ice Grade and Levels modes.
 * Older instances have no grade object. Their original equations stay untouched.
 * A generated atlas is ordered red-fastest, then green, then blue.
 */
public final class GradeLut {
    static final int EDGE = 33;
    private GradeLut() {}

    public static JSONObject importCube(InputStream source) throws IOException, JSONException {
        return CubeLut.read(source);
    }

    public static JSONObject grade(EffectInstance e) {
        return e == null || (e.type != 11 && e.type != 20) || e.settings == null
                ? null : e.settings.optJSONObject("grade");
    }

    public static int size(EffectInstance e) {
        JSONObject g = grade(e);
        if (g == null) return 0;
        String mode = g.optString("mode");
        if ("tone".equals(mode) || "curves".equals(mode)) return EDGE;
        if ("cube".equals(mode)) {
            JSONObject c = g.optJSONObject("cube");
            int n = c == null ? 0 : c.optInt("size");
            return n >= 2 && n <= EDGE ? n : 0;
        }
        return 0;
    }

    public static String title(EffectInstance e) {
        JSONObject g = grade(e);
        if (g == null) return null;
        switch (g.optString("mode")) {
            case "tone": return "Tone Copy";
            case "cube": return "Imported LUT";
            case "curves": return "RGB curves";
            default: return null;
        }
    }

    /** An edit replaces the settings object, so the live renderer can cache an atlas by identity. */
    public static JSONObject settings(EffectInstance e, String mode, JSONObject data) {
        try {
            JSONObject settings = e.settings == null ? new JSONObject() : new JSONObject(e.settings.toString());
            JSONObject g = settings.optJSONObject("grade");
            if (g == null) g = new JSONObject();
            if (data != null) g.put(mode, data);
            g.put("mode",mode);
            return settings.put("grade",g);
        } catch (JSONException invalid) { throw new IllegalArgumentException("Cannot store this grade.",invalid); }
    }

    public static void validate(EffectInstance e) {
        JSONObject g = grade(e);
        if (g == null) return;
        String mode = g.optString("mode");
        if (!mode.equals("base") && !(e.type == 20 && mode.equals("curves"))
                && !(e.type == 11 && (mode.equals("tone") || mode.equals("cube"))))
            throw new IllegalArgumentException("Unknown grade mode.");
        if (g.has("tone") || mode.equals("tone")) Tone.read(g.optJSONObject("tone"));
        if (g.has("curves") || mode.equals("curves")) Curves.read(g.optJSONObject("curves"));
        if (g.has("cube") || mode.equals("cube")) cubeBytes(g.optJSONObject("cube"));
    }

    private static byte[] cubeBytes(JSONObject c) {
        int n = c == null ? 0 : c.optInt("size");
        String raw = c == null ? "" : c.optString("data");
        if (n < 2 || n > EDGE || raw.length() != 4*n*n*n)
            throw new IllegalArgumentException("Invalid .cube dimensions.");
        // Avoid escaped slashes in Android JSON for large areas of clipped highlights.
        byte[] data = Base64.getUrlDecoder().decode(raw);
        if (data.length != 3*n*n*n) throw new IllegalArgumentException("Invalid .cube colors.");
        return data;
    }

    /** Call only on texture creation or when the grade changes. */
    public static byte[] rgba(EffectInstance e) {
        int n = size(e);
        if (n == 0) return null;
        JSONObject g = grade(e);
        byte[] out = new byte[4*n*n*n];
        if (g.optString("mode").equals("cube")) {
            byte[] bytes = cubeBytes(g.optJSONObject("cube"));
            for(int i=0,j=0; i<bytes.length;) {
                out[j++]=bytes[i++]; out[j++]=bytes[i++]; out[j++]=bytes[i++]; out[j++]=(byte)255;
            }
        } else {
            Mapping map = g.optString("mode").equals("tone")
                    ? Tone.read(g.optJSONObject("tone")) : Curves.read(g.optJSONObject("curves"));
            int i=0;
            float scale=1f/(n-1);
            for (int b=0;b<n;b++) for (int v=0;v<n;v++) for (int r=0;r<n;r++) {
                int color=map.rgb(r*scale,v*scale,b*scale);
                out[i++]=(byte)(color>>16); out[i++]=(byte)(color>>8);
                out[i++]=(byte)color; out[i++]=(byte)255;
            }
        }
        return out;
    }

    static float clamp(float v) { return Math.max(0f,Math.min(1f,v)); }
    static int byteValue(float v) { return Math.round(clamp(v)*255f); }
    private static int pack(float r,float g,float b) {
        return (byteValue(r)<<16)|(byteValue(g)<<8)|byteValue(b);
    }

    public interface Mapping {
        int rgb(float r,float g,float b);

        /** Display preview only. Output shaders apply the animated strength and Mix on GPU. */
        default int preview(int argb, float mix) {
            int mapped = rgb(((argb>>16)&255)/255f, ((argb>>8)&255)/255f, (argb&255)/255f);
            int out = argb & 0xff000000;
            for(int shift=0;shift<=16;shift+=8) {
                int original=(argb>>shift)&255;
                int channel=(mapped>>shift)&255;
                out |= Math.round(original+(channel-original)*clamp(mix)) << shift;
            }
            return out;
        }
    }

    /** BT.709 luma and two chroma residuals, stored as means and standard deviations. */
    public static final class Stats {
        private final float[] moments;
        private Stats(float[] values) { moments=values; }

        public static Stats measure(int[] argb, int stride, int left, int top, int right, int bottom) {
            if (stride<1 || left<0 || top<0 || right<=left || bottom<=top || right>stride || bottom>argb.length/stride)
                throw new IllegalArgumentException("Choose a region inside the image.");
            // Ignore letterbox bars at the boundaries. Retain dark content within the frame.
            int first=top;
            while (first<bottom && blackRow(argb,stride,left,right,first)) first++;
            if (first<bottom) {
                top=first;
                while (top+1<bottom && blackRow(argb,stride,left,right,bottom-1)) bottom--;
            }
            double sumY=0, sumU=0, sumV=0, sqY=0, sqU=0, sqV=0, weight=0;
            for(int y=top;y<bottom;y++) for(int x=left;x<right;x++) {
                int p=argb[y*stride+x];
                float w=(p>>>24)/255f;
                if (w<.1f) continue;
                float r=((p>>>16)&255)/255f, g=((p>>>8)&255)/255f, b=(p&255)/255f;
                float light=.2126f*r+.7152f*g+.0722f*b, u=r-light, v=b-light;
                sumY+=light*w; sumU+=u*w; sumV+=v*w;
                sqY+=light*light*w; sqU+=u*u*w; sqV+=v*v*w;
                weight+=w;
            }
            if(weight==0) throw new IllegalArgumentException("Choose a visible area with opaque pixels.");
            double y=sumY/weight, u=sumU/weight, v=sumV/weight;
            return new Stats(new float[]{(float)y,(float)u,(float)v,
                    deviation(sqY/weight-y*y),deviation(sqU/weight-u*u),deviation(sqV/weight-v*v)});
        }

        private static float deviation(double variance){return (float)Math.sqrt(Math.max(0,variance));}
        private static boolean blackRow(int[] pixels,int stride,int left,int right,int y){
            for(int i=left;i<right;i++){
                int p=pixels[y*stride+i];
                if((p>>>24)>24 && ((p&255)>6 || ((p>>8)&255)>6 || ((p>>16)&255)>6)) return false;
            }
            return true;
        }

        private JSONArray json() throws JSONException {
            JSONArray a=new JSONArray();
            for (float v:moments) a.put((double)v);
            return a;
        }

        private static Stats read(JSONArray a) {
            if(a==null || a.length()!=6) throw new IllegalArgumentException("Missing Tone Copy analysis.");
            float[] values=new float[6];
            for(int i=0;i<6;i++){
                float v=(float)a.optDouble(i,Double.NaN);
                if(!Float.isFinite(v)||v>1.0001f||v<((i==1||i==2)?-1:0))
                    throw new IllegalArgumentException("Invalid Tone Copy values.");
                values[i]=v;
            }
            return new Stats(values);
        }
    }

    /** Shot-locked matching. Flat references cannot collapse a channel or amplify noise without bound. */
    public static final class Tone implements Mapping {
        public int color=85, light=70, contrast=70;
        public boolean skin=true, highlights=true;
        private final Stats source, reference;
        private final float[] gain=new float[3];

        public Tone(Stats from,Stats to) {
            source=from; reference=to;
            for(int i=0;i<3;i++) {
                float s=from.moments[i+3], t=to.moments[i+3];
                gain[i]=Math.max(.4f,Math.min(2.5f,(t+.025f)/(s+.025f)));
            }
        }

        private static float smooth(float low,float high,float x) {
            float t=clamp((x-low)/(high-low));
            return t*t*(3f-2f*t);
        }

        @Override public int rgb(float r,float g,float b) {
            float[] s=source.moments,t=reference.moments;
            float y=.2126f*r+.7152f*g+.0722f*b,u=r-y,v=b-y;
            float fade=highlights ? 1-smooth(.72f,.99f,y) : 1;
            float protect=skin ? smooth(.02f,.1f,r-g)*smooth(-.02f,.06f,g-b)
                    *smooth(.06f,.25f,y)*(1-smooth(.45f,.75f,r-b)) : 0;
            float luminance=y+fade*((t[0]-s[0])*light*.01f+(y-s[0])*(gain[0]-1)*contrast*.01f);
            float chroma=fade*(1-.85f*protect)*color*.01f;
            float red=u+((u-s[1])*(gain[1]-1)+(t[1]-s[1]))*chroma;
            float blue=v+((v-s[2])*(gain[2]-1)+(t[2]-s[2]))*chroma;
            return pack(luminance+red,luminance-(.2126f*red+.0722f*blue)/.7152f,luminance+blue);
        }

        public JSONObject json() throws JSONException {
            return new JSONObject().put("source",source.json()).put("reference",reference.json())
                    .put("color",color).put("light",light).put("contrast",contrast)
                    .put("skin",skin).put("highlights",highlights);
        }

        public static Tone read(JSONObject q) {
            if(q==null) throw new IllegalArgumentException("Missing Tone Copy settings.");
            Tone t=new Tone(Stats.read(q.optJSONArray("source")),Stats.read(q.optJSONArray("reference")));
            t.color=q.optInt("color",-1); t.light=q.optInt("light",-1); t.contrast=q.optInt("contrast",-1);
            if(t.color<0 || t.color>100 || t.light<0 || t.light>100 || t.contrast<0 || t.contrast>100)
                throw new IllegalArgumentException("Invalid Tone Copy amount.");
            t.skin=q.optBoolean("skin",true); t.highlights=q.optBoolean("highlights",true);
            return t;
        }
    }

    /** Ordered editable points per master, red, green and blue channel. */
    public static final class Curves implements Mapping {
        public static final int LIMIT=12;
        public int black=0, white=255;
        private final int[][] x=new int[4][LIMIT], y=new int[4][LIMIT];
        private final int[] count=new int[4];

        public Curves(){ for(int c=0;c<4;c++) reset(c); }
        public void reset(int c){count[c]=2; x[c][0]=y[c][0]=0; x[c][1]=y[c][1]=255;}
        public int count(int c){return count[c];}
        public int x(int c,int i){return x[c][i];}
        public int y(int c,int i){return y[c][i];}

        public int insert(int c,int at,int value) {
            int i=0;
            while(i<count[c] && x[c][i]<at) i++;
            if(i<count[c] && x[c][i]==at) return i;
            if(i==0 || i==count[c] || count[c]>=LIMIT) return -1;
            for(int j=count[c];j>i;j--){x[c][j]=x[c][j-1];y[c][j]=y[c][j-1];}
            count[c]++;
            move(c,i,at,value);
            return i;
        }

        public void move(int c,int i,int at,int value) {
            if(i>0 && i<count[c]-1) x[c][i]=Math.max(x[c][i-1]+1,Math.min(x[c][i+1]-1,at));
            y[c][i]=Math.max(0,Math.min(255,value));
        }

        public void remove(int c,int i) {
            if(i<=0 || i>=count[c]-1) return;
            count[c]--;
            for(int j=i;j<count[c];j++){x[c][j]=x[c][j+1];y[c][j]=y[c][j+1];}
        }

        private float channel(int c,float value) {
            float p=clamp(value)*255;
            int i=1;
            while(i<count[c]-1 && x[c][i]<p) i++;
            float t=(p-x[c][i-1])/(x[c][i]-x[c][i-1]);
            return (y[c][i-1]+(y[c][i]-y[c][i-1])*t)/255f;
        }
        private float output(int c,float v) {return channel(c,channel(0,(v*255-black)/(white-black)));}
        @Override public int rgb(float r,float g,float b) {
            return pack(output(1,r),output(2,g),output(3,b));
        }

        public JSONObject json() throws JSONException {
            JSONArray all=new JSONArray();
            for(int c=0;c<4;c++) {
                JSONArray points=new JSONArray();
                for(int i=0;i<count[c];i++) points.put(x[c][i]).put(y[c][i]);
                all.put(points);
            }
            return new JSONObject().put("black",black).put("white",white).put("points",all);
        }
        public static Curves read(JSONObject q) {
            Curves curves=new Curves();
            if(q==null) throw new IllegalArgumentException("Missing RGB curves.");
            curves.black=q.optInt("black",-1); curves.white=q.optInt("white",-1);
            JSONArray all=q.optJSONArray("points");
            if(curves.black<0 || curves.white>255 || curves.white<=curves.black || all==null || all.length()!=4)
                throw new IllegalArgumentException("Invalid input levels.");
            for(int c=0;c<4;c++) {
                JSONArray points=all.optJSONArray(c);
                if(points==null || points.length()<4 || points.length()>LIMIT*2 || points.length()%2!=0)
                    throw new IllegalArgumentException("Invalid RGB curve.");
                curves.count[c]=points.length()/2;
                int previous=-1;
                for(int i=0;i<curves.count[c];i++){
                    int px=points.optInt(i*2,-1), py=points.optInt(i*2+1,-1);
                    if(px<=previous || (i==0 && px!=0) || (i==curves.count[c]-1 && px!=255) || py<0 || py>255)
                        throw new IllegalArgumentException("Invalid RGB control point.");
                    curves.x[c][i]=px; curves.y[c][i]=py; previous=px;
                }
            }
            return curves;
        }
    }
}
