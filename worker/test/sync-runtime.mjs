import worker from './Eclipse-Worker.js';

export default {
  async test() {
    const account = '11111111-2222-3333-4444-555555555555';
    const url = 'https://test.invalid/eclipse/live/v1';
    const env = {ECLIPSE_SYNC_SECRET:'a1'.repeat(32)};
    async function request(body, status = 200, token = 'synthetic-test-session') {
      const headers = {authorization:'Bearer ' + token, apikey:'sb_publishable_for_testing_only',
                       'Content-Type':'application/json'};
      const req = new Request(url,body ? {method:'POST', body:JSON.stringify({account,...body}), headers} : {});
      const result = await worker.fetch(req,env,{});
      if (result.status !== status) throw Error(req.method + ' expected ' + status + ', got ' + result.status);
      if (result.headers.get('Cache-Control') !== 'no-store') throw Error('Unexpected cache policy');
      return result.text();
    }
    if (await request() !== 'eclipse-source-v1') throw Error('Unexpected probe');
    const wrap = '02'.repeat(16);
    const unwrap = await request({wrap});
    if ((await request({unwrap})) !== wrap) throw Error('Round trip failed');
    await request({wrap},401,'synthetic-redirect');
    await request({unwrap},401,'synthetic-redirect');
    await request({wrap},401,'synthetic-invalid');
    await request({unwrap,account:'22222222-2222-2222-2222-222222222222'},403);
  }
};
