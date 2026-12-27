import assert from 'node:assert/strict';
import worker from './Eclipse-Worker.js';
const env={ECLIPSE_SYNC_SECRET:'a1'.repeat(32)};
const path='https://test.invalid/eclipse/live/v1';
const first='ced46ac6-c182-4a35-80ac-226ec33ffbc1', second='22222222-2222-2222-2222-222222222222';
const headers={authorization:'Bearer teststubcredential',apikey:'sb_publishable_for_testing_only','Content-Type':'application/json'};
const wrap='02'.repeat(16);
let id=first,guest=false,fail=false,calls=0,redirect=0;
globalThis.fetch=async (url,options)=>{
  assert.equal(url,'https://api.nuvio.tv/auth/v1/user');
  assert.equal(options.redirect,'manual');
  assert.equal(options.headers.authorization,headers.authorization);
  assert.equal(options.body,undefined);
  calls++;
  if (redirect) return Response.redirect('https://other.invalid/',redirect);
  return Response.json({id,role:'authenticated',is_anonymous:guest},{status:fail?401:200});
};
async function request(body,config=env,h=headers){
  const r=await worker.fetch(new Request(path,body?{method:'POST',body:JSON.stringify(body),headers:h}:{}),config,{});
  assert.equal(r.headers.get('Cache-Control'),'no-store');
  return {status:r.status,value:await r.text()};
}
assert.equal((await request(null,{})).status,503);
assert.equal((await request(null)).value,'eclipse-source-v1');
assert.equal((await request({account:first,wrap},env,{})).status,401);
assert.equal((await request({account:first,wrap,unwrap:'x'})).status,400);
assert.equal((await request({account:first,wrap:'0'.repeat(1000)})).status,413);
assert.equal(calls,0);
const {value:unwrap}=await request({account:first,wrap});
assert.match(unwrap,/^[0-9a-f]{88}$/);
assert.notEqual(unwrap,(await request({account:first,wrap})).value);
assert.equal((await request({account:first,unwrap})).value,wrap);
for (redirect of [301,302,303,307,308]) {
  const before=calls;
  assert.equal((await request({account:first,wrap})).status,401);
  assert.equal((await request({account:first,unwrap})).status,401);
  assert.equal(calls,before+2);
}
redirect=0;
assert.equal((await request({account:first,unwrap:unwrap.slice(0,-1)+(unwrap.endsWith('0')?'1':'0')})).status,403);
assert.equal((await request({account:second,unwrap})).status,403);
id=second;
assert.equal((await request({account:second,unwrap})).status,403);
id=first;guest=true;
assert.equal((await request({account:first,unwrap})).status,403);
guest=false;fail=true;
assert.equal((await request({account:first,unwrap})).status,401);
console.log('Verified key round trip, isolation, tampering, anonymous/invalid sessions, size limits and no-store with mocked identity.');
