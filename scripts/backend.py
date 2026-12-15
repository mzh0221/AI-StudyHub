#!/usr/bin/env python3
"""本地后端启动器：统一8080端口，读取被忽略的本机配置，不打印密钥。"""
import argparse
import os
import socket
from local_env import ROOT,environment


def ensure_port_available(port):
    try:
        with socket.create_connection(('127.0.0.1',port),timeout=1):
            raise SystemExit(f'端口 {port} 已被占用。请先停止 IDEA 中的旧后端，或运行 python3 scripts/stop_backend.py --port {port}')
    except OSError:
        pass


def main():
    parser=argparse.ArgumentParser();parser.add_argument('--port',type=int,default=8080);args=parser.parse_args()
    if not 1<=args.port<=65535:raise SystemExit('端口必须为1至65535')
    env=environment();env['SERVER_PORT']=str(args.port)
    env.setdefault('SERVER_ADDRESS','127.0.0.1')
    env.setdefault('STUDYHUB_UPLOAD_DIRECTORY',str(ROOT/'backend/data/uploads'))
    jar=next((ROOT/'backend/target').glob('backend-*.jar'),None)
    if not jar:raise SystemExit('请先在 backend 执行 ./mvnw package')
    for name in ['DEEPSEEK_API_KEY','POSTGRES_PASSWORD']:
        if not env.get(name):raise SystemExit(f'请在 .env 或 IDEA 本地运行配置中设置 {name}')
    ensure_port_available(args.port)
    os.chdir(ROOT/'backend')
    os.execvpe('java',['java','-jar',str(jar)],env)


if __name__=='__main__':main()
