"""Split native tests across clean emulators and account for every method once."""
from pathlib import Path
from collections import Counter
import re, sys

root = Path("BC-1/app/src/androidTest/java")
groups = {k:{} for k in ("effects","video","catalog","workspace")}
for src in sorted(root.rglob("*.java")):
    text = src.read_text()
    methods = re.findall(r"@Test\b\s*(?:\([^)]*\))?\s*public\s+void\s+(\w+)",text)
    assert len(methods)==len(re.findall(r"@Test\b",text)), f"Check native discovery for {src}"
    if not methods:
        continue
    name = ".".join(src.relative_to(root).with_suffix("").parts)
    if src.stem in ("EffectParamsTest","MediaShapesTest","MobileSheetTest","MenuConsistencyTest"):
        group="effects"
    elif ".engine." in name or src.stem=="VideoEditorTest":
        group="video"
    elif src.stem[0]<="I":
        group="catalog"
    else:
        group="workspace"
    groups[group][name]=methods

def completed(text):
    result=Counter()
    fields={}
    for line in text.splitlines():
        if line.startswith("INSTRUMENTATION_STATUS: "):
            k, _, v=line.removeprefix("INSTRUMENTATION_STATUS: ").partition("=")
            fields[k]=v
        if line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            if int(line.split(": ")[1]) == 0:
                result[(fields["class"],fields["test"])]+=1
            fields={}
    return result

if __name__=="__main__":
    if sys.argv[1]=="list":
        print(",".join(groups[sys.argv[2]]))
    elif sys.argv[1]=="check":
        group=sys.argv[2]
        want=Counter((k,m) for k,v in groups[group].items() for m in v)
        got=completed(Path(sys.argv[3]).read_text())
        assert got==want and got, (group,"Missing",want-got,"Unexpected",got-want)
        print(group, sum(got.values()), "native test methods passed once")
    else:
        sys.exit("Expected list or check")
