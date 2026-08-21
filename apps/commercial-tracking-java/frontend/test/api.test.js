import assert from 'node:assert/strict'

globalThis.window = { __COMMERCIAL_TRACKING_TOKEN__: 'test-token' }
const { request } = await import('../src/api.js')

let captured
globalThis.fetch = async (path, options) => {
  captured = { path, options }
  return new Response(JSON.stringify({ ok: true }), { status: 200 })
}
assert.deepEqual(await request('/api/test'), { ok: true })
assert.equal(captured.options.headers['X-Session-Token'], 'test-token')
assert.equal(captured.options.cache, 'no-store')

globalThis.fetch = async () => new Response(JSON.stringify({ message: 'Specific failure' }), { status: 400 })
await assert.rejects(request('/api/test'), /Specific failure/)

globalThis.fetch = async () => new Response('<html>failure</html>', { status: 500 })
await assert.rejects(request('/api/test'), /unreadable response/)

globalThis.fetch = async () => { throw new TypeError('fetch failed') }
await assert.rejects(request('/api/test'), /not responding/)

console.log('ApiTest: PASS')
