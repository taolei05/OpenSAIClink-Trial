"""Verify the release APK using Android Build Tools; Python standard library only."""
from pathlib import Path
import argparse
import datetime
import hashlib
import json
import os
import re
import shutil
import subprocess
import xml.etree.ElementTree as ET
import zipfile


ROOT = Path(__file__).resolve().parents[1]
REPO = ROOT.parent


def run(*command):
    return subprocess.run(command, cwd=REPO, check=True, capture_output=True,
                          text=True, encoding='utf-8').stdout


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def field(text, pattern):
    match = re.search(pattern, text, re.MULTILINE)
    require(match is not None, 'Missing APK field: ' + pattern)
    return match.group(1)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--certificate-sha256', required=True,
                        help='Expected signing certificate SHA-256 (not a private key)')
    parser.add_argument('--device-report', type=Path,
                        help='Optional device smoke report bound to this exact APK SHA-256')
    args = parser.parse_args()
    expected_cert = args.certificate_sha256.lower().replace(':', '')
    require(re.fullmatch(r'[0-9a-f]{64}', expected_cert), 'Invalid certificate SHA-256')
    sdk = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
    require(sdk, 'Set ANDROID_HOME to your Android SDK directory')
    build_tools = Path(sdk) / 'build-tools' / '36.0.0'
    suffix = '.exe' if os.name == 'nt' else ''
    java_home = os.environ.get('JAVA_HOME')
    java = str(Path(java_home) / 'bin' / ('java' + suffix)) if java_home else shutil.which('java')
    require(java, 'Set JAVA_HOME to JDK 17')
    aapt = str(build_tools / ('aapt' + suffix))
    source = ROOT / 'app/build/outputs/apk/release/app-release.apk'
    gradle = (ROOT / 'app/build.gradle').read_text(encoding='utf-8')
    version_code = int(field(gradle, r'versionCode\s+(\d+)'))
    version_name = field(gradle, r"versionName\s+'([^']+)'")
    min_sdk = int(field(gradle, r'minSdk\s+(\d+)'))
    target_sdk = int(field(gradle, r'targetSdk\s+(\d+)'))
    badging = run(aapt, 'dump', 'badging', str(source))
    require(field(badging, r"^package: name='([^']+)'") == 'org.opensaiclink.trial', 'Wrong package')
    require(field(badging, r"versionCode='([^']+)'") == str(version_code), 'Stale versionCode')
    require(field(badging, r"versionName='([^']+)'") == version_name, 'Stale versionName')
    require(field(badging, r"^sdkVersion:'([^']+)'") == str(min_sdk), 'Wrong minSdk')
    require(field(badging, r"^targetSdkVersion:'([^']+)'") == str(target_sdk), 'Wrong targetSdk')
    require('application-debuggable' not in badging, 'Release must not be debuggable')
    with zipfile.ZipFile(source) as archive:
        require(archive.testzip() is None, 'Corrupt APK archive')
        require(not any(n.startswith('lib/') for n in archive.namelist()), 'Unexpected native libraries')
        dex = b''.join(archive.read(n) for n in archive.namelist() if n.endswith('.dex'))
        for name in ['PatternActivity', 'DeviceTest', 'PhoneTest', 'E6Probe', 'RotationOverlay']:
            require(('Lorg/opensaiclink/trial/' + name + ';').encode() not in dex,
                    'Test entrypoint included: ' + name)
    manifest = run(aapt, 'dump', 'xmltree', str(source), 'AndroidManifest.xml')
    require('RemoteTouchService' in manifest, 'Accessibility service missing')
    signature = run(java, '-jar', str(build_tools / 'lib/apksigner.jar'),
                    'verify', '--verbose', '--print-certs', str(source))
    certificates = re.findall(r'certificate SHA-256 digest: ([0-9a-f]+)', signature)
    require(certificates == [expected_cert], 'Unexpected signing certificate')
    run(str(build_tools / ('zipalign' + suffix)), '-c', '4', str(source))
    baseline = run(aapt, 'dump', 'permissions', str(REPO / 'dist/OpenSAICLink-E6-0.6.0.apk'))
    permissions = run(aapt, 'dump', 'permissions', str(source))
    permission_pattern = r"^uses-permission(?:-sdk-\d+)?: name='([^']+)'"
    old_permissions=set(re.findall(permission_pattern, baseline, re.MULTILINE))
    new_permissions=set(re.findall(permission_pattern, permissions, re.MULTILINE))
    require(new_permissions == old_permissions | {'android.permission.RECORD_AUDIO','moe.shizuku.manager.permission.API_V23'}, 'Unexpected permissions changed')
    lint_path = ROOT / 'app/build/reports/lint-results-release.xml'
    lint = ET.parse(lint_path).getroot()
    errors = [issue.attrib for issue in lint.findall('issue') if issue.get('severity') in ('Error', 'Fatal')]
    require(not errors, 'Lint errors: ' + str(errors))
    core, changed_core = {}, {}
    for name in ['WlFrame', 'WlPacketWriter', 'WelinkSession', 'AnnexB', 'VideoQueue',
                 'TouchInput', 'TouchFrames', 'DisplayGeometry', 'DisplayRenderer', 'AoaTransport']:
        relative = 'src/main/java/org/opensaiclink/trial/' + name + '.java'
        previous = subprocess.run(['git', 'show', 'v0.6.0-e6:' + relative], cwd=REPO,
                                  check=True, capture_output=True).stdout
        current = (ROOT / 'app' / relative).read_bytes()
        if(current != previous):
            require(name in {'VideoQueue', 'AoaTransport'}, 'Unexpected E6 core change: ' + name)
            changed_core[name] = hashlib.sha256(current).hexdigest()
        else:
            core[name] = hashlib.sha256(current).hexdigest()
    out = ROOT / 'dist'
    out.mkdir(exist_ok=True)
    checks = json.loads((out / 'offline-checks.json').read_text(encoding='utf-8-sig'))
    require(len(checks['checks']) == 14 and all(c.startswith('PASS ') for c in checks['checks'])
            and 'USB audio' in checks['checks'][4] and 'audio log' in checks['checks'][5] and 'display lease' in checks['checks'][6] and 'forced rotation' in checks['checks'][7] and 'bounded stream' in checks['checks'][8] and 'projection direction' in checks['checks'][9] and 'window commands' in checks['checks'][10] and 'no-portrait-loop' in checks['checks'][11] and 'missing-callback/unbind/reconnect' in checks['checks'][12] and 'native pointer stream/latency/recovery' in checks['checks'][13],
            'Offline checks missing or failed')
    target = out / ('OpenSAICLink-' + version_name + '.apk')
    shutil.copy2(source, target)
    digest = hashlib.sha256(target.read_bytes()).hexdigest()
    device_smoke = None
    if args.device_report:
        device_smoke = json.loads(args.device_report.read_text(encoding='utf-8'))
        require(device_smoke.get('passed') is True, 'Device smoke checks did not pass')
        require(device_smoke.get('apkSha256') == digest, 'Device report belongs to a different APK')
        require(device_smoke.get('versionCode') == version_code and device_smoke.get('versionName') == version_name,
                'Device report version mismatch')
    report = {
        'builtAt': datetime.datetime.now(datetime.timezone.utc).isoformat(),
        'apk': target.name, 'package': 'org.opensaiclink.trial',
        'versionCode': version_code, 'versionName': version_name,
        'bytes': target.stat().st_size, 'sha256': digest, 'certificateSha256': expected_cert,
        'canReplaceE6SigningAndIdentity': expected_cert == 'a077a13c97e65dc45a4841f2686175acd218c70297899febdfe161c98599afa6',
        'debuggable': False, 'permissionsUnchanged': False,
        'permissionsAdded': sorted(new_permissions - old_permissions), 'minSdk': min_sdk, 'targetSdk': target_sdk,
        'nativeLibraries': 0, 'testEntrypointsIncluded': False, 'zipAligned': True,
        'lintErrors': 0, 'lintWarnings': sum(i.get('severity') == 'Warning' for i in lint.findall('issue')),
        'offlineChecks': checks['checks'], 'verbatimE6Core': core,
        'usbAudioModifiedCore': changed_core, 'usbAudioDefaultEnabled': False,
        'audioCaptureDeviceTested': False, 'android10ProjectionTested': False, 'android11DeviceTested': False,
        'deviceSmoke': device_smoke,
        'rotationDeviceTested': False, 'thirdPartyLandscapeFullscreenTested': False,
        'touchRecoveryDeviceTested': False, 'directTouchDefaultEnabled': False, 'directTouchDeviceTested': False,
        'carValidation': version_name + ' pending direct-touch/input-latency/fps-comparison/touch-recovery/direction-lock/fullscreen, Android 10/11 projection/touch and MY20_8 hardware audio acceptance'
    }
    (out / 'build-info.json').write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    (out / 'signature-verification.txt').write_text(signature, encoding='utf-8')
    shutil.copy2(lint_path.with_suffix('.txt'), out / 'lint-results-release.txt')
    (out / (target.name + '.sha256')).write_text(digest + '  ' + target.name + '\n', encoding='utf-8')
    print(json.dumps({k: report[k] for k in ['apk', 'bytes', 'sha256', 'lintErrors', 'lintWarnings']}, indent=2))


if __name__ == '__main__':
    main()
