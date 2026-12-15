#!/usr/bin/env python3
"""使用真实 API 和 pgvector 评测。只匹配标注文件、页码和原文，不用模型打分冒充标准答案。"""
import argparse,json,time,statistics,urllib.request
from pathlib import Path
ROOT=Path(__file__).resolve().parent
parser=argparse.ArgumentParser();parser.add_argument('--base-url',default='http://127.0.0.1:8080');parser.add_argument('--rerank',action='store_true');parser.add_argument('--output',default='baseline.json');args=parser.parse_args()
def request(path,body=None):
 headers={'Content-Type':'application/json'}
 data=None if body is None else json.dumps(body).encode()
 with urllib.request.urlopen(urllib.request.Request(args.base_url+path,data=data,headers=headers),timeout=300) as r:return json.load(r)
docs=request('/api/documents?limit=100');selected={}
for doc in reversed(docs):
 if doc['filename'] in ['java-notes.pdf','postgres-notes.pdf','astronomy-notes.pdf'] and doc['status']=='READY':selected[doc['filename']]=doc['id']
assert len(selected)==3,'先运行摄取冒烟测试，保留三份 READY 示例文档'
dataset=json.loads((ROOT/'dataset-v1.json').read_text());results=[]
for case in dataset['questions']:
 start=time.monotonic();response=request('/api/search/rerank' if args.rerank else '/api/search',{'query':case['query'],'topK':5,'documentIds':list(selected.values())});seconds=time.monotonic()-start
 ranks=[]
 for relevant in case['relevant']:
  ranks.append(next((i+1 for i,h in enumerate(response['hits']) if h['filename']==relevant['filename'] and h['pageNumber']==relevant['pageNumber'] and relevant['evidence'] in h['content']),None))
 recall=sum(r is not None for r in ranks)/len(ranks) if ranks else None
 mrr=1/min(r for r in ranks if r is not None) if any(r is not None for r in ranks) else 0 if ranks else None
 results.append({'id':case['id'],'query':case['query'],'recallAt5':recall,'reciprocalRank':mrr,'seconds':round(seconds,4),'hits':response['hits'],'rerankApplied':response.get('rerankApplied'),'warning':response.get('warning')})
 print(case['id'],'Recall@5=',recall,'MRR=',mrr,flush=True)
 path=ROOT/'results'/args.output
 report={'datasetVersion':dataset['version'],'kind':'synthetic six-fact retrieval benchmark; unanswerable excluded from recall and MRR','method':'DeepSeek LLM rerank of vector top20' if args.rerank else 'pgvector exact cosine top5','nAnswerable':24,'nUnanswerable':6,'Recall@5':statistics.mean(x['recallAt5'] for x in results if x['recallAt5'] is not None),'MRR':statistics.mean(x['reciprocalRank'] for x in results if x['reciprocalRank'] is not None),'meanSeconds':statistics.mean(x['seconds'] for x in results),'documentIds':selected,'results':results}
 path.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print('Saved',path,flush=True)
