import {readFile} from 'node:fs/promises'
import {resolve,dirname,extname} from 'node:path'
import {pathToFileURL} from 'node:url'
import {parse,compileScript} from '@vue/compiler-sfc'
import ts from 'typescript'
const cache=new Map()
// Compile the production SFCs for Node DOM tests, including their real templates.
export async function loadComponent(file){
 async function moduleURL(path){
  if(cache.has(path))return cache.get(path)
  let source=await readFile(path,'utf8')
  if(path.endsWith('.vue'))source=compileScript(parse(source).descriptor,{id:path,inlineTemplate:true}).content
  source=ts.transpileModule(source,{compilerOptions:{target:ts.ScriptTarget.ES2022,module:ts.ModuleKind.ESNext}}).outputText
  const imports=[...source.matchAll(/\bfrom\s*(['"])([^'"]+)\1/g)]
  for(const match of imports){
   const name=match[2];let url
   if(name.startsWith('.')){
    let target=resolve(dirname(path),name);if(!extname(target))target+='.ts'
    url=/\.(vue|ts)$/.test(target)?await moduleURL(target):pathToFileURL(target).href
   }else url=import.meta.resolve(name)
   source=source.replace(match[0],`from ${JSON.stringify(url)}`)
  }
  const url='data:text/javascript;base64,'+Buffer.from(source).toString('base64');cache.set(path,url);return url
 }
 return (await import(await moduleURL(file))).default
}
