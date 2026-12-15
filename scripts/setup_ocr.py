#!/usr/bin/env python3
"""Download pinned, checksummed public Tesseract models; no user files leave this machine."""
import hashlib
import shutil
import subprocess
import urllib.request
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
COMMIT='87416418657359cb625c412a48b6e1d6d41c29bd'
MODELS={
    'chi_sim':'a5fcb6f0db1e1d6d8522f39db4e848f05984669172e584e8d76b6b3141e1f730',
    'eng':'7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2',
}
def main():
    executable=shutil.which('tesseract')
    if not executable:
        executable=next((p for p in ['/opt/homebrew/bin/tesseract','/usr/local/bin/tesseract'] if Path(p).is_file()),None)
    if not executable:raise SystemExit('请先安装 Tesseract：macOS 执行 brew install tesseract；Linux 安装系统 tesseract-ocr 软件包')
    directory=ROOT/'backend/data/ocr/tessdata';directory.mkdir(parents=True,exist_ok=True)
    for language,expected in MODELS.items():
        target=directory/(language+'.traineddata')
        if target.exists() and hashlib.sha256(target.read_bytes()).hexdigest()==expected:
            print(language+': verified');continue
        temporary=target.with_suffix('.download')
        try:
            url=f'https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/{COMMIT}/{language}.traineddata'
            with urllib.request.urlopen(url,timeout=90) as response:
                data=response.read(20*1024*1024+1)
            if hashlib.sha256(data).hexdigest()!=expected:raise RuntimeError('OCR模型校验失败：'+language)
            temporary.write_bytes(data);temporary.replace(target);print(language+': downloaded and verified')
        finally:temporary.unlink(missing_ok=True)
    subprocess.run([executable,'--list-langs','--tessdata-dir',str(directory)],check=True)
    print('OCR 就绪。请重启后端，再对失败的PDF点击“继续处理 / 重试”。')
if __name__=='__main__':main()
