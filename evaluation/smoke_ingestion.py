#!/usr/bin/env python3
"""真实 HTTP + Ollama + PostgreSQL 冒烟验收。只使用仓库中的自生成 PDF，不调用聊天模型。"""
import argparse
import json
import time
import urllib.error
import urllib.request
import uuid
from datetime import datetime, timezone
from pathlib import Path


def request(base, path, payload=None, raw=None, content_type=None, expected=200):
    headers = {}
    data = raw
    if payload is not None:
        data = json.dumps(payload, ensure_ascii=False).encode()
        headers['Content-Type'] = 'application/json'
    elif content_type:
        headers['Content-Type'] = content_type
    req = urllib.request.Request(base + path, data=data, headers=headers)
    try:
        response = urllib.request.urlopen(req, timeout=400)
    except urllib.error.HTTPError as error:
        response = error
    with response:
        body = response.read()
        assert response.status == expected, f'{path}: HTTP {response.status}: {body[:500]!r}'
        return json.loads(body) if body else None


def upload(base, name, data, mime='application/pdf', expected=201):
    boundary = 'studyhub-' + uuid.uuid4().hex
    body = (f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="{name}"\r\n'
            f'Content-Type: {mime}\r\n\r\n').encode() + data + f'\r\n--{boundary}--\r\n'.encode()
    return request(base, '/api/documents', raw=body,
                   content_type='multipart/form-data; boundary=' + boundary, expected=expected)


def main():
    root = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser()
    parser.add_argument('--base-url', default='http://127.0.0.1:8080')
    parser.add_argument('--output', type=Path, default=root / 'results/Day09-13-smoke.json')
    args = parser.parse_args()
    base = args.base_url.rstrip('/')
    report = {'ranAt': datetime.now(timezone.utc).isoformat(), 'baseUrl': base,
              'kind': 'synthetic-fixture smoke test, not a retrieval benchmark', 'documents': [], 'searches': []}
    request(base, '/actuator/health')
    for name in ['java-notes.pdf', 'postgres-notes.pdf', 'astronomy-notes.pdf']:
        start = time.monotonic()
        doc = upload(base, name, (root / 'fixtures' / name).read_bytes())
        doc_id = doc['id']
        parsed = request(base, f'/api/documents/{doc_id}/process', payload={})
        assert parsed['status'] == 'PARSED' and parsed['pageCount'] == 3
        chunks = request(base, f'/api/documents/{doc_id}/chunks')
        assert {c['pageNumber'] for c in chunks} == {1, 3}
        assert all(c['documentId'] == doc_id and c['content'].strip() for c in chunks)
        embedded = request(base, f'/api/documents/{doc_id}/embeddings', payload={})
        assert embedded['status'] == 'READY' and embedded['dimensions'] == 1024
        assert all(c['embedded'] for c in request(base, f'/api/documents/{doc_id}/chunks'))
        report['documents'].append({'id': doc_id, 'filename': name, 'pageCount': parsed['pageCount'],
                                    'chunkCount': len(chunks), 'pagesWithText': sorted({c['pageNumber'] for c in chunks}),
                                    'model': embedded['model'], 'dimensions': embedded['dimensions'],
                                    'elapsedSeconds': round(time.monotonic() - start, 3)})
        print(f'{name}: uploaded, parsed, embedded ({len(chunks)} chunks)', flush=True)
    ids = [d['id'] for d in report['documents']]
    queries = [
        ('Spring 中通过构造方法注入依赖是什么？', 'java-notes.pdf', 'constructors'),
        ('PostgreSQL 如何支持向量相似度检索？', 'postgres-notes.pdf', 'similarity'),
        ('月球围绕哪颗行星运行？', 'astronomy-notes.pdf', 'orbits Earth')]
    for query, filename, evidence in queries:
        start = time.monotonic()
        result = request(base, '/api/search', payload={'query': query, 'topK': 3, 'documentIds': ids})
        hits = result['hits']
        relevant = any(h['filename'] == filename and evidence in h['content'] for h in hits)
        assert relevant, f'No expected evidence in Top-3 for {query}'
        assert all(h['documentId'] in ids for h in hits)
        assert all(hits[i]['score'] >= hits[i+1]['score'] for i in range(len(hits)-1))
        report['searches'].append({'query': query, 'expectedFile': filename,
                                  'expectedEvidenceInTop3': relevant, 'hits': hits,
                                  'elapsedSeconds': round(time.monotonic() - start, 3)})
        print(f'Search passed: {query}', flush=True)
    scoped = request(base, '/api/search', payload={'query': '学习资料', 'documentIds': [ids[0]], 'topK': 5})
    assert scoped['hits'] and all(h['documentId'] == ids[0] for h in scoped['hits'])
    assert request(base, '/api/search', payload={'query': '学习资料', 'documentIds': []})['hits'] == []
    upload(base, 'fake.pdf', b'not a PDF', expected=415)
    upload(base, 'large.pdf', b'%PDF-' + bytes(10 * 1024 * 1024), expected=413)
    request(base, '/api/search', payload={'query': 'q', 'topK': 21}, expected=400)
    report['boundaryChecks'] = {'documentFilter': True, 'emptyFilterReturnsNoHits': True,
                                'fakePdfRejected415': True, 'oversizeRejected413': True, 'invalidTopKRejected400': True}
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
    print('Smoke test passed. Report:', args.output, flush=True)


if __name__ == '__main__':
    main()
