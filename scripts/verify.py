#!/usr/bin/env python3
import subprocess,shutil,sys
from pathlib import Path
from local_env import ROOT,environment


def verification_environment():
    env=environment().copy()
    env.setdefault('DEEPSEEK_API_KEY','test-only-placeholder')
    return env


def main():
    mvn=shutil.which('mvn')
    if not mvn:
        cached=list((Path.home()/'.m2/wrapper/dists').glob('apache-maven-*/**/bin/mvn'))
        mvn=str(cached[-1]) if cached else str(ROOT/'backend/mvnw')
    env=verification_environment()
    args=[mvn,'-B']
    if '--integration' in sys.argv:args+=['-Dstudyhub.integration=true']
    subprocess.run([sys.executable,'-m','unittest','discover','-s','scripts/tests'],cwd=ROOT,check=True)
    subprocess.run(args+['verify'],cwd=ROOT/'backend',env=env,check=True)
    subprocess.run(['npm','test'],cwd=ROOT/'frontend',check=True)
    subprocess.run(['npm','run','build'],cwd=ROOT/'frontend',check=True)


if __name__=='__main__':
    main()
