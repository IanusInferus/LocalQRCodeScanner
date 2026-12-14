"""Check the packaged APK rather than only the source manifest (Python 3)."""
import argparse
import os
from pathlib import Path
import re
import subprocess

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('apk', type=Path)
parser.add_argument('--sdk', type=Path)
args = parser.parse_args()
sdk = args.sdk or os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
if not sdk:
    properties = Path('local.properties').read_text()
    sdk = re.search(r'^sdk.dir=(.+)$', properties, re.M).group(1).replace('\\:', ':').replace('\\\\', '\\')
tools = sorted((Path(sdk) / 'build-tools').glob('*/aapt2*'))
if not tools:
    raise SystemExit('No aapt2 found in SDK build-tools')
result = subprocess.run([str(tools[-1]), 'dump', 'permissions', str(args.apk)],
                        check=True, text=True, capture_output=True).stdout
permissions = set(re.findall(r"uses-permission(?:-sdk-\d+)?: name='([^']+)'", result))
if permissions != {'android.permission.CAMERA'}:
    raise SystemExit(f'Unexpected permissions: {sorted(permissions)}\n{result}')
print(f'{args.apk}: CAMERA only')
