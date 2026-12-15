import {test} from 'node:test'
import assert from 'node:assert/strict'
import {api,stream} from '../src/api.ts'

test('JSON requests need no access credential',async()=>{
 const original=globalThis.fetch
 try {
  globalThis.fetch=async(url,options)=>{
   assert.equal(url,'/api/documents')
   const headers=new Headers(options.headers)
   assert.equal(headers.has('Authorization'),false)
   assert.equal(headers.get('Content-Type'),'application/json')
   return new Response('[]',{headers:{'Content-Type':'application/json'}})
  }
  assert.deepEqual(await api('/documents'),[])
 }finally{globalThis.fetch=original}
})
test('file uploads use browser multipart headers without credentials',async()=>{
 const original=globalThis.fetch
 try {
  const form=new FormData();form.append('file',new Blob(['pdf']),'test.pdf')
  globalThis.fetch=async(url,options)=>{
   const headers=new Headers(options.headers)
   assert.equal(headers.has('Authorization'),false);assert.equal(headers.has('Content-Type'),false)
   assert.equal(options.body,form);return new Response('{"id":"document"}')
  }
  assert.deepEqual(await api('/documents',{method:'POST',body:form}),{id:'document'})
 }finally{globalThis.fetch=original}
})
test('SSE POST requests work without credentials',async()=>{
 const original=globalThis.fetch
 try {
  globalThis.fetch=async(url,options)=>{
   assert.equal(new Headers(options.headers).has('Authorization'),false)
   return new Response('event: token\ndata: hello\n\n')
  }
  const events=[];await stream('/rag/stream',{message:'question'},(event,data)=>events.push([event,data]),new AbortController().signal)
  assert.deepEqual(events,[['token','hello']])
 }finally{globalThis.fetch=original}
})
