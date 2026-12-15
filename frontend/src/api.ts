import {consumeSSE} from './sse.mjs'
export class ApiError extends Error{status:number;constructor(message:string,status:number){super(message);this.name='ApiError';this.status=status}}
export async function api<T=any>(path:string,options:RequestInit={}):Promise<T>{
 const requestHeaders=new Headers(options.headers);if(!(options.body instanceof FormData))requestHeaders.set('Content-Type','application/json');
 const response=await fetch('/api'+path,{...options,headers:requestHeaders})
 if(!response.ok){const error=await response.json().catch(()=>({}));throw new ApiError(error.message||`请求失败 (${response.status})`,response.status)}
 return response.status===204?undefined as T:response.json()
}
export async function stream(path:string,body:unknown,onEvent:(event:string,data:any)=>void,signal:AbortSignal){
 const response=await fetch('/api'+path,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body),signal})
 await consumeSSE(response,onEvent)
}
