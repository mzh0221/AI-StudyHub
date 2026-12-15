#!/usr/bin/env python3
"""Stop only the verified backend of this checkout. Uses lsof/ps on macOS/Linux."""
import argparse
import os
import shlex
import signal
import subprocess
import time
from pathlib import Path
from local_env import ROOT


def stop(port):
    result=subprocess.run(['lsof','-t',f'-iTCP:{port}','-sTCP:LISTEN'],capture_output=True,text=True)
    pids=sorted(set(result.stdout.split()))
    if not pids:print(f'端口 {port} 已空闲');return
    verified=[]
    for pid in pids:
        result=subprocess.run(['ps','-p',pid,'-o','command='],capture_output=True,text=True)
        if result.returncode:continue
        args=shlex.split(result.stdout)
        result=subprocess.run(['lsof','-a','-p',pid,'-d','cwd','-Fn'],capture_output=True,text=True)
        cwd=next((Path(line[1:]).resolve() for line in result.stdout.splitlines() if line.startswith('n')),None)
        main='com.itmzh.backend.BackendApplication' in args
        jar=False
        if '-jar' in args and args.index('-jar')+1<len(args) and cwd is not None:
            file=Path(args[args.index('-jar')+1]);file=file if file.is_absolute() else cwd/file
            jar=file.resolve().parent==(ROOT/'backend/target').resolve() and file.name.startswith('backend-')
        if cwd is None or (cwd!=ROOT and ROOT not in cwd.parents) or not (main or jar):
            raise SystemExit(f'端口 {port} 不属于已核对的本项目后端，未停止该进程')
        verified.append(int(pid))
    for pid in verified:
        try:os.kill(pid,signal.SIGTERM)
        except ProcessLookupError:pass
    for _ in range(60):
        result=subprocess.run(['lsof','-t',f'-iTCP:{port}','-sTCP:LISTEN'],capture_output=True,text=True)
        if not result.stdout.strip():print(f'已停止本项目后端，端口 {port} 已释放');return
        time.sleep(.25)
    raise SystemExit(f'后端仍在关闭，请稍后检查端口 {port}')


def main():
    parser=argparse.ArgumentParser();parser.add_argument('--port',type=int,default=8080);args=parser.parse_args()
    if not 1<=args.port<=65535:raise SystemExit('端口必须为1至65535')
    stop(args.port)


if __name__=='__main__':main()
