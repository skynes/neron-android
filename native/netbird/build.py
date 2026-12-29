"""Build the standalone worker with NetBird's transport/v3 dialer and patched STUN."""

import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import zipfile


ROOT = Path(__file__).resolve().parent
STUN = 'github.com/pion/stun/v3'
CLIENT_SHA256 = '1b0a004ec25a084856956e1d9f3320e93bda69bfaf1fe8af842e16ceecb5b2d6'


def prepare(directory):
    for source in [ROOT / 'go.mod', ROOT / 'go.sum', *ROOT.glob('*.go')]:
        shutil.copyfile(source, directory / source.name)
    download = subprocess.run(['go', 'mod', 'download', '-json', STUN], cwd=directory, stdout=subprocess.PIPE)
    if download.returncode:
        raise SystemExit(download.stdout.decode() or 'Cannot download STUN')
    info = json.loads(download.stdout)
    if info['Version'] != 'v3.1.7' or f"{STUN} v3.1.7 {info['Sum']}" not in (ROOT / 'go.sum').read_text().splitlines():
        raise SystemExit('Review the STUN compatibility patch before upgrading')
    with zipfile.ZipFile(info['Zip']) as archive:
        archive.extractall(directory / 'deps')
    relative = f"./deps/{STUN}@{info['Version']}"
    source = directory / relative / 'client.go'
    client = source.read_bytes()
    if hashlib.sha256(client).hexdigest() != CLIENT_SHA256:
        raise SystemExit('Unexpected STUN client source')
    source.write_bytes(client.replace(b'github.com/pion/transport/v4', b'github.com/pion/transport/v3'))
    subprocess.run(['go', 'mod', 'edit', f'-replace={STUN}={relative}'], cwd=directory, check=True)


def main():
    if not sys.argv[1:]:
        raise SystemExit('Usage: python build.py <go or gomobile command> [arguments...]')
    with tempfile.TemporaryDirectory(prefix='neron-netbird-') as temporary:
        directory = Path(temporary)
        prepare(directory)
        return subprocess.run(sys.argv[1:], cwd=directory).returncode


if __name__ == '__main__':
    sys.exit(main())
