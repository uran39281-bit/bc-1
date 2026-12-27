"""Verify the actual Part 2 evaluation APK and its test companion using Android SDK tools."""
import hashlib
import os
import json
from pathlib import Path
import re
import subprocess
import sys

def check(valid, message):
    if not valid:
        raise ValueError(message)

def verify(tools, root, provenance, sha):
    check(provenance['source_commit'] == sha and re.fullmatch('[a-f0-9]{40}', sha), 'Wrong commit')
    package, version, code = provenance['package'], provenance['version'], provenance['version_code']
    check((package, version, code) == ('com.blackice.bc1.candidate', '1.6.0', 61), 'Unexpected target')
    record = dict(source_commit=sha, package=package, version=version, version_code=code,
                  distribution='BLACK ICE Candidate', files={})
    for kind, name in [('application', 'debug/app-debug.apk'),
                       ('instrumentation', 'androidTest/debug/app-debug-androidTest.apk')]:
        apk = root / name
        with apk.open('rb') as stream:
            digest = hashlib.file_digest(stream, 'sha256').hexdigest()
        check(provenance['files'][kind] == dict(size_bytes=apk.stat().st_size, sha256=digest),
              'File does not match build record for ' + kind)
        result = subprocess.check_output([tools/'apksigner', 'verify', '--verbose', '--print-certs', apk],
                                         text=True, timeout=90)
        signers = re.findall(r'^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$', result, re.M)
        check(len(signers) == 1 and re.search(r'^Verified using v[23] scheme .*: true$', result, re.M),
              'APK needs one verified v2 or v3 signature')
        badge = subprocess.check_output([tools/'aapt2', 'dump', 'badging', apk], text=True, timeout=60)
        fields = dict(re.findall(r"(\w+)='([^']*)'", badge.splitlines()[0]))
        check(fields['name'] == (package if kind == 'application' else package + '.test'), 'APK package mismatch')
        if kind == 'application':
            if os.environ.get('BC1_EDITOR_DISTRIBUTION') == 'true':
                check('application-debuggable' not in badge.splitlines(),
                      'Editor distribution APK must not be debuggable')
            check((fields['versionName'], fields['versionCode']) == (version, str(code)), 'APK version mismatch')
            check("application-label:'BLACK ICE'" in badge.splitlines(), 'Application label mismatch')
            launcher = re.search(r"^launchable-activity: .* label='([^']+)'", badge, re.M)
            check(launcher and launcher.group(1) == 'BLACK ICE Candidate', 'Candidate launcher label mismatch')
            abis = re.search(r'^native-code: (.+)$', badge, re.M)
            check(abis and {'arm64-v8a', 'x86_64'} <= set(re.findall(r"'([^']+)'", abis.group(1))),
                  'Missing Android device or emulator ABI')
            subprocess.run([tools/'zipalign', '-c', '-P', '16', '4', apk], check=True, timeout=60)
            record['zip_alignment_16kb'] = 'PASS'
        record['files'][kind] = dict(sha256=digest, signer_sha256=signers[0],
                                     certificate=re.search(r'^Signer #1 certificate DN: (.+)$', result, re.M)[1])
    files = record['files']
    check(files['application']['signer_sha256'] == files['instrumentation']['signer_sha256'],
          'App and test APKs must have the same signer')
    return record

if __name__ == '__main__':
    tools, root, provenance, sha, output = sys.argv[1:]
    report = verify(Path(tools), Path(root), json.loads(Path(provenance).read_text()), sha)
    encoded = json.dumps(report, indent=2) + '\n'
    Path(output).write_text(encoded)
    print(encoded)
