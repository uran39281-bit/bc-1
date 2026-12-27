"""Plan device batches from the release inventory and validate their individual evidence."""
from pathlib import Path
import hashlib
import json
import re
import runpy
import sys

GATE = runpy.run_path(str(Path(__file__).with_name('bc1-full-media-gate.py')))
SHARDS, BATCH = 8, 6
STABLE_EFFECT_MAX = 80
OPACITY = 'scenario/opacity-0-to-100-3883ms'
HDR = 'scenario/opacity-hdr-compat'
PLAN = Path('BC-1/app/src/androidTest/assets/qc-plan.json')
METHOD = 'actualPlaybackAndExport'
CLASS = 'com.blackice.bc1.FullMediaTest'


def check(ok, error):
    if not ok:
        raise ValueError(error)


def plan():
    required = GATE['inventory']()[0]
    check(OPACITY in required, 'Missing dedicated opacity regression')
    color_looks = {case for case in required if case.startswith('effect/') and 88 <= int(case.split('/')[1]) <= 91}
    # Balance still, live-video and proxy cases across workers.
    # Append catalog growth after the qualified 1-80 inventory so adding an
    # effect cannot rotate the named parameter/preset cases into other device
    # shards. This preserves every existing evidence slot while still making
    # each new image/video Play/export case mandatory.
    growth = {case for case in required
              if case.startswith('effect/') and int(case.split('/')[1]) > STABLE_EFFECT_MAX
              and case not in GATE['BW_LEVELS_CASES'] and case not in GATE['DARK_MASK_CASES']
              and case not in GATE['PART2_PARAMETER_CASES'] and case not in color_looks}
    ids = sorted(required - {OPACITY} - growth - GATE["MOTION_LAB_CASES"] - GATE["GRAIN_CASES"] - GATE["BW_LEVELS_CASES"] - GATE["DARK_MASK_CASES"] - GATE["PART2_PARAMETER_CASES"] - GATE["TEXT_PATH_CASES"] - GATE["VISUALIZER_CASES"] - GATE["SPLIT_SCREEN_CASES"] - color_looks,
                 key=lambda x: (x in GATE['RGB_SPLIT_CASES'], x in GATE['EXPOSURE_CASES'],
                                x.startswith('effect/'), x.split('/')[-1], x))
    shards = [[] for _ in range(SHARDS)]
    for n, case in enumerate(ids):
        shards[n % SHARDS].append(case)
    batches = [[shard[n:n+BATCH] for n in range(0, len(shard), BATCH)] for shard in shards]
    growth_shards = [[] for _ in range(SHARDS)]
    ordered_growth = sorted(growth,
                            key=lambda x: (int(x.split('/')[1]), x.split('/')[2], x.split('/')[3]))
    for n, case in enumerate(ordered_growth):
        growth_shards[n % SHARDS].append(case)
    for n, shard in enumerate(growth_shards):
        batches[n].extend(shard[i:i+BATCH] for i in range(0, len(shard), BATCH))
    # Append each new preset route to a separate batch; preserve every
    # existing case and device evidence slot.
    for n, case in enumerate(sorted(GATE["BASE_MOTION_LAB_CASES"])):
        batches[n % SHARDS].append([case])
    for n, case in enumerate(sorted(GATE["GRAIN_CASES"])):
        batches[n % SHARDS].append([case])
    for n, case in enumerate(sorted(GATE["BW_LEVELS_BASE_CASES"])):
        batches[n % SHARDS].append([case])
    for n, case in enumerate(sorted(GATE["BW_LEVELS_PARAMETER_CASES"])):
        batches[n + 4].append([case])
    for n, case in zip((6,7,4,5,2,3), sorted(GATE["DARK_MASK_CASES"])):
        batches[n].append([case])
    # Append isolated cases to existing worker slots. The two short workers
    # (6 and 4 in run 586) receive an additional case.
    for n, case in zip((6,4,2,5,3,0,1,7,6,4), sorted(GATE["PART2_PARAMETER_CASES"])):
        batches[n].append([case])
    for n, case in zip((7,6), sorted(GATE["TEXT_PATH_CASES"])):
        batches[n].append([case])
    for n, case in zip((5,7), sorted(GATE["VISUALIZER_CASES"])):
        batches[n].append([case])
    for n, case in enumerate(sorted(GATE["SPLIT_SCREEN_CASES"])):
        batches[n % SHARDS].append([case])
    for n, case in zip((6,7,4,5,2,3), sorted(GATE["DIRECTIONAL_MOTION_CASES"])):
        batches[n].append([case])
    for n, case in zip((0,1,6,7), sorted(GATE["ROLL_MOTION_CASES"])):
        batches[n].append([case])
    for n, case in zip((4,5), sorted(GATE["DOLLY_CASES"])):
        batches[n].append([case])
    # Preserve all prior evidence slots; append the sixteen new real media cases.
    for n, case in enumerate(sorted(color_looks)):
        batches[n % SHARDS].append([case])
    return batches


def check_batch(path, test_class=CLASS, test_method=METHOD):
    lines = path.read_text()
    records = lines.splitlines()
    fields, codes, status_positions = {}, [], []
    for position, line in enumerate(records):
        if line.startswith('INSTRUMENTATION_STATUS: '):
            key, _, value = line.removeprefix('INSTRUMENTATION_STATUS: ').partition('=')
            fields[key] = value
        if line.startswith('INSTRUMENTATION_STATUS_CODE: '):
            check(fields.get('class') == test_class and fields.get('test') == test_method, 'Unexpected instrumentation')
            codes.append(int(line.split(': ')[1]))
            status_positions.append(position)
            fields = {}
    # The per-test success and pretty summary can arrive before a transport
    # disconnect. Require the runner's terminal result as well, independently
    # of the shell exit code. A terminal result alone cannot prove a test passed.
    success = [i for i, line in enumerate(records) if line == 'OK (1 test)']
    terminal = [i for i, line in enumerate(records) if line.startswith('INSTRUMENTATION_CODE:')]
    check(codes == [1, 0] and len(success) == len(terminal) == 1
          and status_positions[-1] < success[0] < terminal[0]
          and records[terminal[0]] == 'INSTRUMENTATION_CODE: -1'
          and not any(line.strip() for line in records[terminal[0]+1:])
          and not re.search('FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed|shortMsg=', lines),
          f'{path.name} did not execute and pass once')


def check_frame_identity(folder):
    # Recheck the additional probe from the downloaded shard, not its earlier
    # exit status. reports() has already verified this shard's installed APK.
    output = folder / 'media/BC-1-media-0'
    native = output / 'frame-identity.txt'
    decoder = runpy.run_path(str(Path(__file__).with_name('bc1-frame-id-check.py')))
    files = [native]
    check(native.is_file() and not native.is_symlink() and native.stat().st_size > 0
          and native.resolve().is_relative_to(output.resolve()), f'Missing or invalid frame identity evidence: {native}')
    check_batch(native, 'com.blackice.bc1.FrameIdPlaybackTest', 'preparedPlaybackFrameIdentity')
    for name, rate in (('frame-identity', 100), ('frame-identity-fractional', 99)):
        probe = output / 'qa/diagnostics' / name
        videos = [probe / name for name in ('diagnostic-playback-proxy.mp4', 'export.mp4')]
        evidence = [native, probe / 'frame-identity.json', *videos]
        evidence.extend(probe / f'{kind}-{i}.png' for kind in ('play', 'screen', 'proxy', 'export') for i in range(3))
        for path in evidence:
            check(path.is_file() and not path.is_symlink() and path.stat().st_size > 0
                  and path.resolve().is_relative_to(output.resolve()), f'Missing or invalid frame identity evidence: {path}')
        for path in videos:
            decoder['verify'](path, rate)
        decoder['verify_captures'](probe, rate)
        files.extend(evidence[1:])
    return dict(status='PASS', decoded_frames_per_video=decoder['COUNT'], play_samples=6,
                rates_percent=[100, 99],
                evidence=[dict(path=str(path.relative_to(folder)), sha256=hashlib.sha256(path.read_bytes()).hexdigest())
                          for path in files])


def verify_row(folder, row, case):
    check(row.get('id') == case and row.get('status') == 'PASS', f'{case} missing or failed')
    audio = case.startswith('keyframe/Volume/') or case == 'scenario/audio-volume'
    pulse = case.startswith('motion-lab/zoom-pulse/')
    text_path = case in GATE['TEXT_PATH_CASES']
    visualizer = case in GATE['VISUALIZER_CASES']
    split_screen = case in GATE['SPLIT_SCREEN_CASES']
    for phase, method in [('playback', 'running-surface-or-audio-capture'), ('export', 'decoded-export')]:
        data = row[phase]
        check(data['method'] == method and data['test_id'] and data['metric'], f'{case} {phase} missing method')
        samples = data['samples']
        times = [GATE['verify_sample'](s) for s in samples]
        check(len(set(times)) >= 3 and times == sorted(times), f'{case} missing timestamps')
        names = set()
        for item in data['evidence']:
            name = item['path']
            path = folder / name
            check(name == path.name and not path.is_symlink() and path.is_file() and path.stat().st_size > 0
                  and name not in names and hashlib.sha256(path.read_bytes()).hexdigest() == item['sha256'],
                  f'{case} invalid {phase} evidence: {name}')
            names.add(name)
        if audio:
            files = {'playing.s16le', 'transport.json'} if phase == 'playback' else {'ice.mp4', 'media3.mp4'}
            check(files | {'sine.mp4'} == names, 'Missing source or audio outputs')
            engines = ['Play'] if phase == 'playback' else ['ICE Lite', 'Media3']
            check(len(samples) == 5 * len(engines), 'Incomplete volume curve')
            for engine in engines:
                readings = [s for s in samples if s['engine'] == engine]
                check([s['time_ms'] for s in readings] == [220, 875, 1300, 1725, 2340], 'Missing gain windows')
                for s in readings:
                    target = min(1, max(0, (s['time_ms'] - 450) / 1700))
                    if case.endswith('/easing'):
                        target = target**2
                    elif case == 'scenario/audio-volume':
                        target = 1 - target
                    check(abs(s['expected'] - target) < 1e-6 and s['tolerance'] <= (.025 if target == 0 else .075),
                          'Unexpected audio gain or tolerance')
        elif case == HDR:
            check('hdr-opacity.mp4' in names and ('hdr-media3-export.mp4' in names if phase == 'export'
                  else {'play-250.png','play-1850.png','play-3450.png'} <= names), 'Missing HDR input/output')
            check(len(samples) == 3 and samples[0]['actual'] <= 15 and samples[-1]['actual'] >= 180 and
                  samples[0]['actual'] < samples[1]['actual'] < samples[2]['actual'], 'HDR fade failed')
        else:
            controls = {'bypass.png'} | {f'reference-{n}.png' for n in range(3)}
            if split_screen:
                count = int(case.split('/')[1])
                ext = 'png' if '/image/' in case else 'mp4'
                panels = {f'panel-{i}.{ext}' for i in range(count)}
                hashes = {item['path']: item['sha256'] for item in data['evidence']}
                check(panels <= names and len({hashes[name] for name in panels}) == count,
                      'Split Screen requires distinct source media evidence')
                controls |= panels
            if visualizer:
                controls.add('visualizer-source.mp4')
                hashes = {item['path']: item['sha256'] for item in data['evidence']}
                check(controls <= names, 'Audio Visualizer: missing decoded-audio source or reference')
                check(all(len({hashes[f'reference-{n}.png'], hashes['reference-1.png'],
                                   hashes['bypass.png']}) == 3 for n in (0,2)),
                      'Audio Visualizer: controls must distinguish quiet, active and absent bars')
            if case in GATE['DOLLY_CASES']:
                controls |= {f'background-{n}.png' for n in range(3)}
                hashes = {item['path']:item['sha256'] for item in data['evidence']}
                check(controls <= names and all(hashes[f'background-{n}.png'] != hashes[f'reference-{n}.png']
                                                for n in range(3)), 'Dolly Zoom requires separate foreground controls')
            if text_path:
                controls.add('no-title.png')
                hashes = {item['path']: item['sha256'] for item in data['evidence']}
                check(controls <= names, 'Text Along Path: missing curved, straight or bare reference')
                for n in range(3):
                    check(len({hashes['no-title.png'], hashes['bypass.png'],
                               hashes[f'reference-{n}.png']}) == 3,
                          'Text Along Path: reference controls have identical evidence')
            if case in GATE['GRAIN_CASES']:
                controls |= {f'alternate-grain-{n}.png' for n in range(3)}
            if case in GATE['BW_LEVELS_CASES']:
                controls |= {f'neutral-levels-{n}.png' for n in range(3)}
            files = ({f'{kind}-{n}.png' for kind in ('play', 'screen') for n in range(3)}
                     if phase == 'playback' else {'export.mp4'})
            check(names == files | controls, f'Missing {phase} media or controls')
            check(len(samples) == 3, 'Need all three sample windows')
            for n, (s, lo, hi) in enumerate(zip(samples, (300,1500,3120), (880,2060,3820))):
                ms = s['time_ms']
                live = row['playback']['samples'][n]
                capture = live['time_ms']
                source, queued = live.get('frame_source'), live.get('presentation_us')
                if source == 'ExoPlayer.metadata':
                    check(type(queued) is int and lo * 1000 <= queued <= hi * 1000
                          and abs(queued - live['before_ms'] * 1000) <= 100_000,
                          'Frame timestamp out of sync with Play')
                    index = (queued * 30 + 500_000) // 1_000_000
                    check(abs(queued - index * 1_000_000 // 30) <= 1000, 'Off-grid frame timestamp')
                else:
                    check(source == 'direct-clock' and queued == -1 and case.startswith('effect/') and case.endswith('/video/static')
                          and int(case.split('/')[1]) not in {28,32,33,35,37,42,44,45,62,*range(70,78)},
                          'Missing queued frame timestamp for prepared playback')
                    index = (capture * 30 + 500) // 1000
                pts = index * 1_000_000 // 30
                check(type(capture) is int and lo <= capture <= hi and s['expected'] == 0 and
                      s['actual'] >= 0 and s.get('frame_index') == index and s.get('frame_time_us') == pts,
                      'Unexpected visual sample or reference frame')
                if phase == 'export':
                    check(ms == pts // 1000, 'Decoded video timestamp does not match captured frame')
                if phase == 'playback':
                    check(s.get('capture') == 'PixelCopy.SurfaceView' and
                          s.get('reference_transfer') == 'unchanged',
                          'Missing visible surface capture or color reference')
                    check(lo <= s['before_ms'] <= ms <= s['after_ms'] <= hi and
                          ms == (s['before_ms'] + s['after_ms']) // 2, 'Invalid Play bracket')
                signal = s['reference_signal']
                limit = 10 if phase == 'export' else 14 + (min(22, .22 * signal) if n == 1 else 0)
                check(0 <= signal <= 255 and s['tolerance'] <= limit + 1e-6, 'Invalid comparison')
                border = s.get('border_error')
                check(type(border) in (int, float) and 0 <= border <= s['tolerance'],
                      'Missing or out-of-tolerance border comparison')
                if visualizer or (n == 1 if pulse else n == 2) or case.endswith('/static') or signal > 12:
                    check(s['bypass_error'] - s['actual'] > .015 * signal, 'Bypass matches as well as effect')
                if split_screen:
                    errors = s.get('panel_errors')
                    count = int(case.split('/')[1])
                    check(type(errors) is list and len(errors) == count and
                          all(type(e) in (int,float) and 0 <= e <= 15 for e in errors),
                          'Split Screen requires every panel to match its independent decoded source')
                if visualizer:
                    active = s.get('reference_audio_active')
                    rms = s.get('source_rms')
                    other = s.get('other_window_error')
                    window_signal = s.get('window_signal')
                    check(type(active) is bool and active == (n == 1)
                          and type(rms) in (int,float) and .078 < rms < .099
                          and type(window_signal) in (int,float) and 1 < window_signal <= 255
                          and type(other) in (int,float) and s['actual'] + .015 * window_signal < other <= 255,
                          'Audio Visualizer: missing or ambiguous source-time response')
                if text_path:
                    no_title_signal = s.get('no_title_signal')
                    straight_signal = s.get('straight_title_signal')
                    no_title_error = s.get('no_title_error')
                    check(1 < signal <= 255 and type(no_title_signal) in (int, float)
                          and 1 < no_title_signal <= 255 and type(straight_signal) in (int, float)
                          and 1 < straight_signal <= 255 and type(no_title_error) in (int, float)
                          and s['actual'] + .015 * no_title_signal < no_title_error <= 255,
                          'Text Along Path: missing or ambiguous visible title controls')
                if case in GATE["MOTION_LAB_CASES"]:
                    frame_ms = pts // 1000
                    def eased(t):
                        return 2*t*t if t < .5 else 1-2*(1-t)*(1-t)
                    if case in GATE['DOLLY_CASES']:
                        # Independently derived projected background sizes at 250 ms intervals.
                        ratios = (1.5, 189/127, 45/31, 165/119, 9/7, 123/105, 27/25, 99/97, 1.)
                        u = max(0, min(8, (frame_ms-1000)/250))
                        i = min(7,int(u))
                        target = ratios[i]+(u-i)*(ratios[i+1]-ratios[i])
                        fg, bare = s.get('foreground_signal'), s.get('background_error')
                        check(type(fg) in (float,int) and 1 < fg <= 255 and type(bare) in (float,int)
                              and s['actual']+.015*fg < bare <= 255, 'Dolly Zoom foreground is absent or ambiguous')
                    elif pulse:
                        target = 1 + .4*eased(max(0, 1-abs(frame_ms-2000)/1000))
                    else:
                        remaining = 1-eased(max(0, min(1, (frame_ms-1000)/2000)))
                        name = case.split('/')[1]
                        target = {"push-in": 1-.35*remaining, "pull-out": 1+.4*remaining,
                                  "drift-up": .35*remaining, "drift-down": -.35*remaining,
                                  "pan-left": .35*remaining, "pan-right": -.35*remaining,
                                  "roll-in-left": 22*remaining, "roll-in-right": -22*remaining}[name]
                    value = s.get("motion_lab_value")
                    check(type(value) in (int, float) and abs(value-target) < 1e-6,
                          "Missing or incorrect Motion Lab reference")
                if case in GATE['GRAIN_CASES']:
                    size = .45 if '/fine-grain/' in case else .95
                    other = s.get('other_grain_error')
                    signal = s.get('grain_variant_signal')
                    check(type(s.get('reference_grain_size')) in (int, float)
                          and abs(s['reference_grain_size'] - size) < 1e-6 and s.get('reference_grain_speed') == .5
                          and type(other) in (int, float) and s['actual'] < other <= 255
                          and type(signal) in (int, float) and 1 < signal <= 255,
                          'Missing or ambiguous named grain variant')
                if case in GATE['BW_LEVELS_CASES']:
                    progress = min(1, max(0, (pts // 1000 - 900) / 1900))
                    target = .92 * progress if case.endswith('/intensity-keys') else .92
                    midtone = s.get('reference_bw_midtone')
                    target_mid = .15 + .75 * progress if case in GATE['BW_LEVELS_PARAMETER_CASES'] else .7
                    strength = s.get('reference_bw_strength')
                    other = s.get('neutral_levels_error')
                    signal = s.get('levels_control_signal')
                    check(s.get('reference_bw_black') == .25 and s.get('reference_bw_white') == .75
                          and type(midtone) in (int, float) and abs(midtone - target_mid) < 1e-6
                          and type(strength) in (int, float)
                          and abs(strength - target) < 1e-6 and type(other) in (int, float)
                          and 0 <= other <= 255 and type(signal) in (int, float) and 0 <= signal <= 255,
                          'Missing or incorrect B&W Levels reference')
                    if target >= .6:
                        check(1 < signal and s['actual'] < other, 'B&W Levels indistinguishable from neutral grayscale')
                    if case in GATE['BW_LEVELS_PARAMETER_CASES']:
                        alternate = s.get('other_reference_error')
                        check(type(alternate) in (int, float) and s['actual'] < alternate <= 255,
                              'Missing or ambiguous B&W Levels keyframe')
                if case in GATE['DARK_MASK_CASES']:
                    progress = min(1, max(0, (pts // 1000 - 900) / 1900))
                    mix = .92 * progress if case.endswith('/intensity-keys') else .92
                    dim = .1 + .8 * progress if case in GATE['DARK_MASK_PARAMETER_CASES'] else .5
                    for key, target in (('reference_dark_strength', mix), ('reference_dark_dim', dim),
                                        ('reference_dark_factor', 1-mix*dim)):
                        val = s.get(key)
                        check(type(val) in (int, float) and abs(val-target) < 1e-6,
                              'Missing or incorrect Dark Mask reference: ' + key)
                    if case in GATE['DARK_MASK_PARAMETER_CASES']:
                        alternate = s.get('other_reference_error')
                        check(type(alternate) in (int, float) and s['actual'] < alternate <= 255,
                              'Missing or ambiguous Dark Mask keyframe')
                if case in GATE['PART2_PARAMETER_CASES']:
                    # Independent expectation, not an authored key value or
                    # reference supplied by the device. The clip authors source
                    # keys relative to its nonzero source trim and fixed strength.
                    effect = int(case.split('/')[1])
                    control, start, end = {81: (0, .3, .7), 82: (1, .1, .9),
                                           83: (1, .1, .9), 84: (0, .1, .9),
                                           85: (0, .1, .9)}[effect]
                    target = start + (end-start) * min(1, max(0, (pts // 1000 - 900) / 1900))
                    actual_value, strength = s.get('reference_part2_value'), s.get('reference_part2_strength')
                    alternate = s.get('other_reference_error')
                    check(type(s.get('reference_part2_control')) is int
                          and s['reference_part2_control'] == control
                          and type(s.get('reference_part2_trim_ms')) is int
                          and s['reference_part2_trim_ms'] == (1000 if '/image/' in case else 150)
                          and type(actual_value) in (int, float) and abs(actual_value-target) < 1e-6
                          and type(strength) in (int, float) and abs(strength-.92) < 1e-6
                          and type(alternate) in (int, float) and s['actual'] < alternate <= 255,
                          'Missing or ambiguous Part 2 named-control keyframe')
                if case in GATE['RGB_SPLIT_CASES']:
                    target = .5 * min(1, max(0, (pts // 1000 - 900) / 1900))
                    angle = s.get('reference_angle')
                    other = s.get('other_reference_error')
                    check(type(angle) in (int, float) and abs(angle - target) < 1e-6,
                          'Missing or incorrect RGB Split angle reference')
                    check(type(other) in (int, float) and s['actual'] < other <= 255,
                          'Missing or ambiguous RGB Split frame')
                if case in GATE['EXPOSURE_CASES']:
                    target = .125 + .75 * min(1, max(0, (pts // 1000 - 900) / 1900))
                    exposure = s.get('reference_exposure')
                    other = s.get('other_reference_error')
                    check(type(exposure) in (int, float) and abs(exposure - target) < 1e-6,
                          'Missing or incorrect Light exposure reference')
                    check(type(other) in (int, float) and s['actual'] < other <= 255,
                          'Missing or ambiguous Light exposure frame')
                    if case in GATE['PRESET_CASES']:
                        # The copied ease-in starts 500 ms before the visible trim.
                        target = .25 + .75 * min(1, (pts // 1000 + 500) / 3300)**2
                        strength = s.get('reference_strength')
                        check(type(strength) in (int, float) and abs(strength - target) < 1e-6,
                              'Missing or incorrect pasted Light strength')
            if visualizer:
                check(all(s['reference_signal'] > 1 for s in samples), 'Audio Visualizer: missing visible bars')
            elif pulse:
                check(samples[0]['reference_signal'] <= 1 and samples[2]['reference_signal'] <= 1
                      and samples[1]['reference_signal'] > 12,
                      'Motion Lab pulse must visibly peak and return to base')
            else:
                check(samples[-1]['reference_signal'] > 1, 'No effect in reference')
    if visualizer:
        def source_hash(phase):
            return next(item['sha256'] for item in row[phase]['evidence'] if item['path'] == 'visualizer-source.mp4')
        check(source_hash('playback') == source_hash('export'), 'Audio Visualizer: source changed between routes')
    if audio:
        from audio_evidence import verify
        verify(folder, row)
    elif case == HDR:
        from hdr_evidence import verify
        verify(folder, row)


def collect(output, provenance, index):
    parts = plan()[index]
    installed = json.loads((output / 'installed-apk-check.json').read_text())
    sha = provenance['files']['application']['sha256']
    check(json.loads((output / 'installed-apk-provenance.json').read_text()) == provenance,
          'Provenance changed since installation')
    check(installed['result'] == 'PASS' and installed['package'] == provenance['package']
          and installed['input_apk_sha256'] == installed['installed_apk_sha256'] == sha, 'Wrong APK installed')
    expected = {f'{index}-{b}-{i}': case for b, part in enumerate(parts) for i, case in enumerate(part)}
    base = output / 'qa/media'
    problems, rows = [], []
    for b in range(len(parts)):
        try:
            check_batch(output / f'batch-{b}.txt')
        except (OSError, ValueError) as exc:
            problems.append(str(exc))
    for key, case in expected.items():
        folder = base / key
        try:
            check(not (folder / 'failure.txt').exists(), f'{case} failed instrumentation')
            row = json.loads((folder / 'case.json').read_text())
            verify_row(folder, row, case)
            for phase in ('playback', 'export'):
                for file in row[phase]['evidence']:
                    file['path'] = key + '/' + file['path']
            rows.append(row)
        except (OSError, ValueError, KeyError, TypeError, IndexError, SystemExit) as exc:
            problems.append(f'{case}: {exc}')
    # The final job replays collection with the aggregate present. It is checked
    # by reports() against the individual device records after reconstruction.
    unexpected = {f.name for f in base.iterdir() if f.name != 'full-media-qc.json'
                  or not f.is_file() or f.is_symlink()} - expected.keys() if base.is_dir() else set()
    if unexpected:
        problems.append('Unexpected evidence directories: ' + str(sorted(unexpected)))
    summary = dict(source_commit=provenance['source_commit'], apk_sha256=sha,
                   shard=index, required=len(expected), passed=len(rows), problems=problems,
                   passed_ids=[r['id'] for r in rows])
    print(json.dumps(summary, indent=2))
    (output / 'coverage.json').write_text(json.dumps(summary, indent=2) + '\n')
    check(not problems and len(rows) == len(expected), 'Incomplete Android media shard')
    return dict(source_commit=provenance['source_commit'], apk_sha256=sha, cases=rows)


def reports(folder, provenance):
    for index in range(SHARDS):
        output = folder / 'media' / f'BC-1-media-{index}'
        report = output / 'qa/media/full-media-qc.json'
        actual = collect(output, provenance, index)
        check(actual == json.loads(report.read_text()), f'Shard {index} report differs from original device data')
        yield report, actual


if __name__ == '__main__':
    if sys.argv[1] == 'plan':
        PLAN.parent.mkdir(parents=True, exist_ok=True)
        PLAN.write_text(json.dumps(plan()) + '\n')
    elif sys.argv[1] == 'batches':
        print(len(plan()[int(sys.argv[2])]))
    elif sys.argv[1] == 'collect':
        dest = Path('BC-1/app/build/reports/androidTests')
        report = dest / 'qa/media/full-media-qc.json'
        report.unlink(missing_ok=True)
        result = collect(dest, json.loads(Path('qualification/build/apk-provenance.json').read_text()), int(sys.argv[2]))
        report.write_text(json.dumps(result, indent=2, allow_nan=False) + '\n')
    else:
        sys.exit('Use plan, batches <shard>, or collect <shard>')
