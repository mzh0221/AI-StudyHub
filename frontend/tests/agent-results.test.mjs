import {test} from 'node:test'
import assert from 'node:assert/strict'
import {collectAgentResults} from '../src/agent-results.mjs'
const citation=(id,file)=>({id,source:{chunkId:file,documentId:file,filename:file+'.pdf',pageNumber:1,content:file,score:.9}})
const search=source=>({tool:'searchDocuments',result:[source]})
const quiz=source=>({tool:'generateQuiz',result:{quiz:{questions:[{question:'Q',citationId:source.id,explanation:`explanation [${source.id}]`}]},citations:[source]}})

test('keeps both searches and their execution provenance',()=>{
 const a=citation('S1','first'),b=citation('S2','second')
 const result=collectAgentResults([search(a),search(b)])
 assert.deepEqual(result.sources,[a,b]);assert.equal(result.toolResults.length,2)
 assert.deepEqual(result.toolResults.map(x=>[x.executionIndex,x.sources[0]]),[[0,a],[1,b]])
})
test('quiz followed by search retains the quiz source and explanation',()=>{
 const a=citation('S1','quiz'),b=citation('S2','search')
 const result=collectAgentResults([quiz(a),search(b)])
 assert.deepEqual(result.sources,[a,b]);assert.equal(result.toolResults[0].quiz.questions[0].citationId,'S1')
 assert.equal(result.toolResults[0].quiz.questions[0].explanation,'explanation [S1]')
 assert.equal(result.toolResults[0].sources[0].source.filename,'quiz.pdf')
})
test('search followed by quiz retains both sources',()=>{
 const a=citation('S1','search'),b=citation('S2','quiz')
 const result=collectAgentResults([search(a),quiz(b)])
 assert.deepEqual(result.sources,[a,b]);assert.equal(result.toolResults[1].quiz.questions[0].citationId,'S2')
})
test('keeps multiple quiz results instead of replacing earlier questions',()=>{
 const result=collectAgentResults([quiz(citation('S1','first')),quiz(citation('S2','second'))])
 assert.deepEqual(result.toolResults.map(x=>x.quiz.questions[0].citationId),['S1','S2'])
})
test('the same chunk returned again keeps its distinct turn citation',()=>{
 const result=collectAgentResults([search(citation('S1','same')),search(citation('S2','same'))])
 assert.deepEqual(result.sources.map(x=>x.id),['S1','S2'])
})
test('conflicting IDs are rejected rather than silently pointing to the wrong document',()=>{
 assert.throws(()=>collectAgentResults([quiz(citation('S1','first')),search(citation('S1','second'))]),/来源编号冲突/)
})
