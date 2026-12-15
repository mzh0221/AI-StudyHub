"""读取本地配置到子进程环境；不打印配置值，不写回任何密钥。"""
import os
from pathlib import Path
import xml.etree.ElementTree as ET
ROOT=Path(__file__).resolve().parents[1]
def environment():
    env=os.environ.copy()
    path=ROOT/'.env'
    if path.exists():
        for line in path.read_text().splitlines():
            if line.strip() and not line.lstrip().startswith('#') and '=' in line:
                k,v=line.split('=',1);env.setdefault(k.strip(),v.strip().strip('\"').strip("'"))
    for filename in ('BackendApplication.local.run.xml','BackendApplication-local.run.xml'):
        path=ROOT/'.run'/filename
        if path.exists():
            for node in ET.parse(path).iter('env'):
                name=(node.get('name') or '').strip();value=node.get('value')
                if name and value and not env.get(name):env[name]=value
    return env
