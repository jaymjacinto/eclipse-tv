// One isolated test Worker. Never forward a request to the network.
import assert from 'node:assert/strict'
import { createInterface } from 'node:readline'
import worker from '../../../worker/Eclipse-Worker.js'
const env = { ECLIPSE_SYNC_SECRET: 'a1'.repeat(32) }
const id = '11111111-2222-3333-4444-555555555555'
globalThis.fetch = async (url, options) => {
  assert.equal(url, 'https://api.nuvio.tv/auth/v1/user')
  assert.equal(options.headers.authorization, 'Bearer synthetic-test-session')
  assert.equal(options.redirect, 'manual')
  return Response.json({ id, role: 'authenticated', is_anonymous: false })
}
for await (const line of createInterface({ input: process.stdin })) {
  const { url, method, headers, body } = JSON.parse(line)
  const response = await worker.fetch(new Request(url, { method, headers, body }), env, {})
  assert.equal(response.headers.get('Cache-Control'), 'no-store')
  process.stdout.write(JSON.stringify({ status: response.status, value: await response.text() }) + '\n')
}
