import {test} from 'node:test'
import assert from 'node:assert/strict'
import {SESSION_KEY,restoreSessions,saveSessions} from '../src/sessions.mjs'
const session=(id)=>({id,title:'计算机网络',kind:'documents',documentIds:['pdf-id'],updatedAt:123,messages:[{id:'m',role:'assistant',text:'结论 [S1]',sources:[{id:'S1',source:{documentId:'pdf-id',filename:'notes.pdf',pageNumber:2,content:'原文'}}],toolResults:[{executionIndex:0,tool:'generateQuiz',sources:[],quiz:{questions:[]}}]}]})
const storage=()=>{let raw;return{getItem:k=>k===SESSION_KEY?raw:null,setItem:(k,v)=>{assert.equal(k,SESSION_KEY);raw=v}}}
test('reloading preserves independent scopes, answers, quizzes and source provenance',()=>{
 const store=storage(),a=session('a'),b={...session('b'),kind:'general',documentIds:[]}
 assert.equal(saveSessions(store,[a,b]),true);assert.deepEqual(restoreSessions(store),[a,b])
})
test('persistence bounds recent sessions and per-session messages',()=>{
 const store=storage(),many=Array.from({length:20},(_,i)=>({...session(String(i)),messages:Array.from({length:60},(_,n)=>({id:String(n),role:'user',text:'q'}))}))
 saveSessions(store,many);const restored=restoreSessions(store)
 assert.equal(restored.length,12);assert.equal(restored[0].messages.length,40);assert.equal(restored[0].messages[0].id,'20')
})
test('malformed storage is ignored and unavailable storage does not crash learning',()=>{
 for(const raw of ['{','{}','null','[null]','[{"id":"a","title":"bad","kind":"documents","documentIds":[],"messages":[{}]}]'])assert.deepEqual(restoreSessions({getItem:()=>raw}),[])
 const denied={getItem:()=>{throw Error('denied')},setItem:()=>{throw Error('quota')}}
 assert.deepEqual(restoreSessions(denied),[]);assert.equal(saveSessions(denied,[session('a')]),false)
})
