import {test} from 'node:test'
import assert from 'node:assert/strict'
import {consumeSSE} from '../src/sse.mjs'
test('handles Chinese UTF-8 split into individual bytes, named events and multiple data lines',async()=>{
 const bytes=new TextEncoder().encode('event: sources\r\ndata: [{"id":"S1"}]\r\n\r\nevent: token\ndata: 中文\n\nevent: token\ndata: 第一行\ndata: 第二行\n\nevent: done\ndata: {"refused":false}\n\n')
 const response=new Response(new ReadableStream({start(c){for(const byte of bytes)c.enqueue(new Uint8Array([byte]));c.close()}}))
 const events=[];await consumeSSE(response,(event,data)=>events.push([event,data]));assert.deepEqual(events,[['sources',[{id:'S1'}]],['token','中文'],['token','第一行\n第二行'],['done',{refused:false}]])
})
test('rejects non-success responses with user-facing message',async()=>{await assert.rejects(()=>consumeSSE(new Response('{"message":"服务暂时不可用"}',{status:503}),()=>{}),/服务暂时不可用/)} )

test('preserves tokens that look like JSON',async()=>{const events=[];await consumeSSE(new Response('event: token\ndata: {"code":1}\n\n'),(event,data)=>events.push(data));assert.deepEqual(events,['{"code":1}'])})
