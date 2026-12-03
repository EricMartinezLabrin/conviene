import {test} from 'node:test';
import assert from 'node:assert/strict';
import {makeApi} from './api.ts';

test('rejects insecure and credential-bearing API endpoints',()=>{
 for(const base of ['http://api.example.com','https://user:pass@example.com','https://example.com?secret=1']) assert.throws(()=>makeApi(base,async()=>'token'));
});
test('requires a fresh session and never sends unauthenticated requests',async()=>{
 const api=makeApi('https://example.com',async()=>null);
 await assert.rejects(()=>api('/v1/admin/market/health'),/Inicia sesión/);
});
test('sends bearer token, bounded route and typed body without exposing secrets in URL',async()=>{
 const original=globalThis.fetch;
 try {
  globalThis.fetch=async(input,init)=>{
   assert.equal(input,'https://example.com/v1/admin/market/policy');
   assert.equal((init?.headers as Record<string,string>).Authorization,'Bearer current-token');
   assert.equal(init?.redirect,'error'); assert.equal(init?.body,JSON.stringify({rawDays:30}));
   return new Response('{"rawDays":30}',{status:200});
  };
  const api=makeApi('https://example.com',async()=>'current-token');
  assert.deepEqual(await api('/v1/admin/market/policy','PUT',{rawDays:30}),{rawDays:30});
  await assert.rejects(()=>api('/v1/../secrets'),/Ruta inválida/);
 } finally {globalThis.fetch=original}
});
test('server authorization cannot be bypassed by a visible button',async()=>{
 const original=globalThis.fetch;
 try {globalThis.fetch=async()=>new Response('{}',{status:403});await assert.rejects(()=>makeApi('https://example.com',async()=>'viewer')('/v1/admin/market/policy','PUT',{}),/no tiene permiso/)}
 finally {globalThis.fetch=original}
});
