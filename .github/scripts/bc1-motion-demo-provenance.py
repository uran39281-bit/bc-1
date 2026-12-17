#!/usr/bin/env python3
"""Record and verify the exact separately installable Motion Demo APK pair."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
OUTPUT = ROOT / 'motion-demo-artifacts'
APP_PACKAGE = 'com.blackice.bc1.motiondemo.simple'
APP_LABEL = 'BLACK ICE Title Demo'
FILES = {
    'application': ('BC-1/app/build/outputs/apk/debug/app-debug.apk', 'BLACK-ICE-Title-Demo-Highlight.apk'),
    'instrumentation': ('BC-1/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk', 'BLACK-ICE-Title-Demo-Highlight-Tests.apk'),
}


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def command(args):
    return subprocess.check_output([str(item) for item in args], text=True, stderr=subprocess.STDOUT)


def build_tools():
    sdk = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
    require(sdk, 'Android SDK location is required for signature and package verification')
    root = Path(sdk) / 'build-tools'
    preferred = root / '35.0.0'
    choices = [preferred] + sorted(root.glob('*'), reverse=True)
    for candidate in choices:
        if (candidate / 'aapt2').is_file() and (candidate / 'apksigner').is_file():
            return candidate
    raise RuntimeError('aapt2 and apksigner are required')


def inspect_apk(path, expected_package, tools):
    require(path.is_file(), f'Missing APK: {path.name}')
    with ZipFile(path) as archive:
        require(archive.testzip() is None, f'Archive CRC failure: {path.name}')
        names = archive.namelist()
        require('AndroidManifest.xml' in names and 'classes.dex' in names, 'APK must contain Android code and a manifest')
        abis = sorted({name.split('/')[1] for name in names if name.startswith('lib/') and name.endswith('.so')})
    signature = command([tools / 'apksigner', 'verify', '--verbose', '--print-certs', path])
    certificate = re.search(r'Signer #1 certificate SHA-256 digest: ([0-9a-fA-F]+)', signature)
    require(certificate is not None, 'Signing certificate was not reported')
    badging = command([tools / 'aapt2', 'dump', 'badging', path])
    package = re.search(r"^package: name='([^']+)' versionCode='([^']*)' versionName='([^']*)'", badging, re.MULTILINE)
    require(package is not None and package.group(1) == expected_package, f'Expected isolated package {expected_package}')
    manifest = command([tools / 'aapt2', 'dump', 'xmltree', '--file', 'AndroidManifest.xml', path])
    require('android:sharedUserId' not in manifest, 'Demo must not share an Android user ID')
    label = re.search(r"^application-label:'([^']*)'", badging, re.MULTILINE)
    if expected_package == APP_PACKAGE:
        require(certificate.group(1).lower() == '05d9eb3c57e3ba83ac8d98e54fb4493a659655c85d21022eae33a5785941dac8', 'Title Demo must preserve the installed Simple Demo signing certificate')
        require(package.group(2) == '61' and package.group(3) == '1.5.14-motion-demo.4', 'Expected Title Demo version 61 / 1.5.14-motion-demo.4')
        require(label is not None and label.group(1) == APP_LABEL, 'Launcher label must clearly identify the demo')
        require('arm64-v8a' in abis and 'x86_64' in abis, 'Phone and emulator native libraries must be packaged')
        require('TitleDemoActivity' in manifest, 'The native title demo screen must be present')
        require("uses-permission: name='android.permission.INTERNET'" not in badging, 'Motion editing must stay offline')
    return {
        'file': path.name,
        'sha256': hashlib.sha256(path.read_bytes()).hexdigest(),
        'size_bytes': path.stat().st_size,
        'package': package.group(1),
        'version_code': int(package.group(2) or '0'),
        'version_name': package.group(3),
        'label': label.group(1) if label else '',
        'abis': abis,
        'signing_certificate_sha256': certificate.group(1).lower(),
    }


def qualification():
    results = list((ROOT / 'BC-1/app/build/test-results/testDebugUnitTest').glob('TEST-*.xml'))
    require(results, 'No JVM test results were produced')
    counts = {key: 0 for key in ('tests', 'failures', 'errors', 'skipped')}
    for path in results:
        suite = ET.parse(path).getroot()
        for key in counts:
            counts[key] += int(suite.attrib.get(key, 0))
    lint_path = ROOT / 'BC-1/app/build/reports/lint-results-debug.xml'
    require(lint_path.is_file(), 'No lint report was produced')
    lint = ET.parse(lint_path).getroot()
    counts['lint_errors'] = sum(issue.attrib.get('severity') in ('Error', 'Fatal') for issue in lint.findall('issue'))
    counts['lint_warnings'] = sum(issue.attrib.get('severity') == 'Warning' for issue in lint.findall('issue'))
    require(counts['tests'] > 0, 'At least one JVM test must run')
    require(counts['failures'] == counts['errors'] == counts['skipped'] == counts['lint_errors'] == 0, f'Build checks failed: {counts}')
    return counts


def record():
    tools = build_tools()
    checks = qualification()
    OUTPUT.mkdir(parents=True, exist_ok=True)
    apks = {}
    for kind, (source, name) in FILES.items():
        destination = OUTPUT / name
        shutil.copyfile(ROOT / source, destination)
        package = APP_PACKAGE if kind == 'application' else APP_PACKAGE + '.test'
        apks[kind] = inspect_apk(destination, package, tools)
    require(apks['application']['signing_certificate_sha256'] == apks['instrumentation']['signing_certificate_sha256'], 'Application and test APK signatures differ')
    source_commit = os.environ.get('GITHUB_SHA') or command(['git', '-C', ROOT, 'rev-parse', 'HEAD']).strip()
    run_url = ''
    if os.environ.get('GITHUB_RUN_ID'):
        run_url = 'https://github.com/' + os.environ['GITHUB_REPOSITORY'] + '/actions/runs/' + os.environ['GITHUB_RUN_ID']
    result = {
        'schema_version': 1,
        'variant': 'BLACK ICE Title Demo',
        'source_commit': source_commit,
        'source_branch': os.environ.get('GITHUB_REF_NAME', ''),
        'run_url': run_url,
        'gradle_flags': ['bc1MotionDemo', 'bc1Lite'],
        'qualification': checks,
        'files': apks,
    }
    (OUTPUT / 'apk-provenance.json').write_text(json.dumps(result, indent=2) + '\n')
    lines = [info['sha256'] + '  ' + info['file'] for info in apks.values()]
    (OUTPUT / 'SHA256SUMS.txt').write_text('\n'.join(lines) + '\n')
    print(json.dumps({'source_commit': source_commit, 'package': APP_PACKAGE, 'qualification': checks, 'files': apks}, indent=2))


def verify():
    result = json.loads((OUTPUT / 'apk-provenance.json').read_text())
    require(result.get('schema_version') == 1, 'Unsupported provenance schema')
    if os.environ.get('GITHUB_SHA'):
        require(result['source_commit'] == os.environ['GITHUB_SHA'], 'Artifacts do not belong to this source commit')
    tools = build_tools()
    for kind, (_, name) in FILES.items():
        package = APP_PACKAGE if kind == 'application' else APP_PACKAGE + '.test'
        actual = inspect_apk(OUTPUT / name, package, tools)
        require(actual == result['files'][kind], f'Artifact changed after the build: {name}')
    print('Verified the exact signed Motion Demo APK and instrumentation pair for ' + result['source_commit'])


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('mode', choices=('record', 'verify'))
    arguments = parser.parse_args()
    record() if arguments.mode == 'record' else verify()

