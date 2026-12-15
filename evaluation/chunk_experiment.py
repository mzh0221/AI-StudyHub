#!/usr/bin/env python3
"""真实 bge-m3、离线精确余弦的切分对比；不是 pgvector 集成测试。"""
import json,urllib.request,math,time,statistics
from pathlib import Path
ROOT=Path(__file__).resolve().parent
cases=json.loads((ROOT/'dataset-v1.json').read_text())['questions']
old=json.loads((ROOT/'results/Day09-13-smoke.json').read_text());pages={}
for search in old['searches']:
 for h in search['hits']:pages[h['filename'],h['pageNumber']]=h['content']
def embed(texts):
 with urllib.request.urlopen(urllib.request.Request('http://127.0.0.1:11434/api/embed',data=json.dumps({'model':'bge-m3','input':texts,'truncate':False}).encode(),headers={'Content-Type':'application/json'}),timeout=180) as r:return json.load(r)['embeddings']
def cosine(a,b):return sum(x*y for x,y in zip(a,b))/(math.sqrt(sum(x*x for x in a))*math.sqrt(sum(x*x for x in b)))
queries=embed([q['query'] for q in cases]);results=[]
for size,overlap in [(600,100),(300,50)]:
 chunks=[]
 for (file,page),text in pages.items():
  for start in range(0,len(text),size-overlap):
   chunks.append({'filename':file,'pageNumber':page,'content':text[start:start+size]})
   if start+size>=len(text):break
 started=time.monotonic();vectors=embed([c['content'] for c in chunks]);elapsed=time.monotonic()-started;rows=[]
 for q,vector in zip(cases,queries):
  hits=sorted(zip(chunks,vectors),key=lambda x:cosine(vector,x[1]),reverse=True)[:5]
  ranks=[next((i+1 for i,(h,_) in enumerate(hits) if all(h[k]==r[k] for k in ['filename','pageNumber']) and r['evidence'] in h['content']),None) for r in q['relevant']]
  rows.append({'id':q['id'],'recallAt5':sum(r is not None for r in ranks)/len(ranks) if ranks else None,'reciprocalRank':1/min(r for r in ranks if r is not None) if any(r is not None for r in ranks) else 0 if ranks else None})
 results.append({'chunkSize':size,'overlap':overlap,'chunkCount':len(chunks),'embeddingSeconds':elapsed,'Recall@5':statistics.mean(r['recallAt5'] for r in rows if r['recallAt5'] is not None),'MRR':statistics.mean(r['reciprocalRank'] for r in rows if r['reciprocalRank'] is not None),'chunks':chunks,'results':rows})
 print(size,overlap,'chunks',len(chunks),flush=True)
(ROOT/'results/chunk-experiment.json').write_text(json.dumps({'model':'bge-m3','kind':'offline exact cosine over synthetic corpus; six short pages do not distinguish realistic chunk sizes','configs':results},ensure_ascii=False,indent=2)+'\n')
