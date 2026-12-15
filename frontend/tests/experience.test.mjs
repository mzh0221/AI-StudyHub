import {test} from 'node:test'
import assert from 'node:assert/strict'
import {uploadProblem,visibleScopeIds} from '../src/upload-queue.mjs'
import {conversationMarkdown} from '../src/conversation-export.mjs'
test('upload validation is format-aware and gives actionable limits before sending data',()=>{
 assert.equal(uploadProblem({name:'lecture.PPTX',size:12}),'');assert.equal(uploadProblem({name:'笔记.MD',size:12}),'')
 assert.match(uploadProblem({name:'a.txt',size:10}),/PDF/)
 assert.match(uploadProblem({name:'a.docx',size:0}),/文件为空/)
 assert.match(uploadProblem({name:'a.pdf',size:10485761}),/10 MB/)
})
test('selecting filtered sources keeps previous selections and never exceeds 100',()=>{
 assert.deepEqual(visibleScopeIds([{id:'a'},{id:'b'}],['hidden','a']),['hidden','a','b'])
 assert.equal(visibleScopeIds(Array.from({length:110},(_,i)=>({id:String(i)})),[]).length,100)
})
test('conversation export retains every tool result and correct source location',()=>{
 const source={id:'S1',source:{filename:'课件.pptx',pageNumber:3,content:'原文第一行\n原文第二行'}}
 const text=conversationMarkdown({title:'复习',kind:'documents',messages:[{role:'user',text:'问题'},{role:'assistant',text:'回答 [S1]',toolResults:[{sources:[source],quiz:{questions:[{question:'问题一',options:['A','B'],answerIndex:1,explanation:'解释',citationId:'S1'}]}},{sources:[{...source,id:'S2',source:{...source.source,filename:'文稿.docx'}}]}]}]})
 for(const fragment of ['# 复习','## 你','问题','## StudyHub','回答 [S1]','问题一','答案：B','解释 [S1]','课件.pptx · 幻灯片 3','文稿.docx · 正文块 3','> 原文第二行'])assert.ok(text.includes(fragment),fragment)
})
