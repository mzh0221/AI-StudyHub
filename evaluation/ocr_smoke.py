#!/usr/bin/env python3
"""Real PDF→local OCR→chunks→Ollama→pgvector smoke test in a disposable database.
User PDFs and recognized text are never written into tracked evaluation results.
"""
import argparse,hashlib,json,subprocess,sys,tempfile,time,urllib.request,urllib.error,uuid
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'scripts'))
from local_env import environment

def main():
    parser=argparse.ArgumentParser();parser.add_argument('--pdf',type=Path,required=True);parser.add_argument('--port',type=int,default=18081)
    args=parser.parse_args();source=args.pdf.resolve();original=hashlib.sha256(source.read_bytes()).hexdigest()
    name='studyhub_ocr_'+uuid.uuid4().hex[:12];base=f'http://127.0.0.1:{args.port}'
    report={'kind':'local OCR functional smoke test, not recognition accuracy evaluation','modelRequests':{'chat':0},'checks':{}}
    process=None;created=False
    def sql(statement):
        subprocess.run(['docker','compose','exec','-T','db','psql','-U','studyhub','-d','postgres','-v','ON_ERROR_STOP=1','-c',statement],cwd=ROOT,check=True,stdout=subprocess.DEVNULL)
    def request(path,payload=None,raw=None,content_type=None,method=None,expected=200):
        headers={};data=raw
        if payload is not None:data=json.dumps(payload,ensure_ascii=False).encode();headers['Content-Type']='application/json'
        if content_type:headers['Content-Type']=content_type
        try:r=urllib.request.urlopen(urllib.request.Request(base+path,data=data,headers=headers,method=method),timeout=420)
        except urllib.error.HTTPError as e:r=e
        with r:
            body=r.read()
            if r.status!=expected:raise RuntimeError(f'{path}: HTTP {r.status} '+body[:250].decode(errors='replace'))
            return json.loads(body) if body else None
    try:
        sql('CREATE DATABASE '+name);created=True
        with tempfile.TemporaryDirectory(prefix='studyhub-ocr-smoke-') as temporary:
            folder=Path(temporary);env=environment()
            env.update(DATABASE_URL='jdbc:postgresql://127.0.0.1:5432/'+name,POSTGRES_USER='studyhub',SERVER_PORT=str(args.port),SERVER_ADDRESS='127.0.0.1',
                STUDYHUB_UPLOAD_DIRECTORY=str(folder/'uploads'),OCR_TESSDATA_DIRECTORY=str(ROOT/'backend/data/ocr/tessdata'),
                DEEPSEEK_API_KEY='test-only-placeholder')
            jar=next((ROOT/'backend/target').glob('backend-*.jar'))
            with open(folder/'backend.log','wb') as log:
                process=subprocess.Popen(['java','-jar',str(jar)],cwd=ROOT/'backend',env=env,stdout=log,stderr=log)
            for _ in range(100):
                try:request('/api/health');break
                except OSError:time.sleep(.3)
            else:raise RuntimeError('Temporary backend failed to start')
            boundary='studyhub-'+uuid.uuid4().hex
            raw=(f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="ocr-smoke.pdf"\r\nContent-Type: application/pdf\r\n\r\n').encode()+source.read_bytes()+f'\r\n--{boundary}--\r\n'.encode()
            doc=request('/api/documents',raw=raw,content_type='multipart/form-data; boundary='+boundary,expected=201);id=doc['id']
            print('Uploaded PDF; recognizing images locally…',flush=True)
            started=time.monotonic();parsed=request(f'/api/documents/{id}/process',{});report['ocrAndChunkSeconds']=round(time.monotonic()-started,3)
            assert parsed['status']=='PARSED'
            chunks=[]
            for offset in range(0,5000,100):
                batch=request(f'/api/documents/{id}/chunks?limit=100&offset={offset}');chunks+=batch
                if len(batch)<100:break
            pages=sorted({c['pageNumber'] for c in chunks});assert chunks and all(c['content'].strip() for c in chunks)
            report.update(pageCount=parsed['pageCount'],pagesWithText=pages,chunkCount=len(chunks),pageChunkCharactersWithOverlap={str(p):sum(len(c['content']) for c in chunks if c['pageNumber']==p) for p in pages})
            print('Recognized pages:',len(pages),'chunks:',len(chunks),flush=True)
            # Keep content local and ignored; only aggregate evidence enters the report.
            private=ROOT/'backend/data/ocr/validation';private.mkdir(parents=True,exist_ok=True)
            (private/'latest-chunks.json').write_text(json.dumps(chunks,ensure_ascii=False,indent=2)+'\n')
            started=time.monotonic();embedded=request(f'/api/documents/{id}/embeddings',{});report['embeddingSeconds']=round(time.monotonic()-started,3)
            assert embedded['status']=='READY' and embedded['dimensions']==1024
            report['embedding']={'status':embedded['status'],'dimensions':embedded['dimensions'],'chunkCount':embedded['chunkCount']}
            result=request('/api/search',{'query':'CDMA 通信的码片序列','documentIds':[id],'topK':5})
            assert result['hits'] and all(hit['documentId']==id for hit in result['hits'])
            report['search']={'query':'CDMA 通信的码片序列','pageNumbers':[h['pageNumber'] for h in result['hits']],'scores':[h['score'] for h in result['hits']]}
            report['checks'].update(allPagesHaveText=pages==list(range(1,parsed['pageCount']+1)),chineseRecognized=any('\u4e00'<=ch<='\u9fff' for c in chunks for ch in c['content']),searchFindsPage1=any(h['pageNumber']==1 for h in result['hits']))
            request(f'/api/documents/{id}',method='DELETE',expected=204);report['checks']['delete']=True
            print('Vectorized and retrieved evidence; temporary document deleted.',flush=True)
    finally:
        if process is not None:
            process.terminate()
            try:process.wait(timeout=15)
            except subprocess.TimeoutExpired:process.kill();process.wait()
        if created:sql('DROP DATABASE '+name)
        report['checks']['originalUnchanged']=hashlib.sha256(source.read_bytes()).hexdigest()==original
        (ROOT/'evaluation/results/ocr-smoke.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    assert all(report['checks'].values()),report['checks']
    print('OCR smoke passed.',flush=True)
if __name__=='__main__':main()
