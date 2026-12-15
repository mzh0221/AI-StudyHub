import {test} from 'node:test'
import assert from 'node:assert/strict'
import {uploadAccept,fileType,isOffice,hasTextPreview,locationLabel,locationCount} from '../src/document-format.mjs'
test('upload selection and file badges cover PDF and both Word/PowerPoint generations',()=>{
 for(const ext of ['pdf','doc','docx','ppt','pptx']){assert.ok(uploadAccept.split(',').includes('.'+ext));assert.equal(fileType('中文.'+ext),ext.toUpperCase())}
 assert.equal(isOffice('资料.DOCX'),true);assert.equal(isOffice('资料.PPT'),true);assert.equal(isOffice('资料.pdf'),false)
})
test('citation and count labels distinguish Word body blocks, slides and PDF pages',()=>{
 assert.equal(locationLabel('w.doc',3),'正文块 3');assert.equal(locationLabel('w.docx',3),'正文块 3')
 assert.equal(locationLabel('p.ppt',3),'幻灯片 3');assert.equal(locationLabel('p.pptx',3),'幻灯片 3')
 assert.equal(locationLabel('p.pdf',3),'第 3 页');assert.equal(locationCount('w.docx',3),'3 个正文块');assert.equal(locationCount('p.pptx',3),'3 张幻灯片');assert.equal(locationCount('p.pdf',3),'3 页');assert.equal(locationCount('p.pptx',0),'待解析')
})

test('Markdown is selectable and uses numbered text blocks rather than PDF pages',()=>{
 assert.ok(uploadAccept.split(',').includes('.md'));assert.equal(fileType('中文.MD'),'MD');assert.equal(hasTextPreview('中文.MD'),true)
 assert.equal(isOffice('中文.md'),false);assert.equal(locationLabel('中文.md',2),'正文块 2');assert.equal(locationCount('中文.md',3),'3 个正文块')
})
