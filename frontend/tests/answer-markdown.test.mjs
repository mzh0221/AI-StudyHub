import {test,after} from 'node:test'
import assert from 'node:assert/strict'
import {JSDOM} from 'jsdom'
const {window}=new JSDOM('<!doctype html><html><body></body></html>')
for(const key of ['window','document','Element','HTMLElement','Node','Document','ShadowRoot'])globalThis[key]=key==='window'?window:window[key]
const {answerHtml}=await import('../src/answer-markdown.mjs')
after(()=>window.close())
function render(text,ids=[]){const root=window.document.createElement('div');root.innerHTML=answerHtml(text,ids);return root}
test('answers support readable headings, lists, code and clickable verified citations',()=>{
 const root=render('# 结论\n\n**关键点** [S1]\n\n- 第一条\n- 第二条\n\n`[S1]` [S99]',['S1'])
 assert.equal(root.querySelector('h1').textContent,'结论');assert.equal(root.querySelector('strong').textContent,'关键点')
 assert.equal(root.querySelectorAll('li').length,2);assert.equal(root.querySelectorAll('button').length,1)
 assert.equal(root.querySelector('button').getAttribute('data-citation-id'),'S1')
 assert.equal(root.querySelector('code').textContent,'[S1]');assert.ok(root.textContent.includes('[S99]'))
})
test('model HTML, scripts, trackers and dangerous links never execute as markup',()=>{
 const root=render('<script>alert(1)</script>\n<img src="https://bad.test/pixel" onerror="alert(1)">\n[危险](javascript:alert(1))\n![跟踪](https://bad.test/image)\n[网站](https://example.com)')
 assert.equal(!!root.querySelector('script,img,iframe,style'),false)
 assert.equal(root.querySelectorAll('[onclick],[onerror]').length,0)
 for(const link of root.querySelectorAll('a')){assert.ok(!link.href.startsWith('javascript:'));assert.equal(link.rel,'noopener noreferrer');assert.equal(link.target,'_blank')}
})
test('citations inside code or links are not turned into nested interactive controls',()=>{
 const root=render('[网站 [S1]](https://example.com)\n\n```\n[S1]\n```',['S1'])
 assert.equal(!!root.querySelector('a button,pre button'),false)
})
