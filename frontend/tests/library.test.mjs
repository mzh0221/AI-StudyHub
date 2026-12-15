import {test} from 'node:test'
import assert from 'node:assert/strict'
import {folderRows,descendantIds,documentsInFolder,scopeKey,normalizeScope,scopeIsReady} from '../src/library.mjs'
const folders=[{id:'chapter',parentId:'course',name:'第二章'},{id:'other',parentId:null,name:'其他'},{id:'course',parentId:null,name:'课程'},{id:'section',parentId:'chapter',name:'小节'}]
const documents=[{id:'a',folderId:null,status:'READY'},{id:'b',folderId:'course',status:'READY'},{id:'c',folderId:'chapter',status:'FAILED'},{id:'d',folderId:'section',status:'READY'}]
test('nested folder rows retain ancestry and depth regardless of input order',()=>{
 const rows=folderRows(folders),section=rows.find(f=>f.id==='section')
 assert.equal(section.depth,2);assert.equal(section.path,'课程 / 第二章 / 小节')
 assert.ok(rows.findIndex(f=>f.id==='course')<rows.findIndex(f=>f.id==='chapter'))
 assert.deepEqual([...descendantIds(folders,'course')].sort(),['chapter','course','section'])
})
test('folder views separate direct contents, descendants, all files and unfiled files',()=>{
 const ids=(id,recursive)=>documentsInFolder(documents,folders,id,recursive).map(d=>d.id)
 assert.deepEqual(ids('course'),['b']);assert.deepEqual(ids('course',true),['b','c','d'])
 assert.deepEqual(ids('unfiled'),['a']);assert.deepEqual(ids('all'),['a','b','c','d'])
 assert.deepEqual(ids('missing'),[])
})
test('malformed trees terminate and show each folder only once',()=>{
 const bad=[{id:'a',parentId:'b',name:'A'},{id:'b',parentId:'a',name:'B'},{id:'c',parentId:'missing',name:'C'}]
 assert.equal(folderRows(bad).length,3);assert.deepEqual([...descendantIds(bad,'a')].sort(),['a','b'])
})
test('study scope includes only explicit READY documents and has a stable key',()=>{
 assert.deepEqual(normalizeScope(['d','c','missing','b','b'],documents),['b','d'])
 assert.equal(scopeKey(['d','b','d']),scopeKey(['b','d']))
 assert.equal(scopeIsReady({kind:'documents',documentIds:['b','d']},documents),true)
 for(const documentIds of [[],['missing'],['c'],['b','missing']])assert.equal(scopeIsReady({kind:'documents',documentIds},documents),false)
 assert.equal(scopeIsReady({kind:'general',documentIds:[]},documents),true)
})
test('moving a file changes its folder view without changing its study scope',()=>{
 const moved=documents.map(d=>d.id==='b'?{...d,folderId:'other'}:d)
 assert.deepEqual(documentsInFolder(moved,folders,'course'),[])
 assert.deepEqual(normalizeScope(['b','d'],moved),['b','d'])
})
