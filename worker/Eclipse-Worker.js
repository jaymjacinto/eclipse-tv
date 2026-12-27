// Eclipse TMDB metadata service. Configure TMDB_API_KEY as a Cloudflare Secret.
const routes = [
  new RegExp("^movie/[0-9]{1,10}(?:/(?:alternative_titles|credits|external_ids|images|recommendations|release_dates|videos))?$"),
  new RegExp("^tv/[0-9]{1,10}(?:/(?:aggregate_credits|alternative_titles|content_ratings|credits|external_ids|images|recommendations|season/[0-9]{1,4}|videos))?$"),
  new RegExp("^person/[0-9]{1,10}(?:/combined_credits)?$"),
  new RegExp("^(?:company|collection|network|list)/[0-9]{1,12}$"),
  new RegExp("^find/(?:tt|nm)?[0-9]{1,12}$"),
  new RegExp("^genre/(?:tv|movie)/list$"),
  new RegExp("^discover/(?:movie|tv)$"),
  new RegExp("^search/(?:keyword|company|collection|multi)$"),
  new RegExp("^configuration$"),
];
const fields = new Set(('language include_image_language page external_source query include_adult year first_air_date_year first_air_date.gte first_air_date.lte primary_release_date.gte primary_release_date.lte sort_by vote_average.gte vote_average.lte vote_count.gte watch_region with_companies with_genres with_keywords with_networks with_origin_country with_original_language with_status with_watch_monetization_types with_watch_providers without_companies without_genres without_keywords without_watch_providers').split(' '));
const buckets = new Map();
function allow(id, max) {
  const minute = Math.floor(Date.now()/60000);
  if (buckets.size > 5000) buckets.clear();
  let b = buckets.get(id);
  if (!b || b.minute !== minute) buckets.set(id, b = { minute, count: 0 });
  return ++b.count <= max;
}
const message = (text, status = 200) => new Response(text, {status, headers: {
  'Content-Type':'text/plain; charset=utf-8','Cache-Control':'no-store','X-Content-Type-Options':'nosniff'
}});
// Eclipse source-key recovery. No database, token cache, or provider addresses.
const unhex = s => Uint8Array.from(s.match(/../g), pair=>parseInt(pair,16));
const hex = bytes => Array.from(bytes,b=>b.toString(16).padStart(2,'0')).join('');
async function sourceKey(request,env,input) {
  if(input.protocol!=='https:' || input.search) return message('Invalid request',400);
  const secret=env.ECLIPSE_SYNC_SECRET;
  if(typeof secret!=='string'|| !/^[0-9a-f]{64}$/i.test(secret))return message('Unavailable',503);
  if(request.method==='GET')return message('eclipse-source-v1');
  if(request.method!=='POST')return message('POST only',405);
  if(!allow('source/'+(request.headers.get('CF-Connecting-IP')||'local'),45))return message('Retry later',429);
  const authorization=request.headers.get('Authorization')||'';
  const apikey=request.headers.get('apikey')||'';
  if(!/^Bearer [a-zA-Z0-9._-]{10,8192}$/.test(authorization) ||
     !/^sb_publishable_[A-Za-z0-9_-]{12,180}$/.test(apikey))return message('Sign in',401);
  if(request.headers.get('Content-Type')?.split(';')[0]!=='application/json' ||
     !request.body || Number(request.headers.get('Content-Length'))>512)return message('Invalid request',400);
  let data;
  try {
    const reader=request.body.getReader();
    const buf=new Uint8Array(512);
    let n=0;
    for(;;){
      const {done,value}=await reader.read();
      if(done)break;
      if(n+value.length>512){await reader.cancel();return message('Too large',413);}
      buf.set(value,n);
      n+=value.length;
    }
    data=JSON.parse(new TextDecoder().decode(buf.subarray(0,n)));
  } catch {return message('Invalid request',400);}
  if(!data || typeof data.account!=='string' || !/^[0-9a-f-]{36}$/i.test(data.account)
    || Object.keys(data).length!==2)return message('Invalid request',400);
  const wrap=Object.hasOwn(data,'wrap');
  const value=wrap?data.wrap:data.unwrap;
  if(typeof value!=='string' || !(wrap?/^[0-9a-f]{32}$/:/^[0-9a-f]{88}$/).test(value))
    return message('Invalid request',400);
  try {
    const result=await fetch('https://api.nuvio.tv/auth/v1/user',{
      headers:{authorization,apikey,'Cache-Control':'no-store'},redirect:'manual',signal:AbortSignal.timeout(5000)
    });
    if(!result.ok)return message('Sign in',401);
    const user=await result.json();
    if(user.id!==data.account || user.is_anonymous || user.role!=='authenticated')
      return message('Forbidden',403);
    const key=await crypto.subtle.importKey('raw',unhex(secret),'AES-GCM',false,['encrypt','decrypt']);
    const bytes=unhex(value);
    const iv=wrap?crypto.getRandomValues(new Uint8Array(12)):bytes.slice(0,12);
    const additionalData=new TextEncoder().encode('eclipse-live-v1/'+user.id);
    const params={name:'AES-GCM',iv,additionalData,tagLength:128};
    if(wrap){
      const sealed=await crypto.subtle.encrypt(params,key,bytes);
      return message(hex(iv)+hex(new Uint8Array(sealed)));
    }
    const plain=await crypto.subtle.decrypt(params,key,bytes.subarray(12));
    return message(hex(new Uint8Array(plain)));
  } catch { return message('Recovery unavailable',403); }
}

export default {
 async fetch(request, env, ctx) {
  const input = new URL(request.url);
  if(input.pathname==='/eclipse/live/v1')return sourceKey(request,env,input);
  if (input.protocol !== 'https:' || request.method !== 'GET') return message('HTTPS GET only',405);
  const health = input.pathname === '/' || input.pathname === '/health';
  if (!health && !input.pathname.startsWith('/3/')) return message('Unknown route',404);
  const path = health ? 'configuration' : input.pathname.slice(3);
  if (!routes.some(r=>r.test(path))) return message('Unknown route',404);
  if (input.search.length > 1600 || (health && input.search)) return message('Invalid query',400);
  const target = new URL('https://api.themoviedb.org/3/' + path);
  for (const [k,v] of input.searchParams) {
    if (!fields.has(k) || target.searchParams.has(k) || v.length > 320 ||
        (k === 'page' && !/^(?:[1-9][0-9]?|[1-4][0-9][0-9]|500)$/.test(v))) return message('Invalid query',400);
    target.searchParams.set(k,v);
  }
  if (path === 'search/multi' && (!target.searchParams.get('query')?.trim() ||
      target.searchParams.get('include_adult') !== 'false' ||
      [...target.searchParams.keys()].some(k => !['query','include_adult'].includes(k)))) {
    return message('Invalid title search',400);
  }
  const key = (env.TMDB_API_KEY || '').trim().replace(/^Bearer[ ]+/i,'');
  if (!key) return message('Add the TMDB_API_KEY secret and deploy.',503);
  const ip = request.headers.get('CF-Connecting-IP') || 'local';
  if (!allow(ip,180) || !allow('overall',900) ||
      (env.LIMITER && !(await env.LIMITER.limit({key: ip})).success)) return message('Try again later',429);
  target.searchParams.sort();
  const cacheable = !health && !path.startsWith('search/');
  const cache = globalThis.caches?.default;
  const cacheKey = input.origin + target.pathname + target.search;
  try {
    if (cache && cacheable) {
      const hit = await cache.match(cacheKey);
      if (hit) return hit;
    }
    const headers = new Headers();
    headers.set('Accept','application/json');
    if (/^[0-9a-f]{32}$/i.test(key)) target.searchParams.set('api_key',key);
    else if (/^[A-Za-z0-9_-]+[.][A-Za-z0-9_-]+[.][A-Za-z0-9_-]+$/.test(key)) headers.set('Authorization','Bearer ' + key);
    else return message('Check the TMDB_API_KEY secret format.',503);
    const upstream = await fetch(target,{headers,redirect:'manual',signal:AbortSignal.timeout(9500)});
    if (upstream.status === 401 || upstream.status === 403) return message('TMDB rejected the credential.',502);
    if (!upstream.ok) return message('Metadata unavailable',[404,429].includes(upstream.status)?upstream.status:502);
    const data = await upstream.text();
    if (data.includes(key)) return message('Unexpected response',502);
    const parsed = JSON.parse(data);
    if (health) return parsed?.images?.secure_base_url ? message('Eclipse connected to TMDB') : message('Unexpected response',502);
    const output = new Response(data, {headers:{'Content-Type':'application/json; charset=utf-8',
      'X-Content-Type-Options':'nosniff','Cache-Control':cacheable?'public, max-age=900':'no-store'}});
    if (cacheable && cache) ctx.waitUntil(cache.put(cacheKey,output.clone()).catch(()=>{}));
    return output;
  } catch { return message('TMDB unavailable. Retry later.',502); }
 }
};
