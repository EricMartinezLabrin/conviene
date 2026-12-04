import {test} from 'node:test';
import assert from 'node:assert/strict';
import {makeApi} from './api.ts';
import {recentDayFilters} from './analytics.ts';

test('trend includes today UTC, including exactly at midnight, and preserves cohort filters',()=>{
 for(const now of ['2026-12-04T00:00:00Z','2026-12-04T23:59:59Z']) {
  const rows=recentDayFilters({platform:'DIDI',regionId:'mx-tampico'},new Date(now));
  assert.equal(rows.length,7);
  assert.equal(new Date(rows[0].from).toISOString(),'2026-11-28T00:00:00.000Z');
  assert.equal(new Date(rows[6].from).toISOString(),'2026-12-04T00:00:00.000Z');
  assert.equal(new Date(rows[6].until).toISOString(),'2026-12-05T00:00:00.000Z');
  rows.forEach((row,i)=>{assert.equal(row.until-row.from,86400000);if(i)assert.equal(rows[i-1].until,row.from)});
  assert.equal((rows[0] as Record<string,unknown>).platform,'DIDI');
  assert.equal((rows[0] as Record<string,unknown>).regionId,'mx-tampico');
 }
});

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
