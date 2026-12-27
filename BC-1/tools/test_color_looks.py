#!/usr/bin/env python3
"""Headless GLES regression checks for the four new BLACK ICE color looks.

Uses the shipping catalog and specialized shaders, plus the shared layer effect
pass used by the ICE Lite/Media3 stack. Requires the same deps as the previews.
"""
import ctypes as C
import json
from pathlib import Path
import subprocess
import tempfile
import numpy as np
from PIL import Image
from generate_effect_previews import (ASSETS, RENDER_WIDTH, RENDER_HEIGHT,
                                      Renderer, export_catalog)


def main():
    with tempfile.TemporaryDirectory(prefix="bc1-color-looks-") as temp:
        work = Path(temp)
        catalog = export_catalog(work)
        # Generate the real stack pass with the shipping Java helper.
        source = work / "ColorLookPasses.java"
        source.write_text("""
import com.blackice.bc1.core.LayerShader;
import java.nio.file.*;
public class ColorLookPasses {
    public static void main(String[] args) throws Exception {
        Path target=Paths.get(args[0]); Files.createDirectories(target);
        String fragment=Files.readString(Paths.get(args[1]));
        for(int id=88;id<=91;id++)
            Files.writeString(target.resolve(String.format("effect-%03d.frag",id)),
                    LayerShader.effectPass(fragment,id));
    }
}
""")
        classes=work/"classes"
        subprocess.run(["java","-m","jdk.compiler/com.sun.tools.javac.Main","-cp",str(classes),
                        "-d",str(classes),str(source)],check=True)
        passes=work/"stack"
        (passes/"specialized").mkdir(parents=True)
        subprocess.run(["java","-cp",str(classes),"ColorLookPasses",str(passes/"specialized"),
                        str(ASSETS/"shaders/video.frag")],check=True)
        y,x=np.indices((RENDER_HEIGHT,RENDER_WIDTH))
        target=np.stack([x*255//(RENDER_WIDTH-1),y*255//(RENDER_HEIGHT-1),
                         (x+y)*255//(RENDER_WIDTH+RENDER_HEIGHT-2),
                         ((x//32+y//24)%4)*85],axis=-1).astype(np.uint8)
        image=Image.fromarray(target,"RGBA")
        report=[]
        renderer=Renderer()
        try:
            renderer.upload(image)
            base=np.asarray(renderer.render(catalog[0],0,work))
            for effect in catalog[88:92]:
                def render(e,t=0):
                    return np.asarray(renderer.render(e,t,work))
                actual=render(effect)
                assert np.array_equal(actual[:,:,3],base[:,:,3]),effect["name"]+" changed alpha"
                assert np.array_equal(render(dict(effect,strength=0)),base),effect["name"]+" zero-strength bypass"
                assert np.array_equal(render(effect,2),actual),effect["name"]+" unexpected time dependence"
                delta=np.abs(actual[:,:,:3].astype(np.int16)-base[:,:,:3].astype(np.int16)).mean()
                assert delta>1,effect["name"]+" invisible"
                differences=[]
                for i in range(4):
                    outputs=[]
                    for value in (0.,1.):
                        params=effect["params"].copy();params[i]=value
                        result=render(dict(effect,params=params))
                        assert np.array_equal(result[:,:,3],base[:,:,3])
                        outputs.append(result)
                    control_delta=np.abs(outputs[0].astype(np.int16)-outputs[1].astype(np.int16)).mean()
                    assert control_delta>.10,(effect["name"],i,control_delta)
                    differences.append(round(float(control_delta),4))
                # Silver Noir at full strength is genuinely neutral monochrome.
                if effect["id"]==91:
                    assert np.array_equal(actual[:,:,0],actual[:,:,1]) and np.array_equal(actual[:,:,1],actual[:,:,2])
                # Compile the actual separated version rather than compare duplicated formulas.
                program=renderer.programs.pop(effect["id"])
                renderer.gl("glDeleteProgram",None,C.c_uint)(program)
                stack=np.asarray(renderer.render(effect,0,passes))
                assert np.array_equal(actual,stack),effect["name"]+" pass mismatch"
                report.append({"id":effect["id"],"name":effect["name"],"defaultRGBDelta":round(float(delta),4),
                               "controlDeltas":differences,"alphaPreserved":True,"zeroStrengthIdentity":True,
                               "singleStackPixelMatch":True})
        finally:
            renderer.close()
        print(json.dumps({"effects":report,"passed":len(report)},indent=2))

if __name__=="__main__":
    main()
