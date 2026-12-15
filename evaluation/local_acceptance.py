#!/usr/bin/env python3
"""本地端到端验收。会调用真实聊天模型；只上传自生成资料，结束删除临时文档。"""
import argparse,json,time,uuid,urllib.request,urllib.error
from pathlib import Path
ROOT=Path(__file__).resolve().parent
parser=argparse.ArgumentParser();parser.add_argument('--base-url',default='http://127.0.0.1:8080');parser.add_argument('--output',default='local-acceptance.json');parser.add_argument('--agents',type=int,default=10);parser.add_argument('--rag',type=int,default=15);args=parser.parse_args()
base=args.base_url;report={'kind':'synthetic local acceptance, not a general quality benchmark','documents':[],'rag':[],'agents':[],'checks':{}}
created=[]
def request(path,payload=None,method=None,raw=None,content_type=None,expected=200):
    headers={};data=raw
    if payload is not None:data=json.dumps(payload,ensure_ascii=False).encode();headers['Content-Type']='application/json'
    if content_type:headers['Content-Type']=content_type
    req=urllib.request.Request(base+path,data=data,headers=headers,method=method)
    started=time.monotonic()
    try:r=urllib.request.urlopen(req,timeout=300)
    except urllib.error.HTTPError as e:r=e
    body=r.read();assert r.status==expected,f'{path}: HTTP {r.status}: {body[:300]!r}'
    return (json.loads(body) if body and 'json' in r.headers.get('Content-Type','') else body),round(time.monotonic()-started,3)
def upload(name):
    boundary='studyhub-'+uuid.uuid4().hex
    raw=(f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="{name}"\r\nContent-Type: application/pdf\r\n\r\n').encode()+(ROOT/'fixtures'/name).read_bytes()+f'\r\n--{boundary}--\r\n'.encode()
    doc,_=request('/api/documents',raw=raw,content_type='multipart/form-data; boundary='+boundary,expected=201)
    created.append(doc['id']);request(f"/api/documents/{doc['id']}/process",{});request(f"/api/documents/{doc['id']}/embeddings",{})
    report['documents'].append(doc);print('READY:',name,flush=True);return doc['id']
queries=[('依赖注入是什么？','java-notes.pdf'),('构造方法注入有什么作用？','java-notes.pdf'),('Spring 容器如何管理对象？','java-notes.pdf'),('Java 里如何通过构造方法获得依赖？','java-notes.pdf'),('解释 dependency injection。','java-notes.pdf'),('pgvector 有什么用途？','postgres-notes.pdf'),('PostgreSQL 怎样进行相似度检索？','postgres-notes.pdf'),('向量扩展叫什么？','postgres-notes.pdf'),('余弦距离如何用于搜索？','postgres-notes.pdf'),('数据库怎样存储向量？','postgres-notes.pdf'),('月球绕哪颗行星运行？','astronomy-notes.pdf'),('太阳系中的地球是什么？','astronomy-notes.pdf'),('月球和地球有什么关系？','astronomy-notes.pdf'),('Earth 和 Moon 的轨道关系是什么？','astronomy-notes.pdf'),('太阳在太阳系里是什么？','astronomy-notes.pdf')]
try:
    ids={name:upload(name) for name in ['java-notes.pdf','postgres-notes.pdf','astronomy-notes.pdf']}
    for q,name in queries[:args.rag]:
        answer,seconds=request('/api/rag',{'message':q,'documentIds':[ids[name]]})
        assert all(c['source']['documentId']==ids[name] for c in answer['citations'])
        report['rag'].append({'query':q,'expectedFile':name,'seconds':seconds,**answer});print('RAG:',q,'refused=',answer['refused'],flush=True)
    refusal,_=request('/api/rag',{'message':'告诉我今天的股票价格','documentIds':[]});assert refusal['refused'];report['checks']['emptyScopeRefuses']=True
    for i in range(args.agents):
        expected='searchDocuments' if i%2==0 else 'generateQuiz'
        question=('请搜索资料解释依赖注入，必须调用资料搜索工具。' if i%2==0 else '请调用练习题生成工具，按依赖注入资料给我出题。')
        try:
            result,seconds=request('/api/agent',{'conversationId':str(uuid.uuid4()),'message':question,'documentIds':[ids['java-notes.pdf']]})
            passed=any(ex['tool']==expected for ex in result['executions'])
            if result.get('runId'):
                history,_=request('/api/agent/runs/'+result['runId'])
                assert history['status']=='COMPLETED' and history['executions']==result['executions']
            report['agents'].append({'case':i+1,'expectedTool':expected,'passed':passed,'seconds':seconds,**result});print('AGENT:',i+1,passed,flush=True)
        except Exception as e:report['agents'].append({'case':i+1,'expectedTool':expected,'passed':False,'error':str(e)});print('AGENT FAILED:',i+1,str(e)[:180],flush=True)
    sse,seconds=request('/api/rag/stream',{'message':'解释依赖注入并引用资料','documentIds':[ids['java-notes.pdf']]})
    text=sse.decode();assert all('event:'+name in text or 'event: '+name in text for name in ['sources','token','done']);report['checks']['ragSSE']=True;report['sse']={'seconds':seconds,'body':text}
finally:
    for id in created:
        try:
            request('/api/documents/'+id,method='DELETE',expected=204)
            request('/api/documents/'+id,expected=404)
            hits,_=request('/api/search',{'query':'学习资料','documentIds':[id]});assert hits['hits']==[]
        except Exception as e:report['checks']['deletionError']=str(e)
    report['checks']['deletedTemporaryDocuments']='deletionError' not in report['checks']
    path=ROOT/'results'/args.output;path.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n');print('Report:',path,flush=True)
