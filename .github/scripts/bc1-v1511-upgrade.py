"""Install the retained-key release over the published 1.5.10 and verify a real saved project survives.
Runs only on the disposable CI emulator. Never clears application data or uninstalls either build.
"""
import atexit,hashlib,json,os,pathlib,re,shlex,struct,subprocess,time,urllib.request,xml.etree.ElementTree as ET,zlib
PKG='com.blackice.bc1.preview'
OUT=pathlib.Path(os.environ.get('BC1_UPGRADE_OUTPUT','publish'))
OLD=OUT/'previous-v1510.apk'
NEW=pathlib.Path(os.environ.get('BC1_UPGRADE_APK',str(OUT/'BLACK-ICE-v1.5.11-Preview-build55.apk')))
NAME='Upgrade fixture'
ID='v1511-upgrade-fixture'
BASE_TEST_JAR='/system/framework/android.test.base.jar'
CERTIFICATE='3c578586198b9ebadd9496d38e25851ec0e90d918684dc4994e03d1d7f29a29d'
def run(*args,data=None):
    return subprocess.run(args,input=data,stdout=subprocess.PIPE,stderr=subprocess.PIPE,check=True,timeout=120).stdout

def adb(*args,data=None):return run('adb',*args,data=data)
def private(path,data=None):
    if data is None:return adb('exec-out','run-as',PKG,'cat',path)
    adb('shell','run-as',PKG,'sh','-c',shlex.quote('cat > '+path),data=data)
def snapshot_succeeded(dump):
    # Legacy UiAutomator sends STATUS 1 (start), 0 (test pass), then -1
    # (run summary). The summary is also emitted after failures, so neither it
    # nor an "OK" string proves that our helper actually ran successfully.
    records=[];fields={}
    for line in dump.decode('utf-8',errors='replace').splitlines():
        if line.startswith('INSTRUMENTATION_STATUS: '):
            key,separator,value=line[len('INSTRUMENTATION_STATUS: '):].partition('=')
            if separator:fields[key]=value
        elif line.startswith('INSTRUMENTATION_STATUS_CODE: '):
            try:code=int(line.split(':',1)[1])
            except ValueError:return False
            records.append((code,fields));fields={}
    if fields or [code for code,_ in records]!=[1,0,-1]:return False
    identity={'class':'Bc1UiSnapshot','test':'testSnapshot','current':'1','numtests':'1'}
    if any(any(fields.get(k)!=v for k,v in identity.items()) for _,fields in records[:2]):return False
    if any(k in records[-1][1] for k in identity):return False
    if any('stack' in fields or 'shortMsg' in fields for _,fields in records):return False
    return not re.search(rb'(?:INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED|FAILURES!!!|Test run failed|Process crashed)',dump,re.IGNORECASE)
def tree():
    # The foreground work clock updates every second, so the CLI dump command's
    # one-second global idle requirement can time out indefinitely. Snapshot the
    # live tree instead; callers still wait for and assert the actual controls.
    dump=b''
    try:
        adb('shell','rm','-f','/data/local/tmp/v156-ui.xml')
        dump=subprocess.run(['adb','shell','uiautomator','runtest',
            BASE_TEST_JAR,'/data/local/tmp/bc1-ui-snapshot.jar','-c','Bc1UiSnapshot#testSnapshot'],
            stdout=subprocess.PIPE,stderr=subprocess.STDOUT,check=True,timeout=20).stdout
        if not snapshot_succeeded(dump):
            (OUT/'upgrade-ui-last.txt').write_bytes(dump)
            raise AssertionError('Live hierarchy helper failed; see upgrade-ui-last.txt')
        raw=adb('exec-out','cat','/data/local/tmp/v156-ui.xml')
    except (subprocess.CalledProcessError,subprocess.TimeoutExpired) as error:
        (OUT/'upgrade-ui-last.txt').write_bytes(dump+(error.stdout or b'')+(error.stderr or b''))
        return ET.Element('hierarchy')
    (OUT/'upgrade-ui-last.txt').write_bytes(dump+b'\n'+raw)
    try:return ET.fromstring(raw)
    except ET.ParseError:return ET.Element('hierarchy')
def diagnostics():
    if (OUT/'upgrade-verification.json').exists():return
    for filename,args in [('upgrade-failure.png',('exec-out','screencap','-p')),('upgrade-logcat.txt',('logcat','-d','-t','1500'))]:
        try:(OUT/filename).write_bytes(adb(*args))
        except Exception:pass
atexit.register(diagnostics)
def click(label):
    deadline=time.monotonic()+45
    while time.monotonic()<deadline:
        nodes=list(tree().iter('node'))
        # A real user upgrade sees the new startup notes. Acknowledge that actual
        # modal through its UI instead of forging the acknowledgement preference.
        notes=any(n.get('text')=='Patch notes' for n in nodes)
        if notes:
            proceed=next((n for n in nodes if n.get('text')=='Continue'),None)
            if proceed is not None:
                x1,y1,x2,y2=map(int,re.findall(r'\d+',proceed.get('bounds')))
                adb('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2))
                time.sleep(.5)
                continue
        for n in nodes:
            if n.get('text')==label or n.get('content-desc')==label:
                x1,y1,x2,y2=map(int,re.findall(r'\d+',n.get('bounds')))
                if x2>x1 and y2>y1:
                    adb('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2));return
        time.sleep(.5)
    raise AssertionError('Control not available: '+label)
def open_project(verify_title=True):
    adb('shell','am','start','-n',PKG+'/com.blackice.bc1.HomeActivity')
    click(NAME)
    for _ in range(30):
        resumed=adb('shell','dumpsys','activity','activities').decode()
        if any('EditorActivity' in line and ('Resumed' in line or 'topResumed' in line) for line in resumed.splitlines()):
            time.sleep(5)
            if not verify_title:return  # Saving/schema migration below proves the intended project opened.
            labels=' '.join(n.get('text','') for n in tree().iter('node'))
            assert 'Could not reopen' not in labels,labels[-2000:]
            if NAME in labels:return
        time.sleep(.5)
    raise AssertionError('Project did not open in editor')
def subset(expected,actual):
    if isinstance(expected,dict):
        for k,v in expected.items():subset(v,actual[k])
    elif isinstance(expected,list):
        if len(expected)==6 and all(isinstance(x,(int,float)) for x in expected) and len(actual)==8:
            assert actual[6] and actual[7]==-1, 'Legacy interpolation must remain unchanged'
            actual=actual[:6]
        if len(expected) in (2,4) and all(isinstance(x,(int,float)) for x in expected[:2]) and len(actual)==8:
            assert actual[4:]==[0,0,1,1], 'Legacy fill handles must retain linear defaults'
            if len(expected)==2:assert actual[2] and actual[3]==0, 'Legacy fill interpolation changed'
            actual=actual[:len(expected)]
        if len(expected)==2 and all(isinstance(x,(int,float)) for x in expected) and len(actual)==4:
            assert actual[2] and actual[3]==0, "Legacy fill interpolation must stay linear"
            actual=actual[:2]
        assert len(expected)==len(actual)
        for a,b in zip(expected,actual):subset(a,b)
    elif isinstance(expected,float):assert abs(expected-actual)<1e-5,(expected,actual)
    else:assert expected==actual,(expected,actual)

OUT.mkdir(parents=True,exist_ok=True)
(OUT/'upgrade-verification.json').unlink(missing_ok=True)
# Android split RepetitiveTest into this runtime jar; the legacy launcher omits it.
adb('shell','test','-r',BASE_TEST_JAR)
adb('push','upgrade-tools/bc1-ui-snapshot.jar','/data/local/tmp/bc1-ui-snapshot.jar')
if not OLD.exists():urllib.request.urlretrieve('https://raw.githubusercontent.com/uran39281-bit/bc-1/test-apk/preview/v1.5.10-run47719263245/BLACK-ICE-v1.5.10-Preview-build54.apk',OLD)
assert hashlib.sha256(OLD.read_bytes()).hexdigest()=='be52ad3790d3f92e654077780c48174b579ad60f0f846eae4507a6f018c86b11'
assert NEW.is_file(),'The exact retained-key v1.5.11 APK is required before the upgrade test'
sdk=os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
assert sdk,'Android SDK is required for retained-key signature verification'
apksigner=pathlib.Path(os.environ.get('BC1_APKSIGNER',str(pathlib.Path(sdk)/'build-tools/35.0.0/apksigner')))
for apk in (OLD,NEW):
    signatures=run(str(apksigner),'verify','--print-certs',str(apk)).decode()
    assert re.findall(r'^Signer #[0-9]+ certificate SHA-256 digest: ([0-9a-f]+)$',signatures,re.MULTILINE)==[CERTIFICATE], 'APK must use the original Preview certificate'
signed_apk_sha256=hashlib.sha256(NEW.read_bytes()).hexdigest()
print(adb('install','-r',str(OLD)).decode(),flush=True)
old_package=adb('shell','dumpsys','package',PKG).decode()
assert 'versionCode=54' in old_package and 'versionName=1.5.10' in old_package,'Old retained Preview must actually be installed'
adb('shell','wm','size','1920x1080');adb('shell','wm','density','160')
adb('shell','run-as',PKG,'mkdir','-p','files/media','files/projects-v1','shared_prefs')
# The old and new versions both own the foreground-only work clock. Retain the durable
# total and verify that the new version continues counting only while foregrounded.
clock_path='shared_prefs/project-work-clocks.xml'
CLOCK_TOTAL=123456
clock_start=time.monotonic()
private(clock_path,('<map><long name="'+ID+'" value="'+str(CLOCK_TOTAL)+'"/></map>').encode())
def clock_values():
    return {n.get('name'):n.get('value') for n in ET.fromstring(private(clock_path))}
def verify_clock(minimum=CLOCK_TOTAL):
    for _ in range(40):
        values=clock_values();total=int(values.get(ID,'-1'))
        if ID+'-paused' not in values and total>=minimum:
            upper=CLOCK_TOTAL+int((time.monotonic()-clock_start+10)*1000)
            assert total<=upper,('Clock charged more than elapsed test time',total,upper)
            return total
        time.sleep(.25)
    raise AssertionError(('Foreground clock total was not retained',values,minimum))
def verify_background_clock():
    before_background=verify_clock()
    time.sleep(2)
    adb('shell','input','keyevent','3')  # Home invokes the real Activity onPause checkpoint.
    previous=None;stable_since=time.monotonic()
    for _ in range(40):
        current=verify_clock(before_background+1000)
        if current!=previous:previous=current;stable_since=time.monotonic()
        elif time.monotonic()-stable_since>=.75:break
        time.sleep(.25)
    else:raise AssertionError('Foreground clock checkpoint did not settle after Home')
    time.sleep(2)
    stopped=verify_clock()
    assert stopped==previous,('Work clock continued charging background time',previous,stopped)
    return dict(legacy_total_ms=CLOCK_TOTAL,legacy_foreground_total_retained=True,
                foreground_sample_ms=before_background,background_checkpoint_ms=stopped,
                background_observation_ms=2000)

# Preserve the old wide/landscape layout choice during this real APK upgrade.
space_path='shared_prefs/bc1-editor.xml'
private(space_path,b'<map><int name="workspace-focus" value="1"/></map>')
def verify_space():
    values={n.get('name'):n.get('value') for n in ET.fromstring(private(space_path))}
    assert values['workspace-focus']=='1','Saved wide/landscape layout choice changed'
    assert 'portrait-workspace-focus' not in values,'First portrait launch must use its Balanced default without overwriting preferences'

# v1.5.10 added persistent workspace dimensions. The real old APK must load these
# separate desktop/phone preferences, and build 55 must retain them through upgrade.
workspace_path='shared_prefs/bc1-workspace-layout.xml'
workspace_expected={'desktop.left':'344','desktop.right':'286','desktop.timeline':'224',
                    'desktop.left-collapsed':'false','desktop.right-collapsed':'false',
                    'mobile-landscape.left':'240','mobile-landscape.timeline':'128'}
workspace_xml='<map>'+''.join(('<boolean' if value in ('true','false') else '<int')+
    ' name="'+key+'" value="'+value+'"/>' for key,value in workspace_expected.items())+'</map>'
private(workspace_path,workspace_xml.encode())
def verify_workspace():
    values={node.get('name'):node.get('value') for node in ET.fromstring(private(workspace_path))}
    for key,value in workspace_expected.items():
        assert values.get(key)==value,('Saved workspace preference changed',key,value,values.get(key))
    return {key:values[key] for key in workspace_expected}

# Small deterministic PNG: private source media retained byte-for-byte across the APK upgrade.
def chunk(kind,data):return struct.pack('>I',len(data))+kind+data+struct.pack('>I',zlib.crc32(kind+data)&0xffffffff)
png=b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>2I5B',64,32,8,6,0,0,0))+chunk(b'IDAT',zlib.compress((b'\0'+bytes([24,85,140,255])*64)*32))+chunk(b'IEND',b'')
private('files/media/upgrade-source.png',png)
private('files/media/upgrade-library.png',png)
# Rotation animation covering every interpolation representation the new Easing Curve Editor must leave alone
# until a person edits that interval: a custom cubic, a legacy analytic preset (Ease Out) and a final key.
rotation=[[0,0,.2,.6,.7,.1,'curve-a',-1],[1000,90,0,0,.58,1,'curve-b',2],[2000,180,0,0,1,1,'curve-c',0]]
motion=[[] for _ in range(12)];motion[3]=rotation
motion[5]=[[100,.2,0,0,1,1,'strength-start',0],[1500,.8,.25,.1,.75,.9,'strength-end',-1]]
clip=dict(id='upgrade-image',uri=f'file:///data/user/0/{PKG}/files/media/upgrade-source.png',name='Preserved image',image=True,sourceDurationMs=2000,inMs=100,outMs=1600,effect=12,intensity=.5,opacity=.8,volume=1,transition=-1,transitionMs=0,easing=0,width=64,height=32,rotation=17,x=.12,y=-.1,scale=.7,motion=motion)
shape=dict(id='upgrade-shape',text='Rectangle',shape=14,startMs=0,endMs=1500,x=-.3,y=.1,scale=1.2,opacity=.65,rotation=29,color=-16731137)
shape["fill"]=dict(gradient=True,solid=dict(base=-1,keys=[]),angle=dict(base=0,keys=[[0,0],[1500,90]]),stops=[dict(id="left",position=dict(base=0,keys=[]),color=dict(base=-65536,keys=[[0,-65536],[1500,-16776961]])),dict(id="right",position=dict(base=1,keys=[]),color=dict(base=-16776961,keys=[]))],active=["left","right"],structures=[])
library=[dict(id='library-upgrade-image',uri=clip['uri'],name=clip['name'],image=True,audioOnly=False,
              sourceDurationMs=2000,inMs=0,outMs=2000,width=64,height=32),
         dict(id='upgrade-pool-only',uri=f'file:///data/user/0/{PKG}/files/media/upgrade-library.png',
              name='Preserved pool-only image',image=True,audioOnly=False,
              sourceDurationMs=2000,inMs=0,outMs=2000,width=64,height=32)]
project=dict(schema=11,id=ID,name=NAME,portrait=False,previewHeight=540,playheadMs=500,frameRate=30,
             clips=[clip],library=library,overlays=[shape])
path='files/projects-v1/'+ID+'.json'
private(path,json.dumps(project,indent=2).encode())
# Both versions have the live work clock; use the real registered Save shortcut
# rather than requiring the editor's accessibility hierarchy to become idle.
open_project(verify_title=False)
adb('shell','input','keycombination','113','47')
for _ in range(44):
    before_bytes=private(path)
    before=json.loads(before_bytes)
    # The legacy fixture was written pretty-printed; 1.5.10 migrates it to compact
    # schema 12, which proves that the installed old release really saved it.
    if before.get('schema')==12 and b'\n  ' not in before_bytes:break
    time.sleep(.25)
else:raise AssertionError('1.5.10 Ctrl+S did not rewrite the fixture')
legacy_expected=dict(project);legacy_expected['schema']=12;subset(legacy_expected,before)
before_stack=before['clips'][0]['effects']
assert len(before_stack)==1 and before_stack[0]['type']==12 and before_stack[0]['id']=='legacy-upgrade-image','1.5.10 must perform its own deterministic legacy-effect migration'
old_clock_total=verify_clock()
verify_space()
verify_workspace()
assert len(before['clips'])==1 and len(before['library'])==2,'Old release must save the pool-only item without inserting it on the timeline'
print('1.5.10 saved fixture verified; upgrading in place',flush=True)
adb('shell','am','force-stop',PKG)
print(adb('install','-r',str(NEW)).decode(),flush=True)
package=adb('shell','dumpsys','package',PKG).decode();assert 'versionCode=55' in package and 'versionName=1.5.11' in package
# Re-indent the old fixture so the new build's own compact schema-12 save is observable.
private(path,json.dumps(before,indent=2).encode())
assert verify_clock(old_clock_total)>=old_clock_total
open_project(verify_title=False)
print('Opened upgraded editor; saving through Ctrl+S',flush=True)
adb('shell','input','keycombination','113','47')
for _ in range(44):
    after_bytes=private(path)
    after=json.loads(after_bytes)
    if after.get('schema')==12 and b'\n  ' not in after_bytes:break
    time.sleep(.25)
else:raise AssertionError('1.5.11 Ctrl+S did not rewrite the project')
(OUT/'upgrade-before-project.json').write_text(json.dumps(before,indent=2)+'\n')
(OUT/'upgrade-after-project.json').write_text(json.dumps(after,indent=2)+'\n')
# Preserve every field the retained 1.5.10 build actually saved, not only the
# hand-authored fixture subset (including the existing effect-instance identity).
subset(before,after)
retained_clock_total=verify_clock(old_clock_total)
verify_space()
verify_workspace()
assert after['library']==before['library'] and len(after['clips'])==1,'Upgrade must preserve the media pool without adding timeline clips'
assert after['clips'][0]['effect']==12,'Saved effect must survive the upgrade'
stack=after['clips'][0]['effects']
assert len(stack)==1 and stack[0]['type']==12 and stack[0]['id']=='legacy-upgrade-image',('Saved effect must keep its deterministic instance identity',[(e.get('id'),e.get('type')) for e in stack])
assert stack==before_stack,'Existing effect stack changed across upgrade'
assert stack[0]['intensity']==after['clips'][0]['intensity'] and stack[0]['motion'][5]==after['clips'][0]['motion'][5],'Effect intensity and its own curve must be retained'

# Opening and saving must not rewrite any interval: custom cubic and legacy preset keep their stored data.
assert [list(k) for k in after['clips'][0]['motion'][3]]==[list(k) for k in before['clips'][0]['motion'][3]],'Easing intervals changed during upgrade'
assert after['clips'][0]['motion'][3][0][7]==-1 and after['clips'][0]['motion'][3][1][7]==2 and after['clips'][0]['motion'][3][2][7]==0
assert private('files/media/upgrade-source.png')==png
assert private('files/media/upgrade-library.png')==png
(OUT/'upgrade-after.png').write_bytes(adb('exec-out','screencap','-p'))
report=dict(result='PASS',from_version='1.5.10 (54)',to_version='1.5.11 (55)',package=PKG,project_id=ID,source_sha256=hashlib.sha256(png).hexdigest(),verified=['Install -r accepted original Preview signing lineage','Project saved by 1.5.10 opens in 1.5.11 and saves again as schema 12','Source URI and original image bytes retained','Trim, opacity, rotation, scale, position and rotation keyframes retained','Custom cubic handles and the legacy Ease Out preset keep their stored ids, discriminators and coordinates','Shape, timing, opacity and legacy linear gradient/color keys retained','Canvas and frame rate unchanged','Saved clip effect retained','Existing foreground-only work-clock total is retained'])
report.update(signed_apk_sha256=signed_apk_sha256,previous_apk_sha256=hashlib.sha256(OLD.read_bytes()).hexdigest(),certificate_sha256=CERTIFICATE,physical_device_tested=False,workspace_preferences=verify_workspace(),media_pool_items=len(after['library']),timeline_clips=len(after['clips']))
report['verified'].extend(['Pool-only image remains in the project media pool without creating a timeline clip','Desktop and mobile-landscape panel dimensions remain separate and unchanged'])
adb('shell','wm','size','824x1784');adb('shell','wm','density','320');time.sleep(2)
verify_space()
fullscreen=[n for n in tree().iter('node') if n.get('content-desc')=='Fullscreen preview']
assert len(fullscreen)==1,'Portrait preview fullscreen control must be available'
preview_bounds=list(map(int,re.findall(r'\d+',fullscreen[0].get('bounds'))))
assert preview_bounds[3]>824*.7,('Retained Expand timeline shrank the new portrait preview',preview_bounds)
report['verified'].append('Saved wide/landscape Expand timeline choice survives; Samsung-shaped portrait opens at full Balanced reference height')
(OUT/'upgrade-phone-base.png').write_bytes(adb('exec-out','screencap','-p'))
click('Add content');time.sleep(.5)
labels={n.get('content-desc','') for n in tree().iter('node')}
assert all('Filter '+kind in labels for kind in ['All','Video','Audio','Image','Shapes','Favorites']),labels
(OUT/'upgrade-phone-add.png').write_bytes(adb('exec-out','screencap','-p'))
adb('shell','input','keyevent','4');time.sleep(.5)
subset(after,json.loads(private(path)))
assert private('files/media/upgrade-source.png')==png
assert private('files/media/upgrade-library.png')==png
report['verified'].append('Portrait Add Media opens with all six real filters; Back retains the saved graph and original source bytes')
verify_workspace()
report['work_clock']=verify_background_clock()
report['work_clock']['after_upgrade_total_ms']=retained_clock_total
report['verified'].append('Foreground work time continues after upgrade and stops while the app is in the background')
(OUT/'upgrade-verification.json').write_text(json.dumps(report,indent=2)+'\n')
print(json.dumps(report,indent=2))
OLD.unlink()
(OUT/'upgrade-ui-last.txt').unlink(missing_ok=True)
