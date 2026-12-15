#!/usr/bin/env python3
"""Verify folder APIs against the local server; clean up only this run's fixtures."""
import hashlib
import json
import uuid
from datetime import datetime,timezone
from pathlib import Path
from urllib.request import Request,urlopen
from urllib.error import HTTPError
ROOT=Path(__file__).resolve().parents[1]
BASE='http://127.0.0.1:8080/api'

def request(path,method='GET',body=None,headers=None,base=BASE):
    if isinstance(body,dict):body=json.dumps(body).encode();headers={'Content-Type':'application/json'}
    try:
        with urlopen(Request(base+path,data=body,method=method,headers=headers or {}),timeout=30) as response:
            raw=response.read();return response.status,json.loads(raw) if 'application/json' in response.headers.get('Content-Type','') else raw
    except HTTPError as error:
        return error.code,json.loads(error.read())

def documents():
    result=[]
    for offset in range(0,100000,100):
        status,page=request(f'/documents?limit=100&offset={offset}');assert status==200
        result.extend(page)
        if len(page)<100:return result
    raise AssertionError('Too many documents')

def main():
    before=documents();folders_before=request('/folders')[1]
    hashes={d['id']:hashlib.sha256(request(f"/documents/{d['id']}/file")[1]).hexdigest() for d in before}
    folder_ids=[];document_id=None;checks={}
    try:
        prefix='smoke-'+str(uuid.uuid4())[:8]
        status,root=request('/folders','POST',{'name':prefix});assert status==201;folder_ids.append(root['id'])
        status,child=request('/folders','POST',{'name':'第一章','parentId':root['id']});assert status==201;folder_ids.append(child['id'])
        assert request(f"/folders/{child['id']}",'PATCH',{'name':'重点整理'})[0]==200
        assert request(f"/folders/{root['id']}/move",'POST',{'parentId':child['id']})[0]==400
        assert request(f"/folders/{root['id']}",'DELETE')[0]==409
        checks['hierarchyRenameCycleAndNonemptyDelete']=True
        boundary='studyhub-'+uuid.uuid4().hex
        pdf=(ROOT/'evaluation/fixtures/java-notes.pdf').read_bytes()
        body=(f'--{boundary}\r\nContent-Disposition: form-data; name="folderId"\r\n\r\n{child["id"]}\r\n--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="folder-smoke.pdf"\r\nContent-Type: application/pdf\r\n\r\n').encode()+pdf+f'\r\n--{boundary}--\r\n'.encode()
        status,doc=request('/documents','POST',body,{'Content-Type':'multipart/form-data; boundary='+boundary});assert status==201
        document_id=doc['id'];assert doc['folderId']==child['id']
        assert request('/documents/folder','PATCH',{'documentIds':[document_id],'folderId':root['id']})[0]==204
        assert request(f'/documents/{document_id}')[1]['folderId']==root['id']
        assert request(f"/folders/{child['id']}/move",'POST',{'parentId':None})[0]==200
        assert request(f"/folders/{root['id']}",'DELETE')[0]==204
        assert request(f'/documents/{document_id}')[1]['folderId'] is None
        assert request(f'/documents/{document_id}/file')[1]==pdf
        checks['uploadMoveUnfileAndOriginalFile']=True
        status,proxy=request('/folders',base='http://127.0.0.1:5173/api');assert status==200 and any(f['id']==child['id'] for f in proxy)
        checks['viteFolderProxy']=True
    finally:
        if document_id:assert request(f'/documents/{document_id}','DELETE')[0]==204
        for folder_id in reversed(folder_ids):assert request(f'/folders/{folder_id}','DELETE')[0] in (204,404)
    assert documents()==before
    assert request('/folders')[1]==folders_before
    for doc in before:assert hashlib.sha256(request(f"/documents/{doc['id']}/file")[1]).hexdigest()==hashes[doc['id']]
    checks['existingDocumentsAndFoldersUnchanged']=True
    result={'checkedAt':datetime.now(timezone.utc).isoformat(),'existingDocumentCount':len(before),'checks':checks,'fixtureCleanup':True,'modelRequests':False}
    (ROOT/'evaluation/results/workspace-http-smoke.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
    print(json.dumps(result,ensure_ascii=False,indent=2))

if __name__=='__main__':main()
