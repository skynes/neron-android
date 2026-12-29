from pathlib import Path
from zipfile import ZipFile


root = Path(__file__).resolve().parents[1]
outputs = root / 'app/build/outputs/apk/community'
forbidden = (b'Lcom/varunjohn1990/iosdialogs4android/', b'Lcom/fragula/', b'Lcom/google/firebase/',
             b'Lcom/google/android/play/core/review/')

for apk in (outputs / 'debug/app-community-debug.apk',
            outputs / 'release/app-community-release-unsigned.apk'):
    with ZipFile(apk) as archive:
        if 'classes.dex' not in archive.namelist():
            raise SystemExit(f'{apk.name} has no classes.dex')
        for name in archive.namelist():
            if not name.endswith('.dex'):
                continue
            content = archive.read(name)
            for prefix in forbidden:
                if prefix in content:
                    raise SystemExit(f'Unexpected dependency in {apk.name}/{name}: {prefix.decode()}')
    print(f'{apk.name}: Community dependency check passed')
