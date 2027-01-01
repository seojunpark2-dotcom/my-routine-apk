import test from 'node:test'
import assert from 'node:assert/strict'
import oauth from '../api/oauth.mjs'

const origin = 'https://myrtn.vercel.app'
const headers = { origin, 'content-type': 'application/json' }
const body = { code: '4/abc+xyz_123', verifier: 'a'.repeat(41) + '_-' }

function setup(t, secret = 'mock-secret') {
  const previous = process.env
  process.env = { GOOGLE_CLIENT_SECRET: secret }
  t.after(() => { process.env = previous })
  const calls = []
  const responses = []
  t.mock.method(globalThis, 'fetch', async (url, init) => {
    calls.push(new Request(url, init))
    const result = responses.shift()
    if (result instanceof Error) throw result
    return result
  })
  async function post(overrides = {}) {
    const res = {
      headers: {},
      setHeader(name, value) { this.headers[name.toLowerCase()] = value },
      status(status) { this.statusCode = status; return this },
      json(data) { this.data = data }
    }
    await oauth({ method: 'POST', headers, body, ...overrides }, res)
    assert.equal(res.headers['cache-control'], 'no-store')
    return res
  }
  return { calls, responses, post }
}

test('PKCE exchange sends a fixed callback and only returns the access token', async t => {
  const { calls, responses, post } = setup(t)
  responses.push(Response.json({ access_token: 'test-token', refresh_token: 'private', id_token: 'private' }))
  const res = await post({ headers: { origin, 'content-type': 'application/json; charset=UTF-8' } })
  assert.equal(res.statusCode, 200)
  assert.deepEqual(res.data, { access_token: 'test-token' })
  assert.equal(calls.length, 1)
  const [req] = calls
  assert.equal(req.method, 'POST')
  assert.equal(req.url, 'https://oauth2.googleapis.com/token')
  assert.equal(req.redirect, 'error')
  assert.match(req.headers.get('content-type'), /^application\/x-www-form-urlencoded/)
  assert.deepEqual(Object.fromEntries(await req.formData()), {
    client_id: '578828384430-si4hgansfkupmmgfhgvlj4scmnfkm7ko.apps.googleusercontent.com',
    client_secret: 'mock-secret', redirect_uri: 'https://myrtn.vercel.app/',
    grant_type: 'authorization_code', code: body.code, code_verifier: body.verifier
  })
})

test('origin, media type and PKCE input are checked before contacting Google', async t => {
  const { calls, post } = setup(t)
  const get = await post({ method: 'GET' })
  assert.equal(get.statusCode, 405)
  assert.equal(get.headers.allow, 'POST')
  for (const value of [undefined, 'null', origin + '.invalid', origin + '/']) {
    assert.equal((await post({ headers: { ...headers, origin: value } })).statusCode, 403)
  }
  for (const value of [undefined, 'text/plain', 'application/jsonp', 'application/json; x=1']) {
    assert.equal((await post({ headers: { origin, 'content-type': value } })).statusCode, 415)
  }
  for (const input of [null, '{', [], {}, { ...body, code: 1 }, { ...body, code: '' },
    { ...body, code: 'abc\nx' }, { ...body, code: 'a'.repeat(3000) }, { ...body, verifier: ['a'.repeat(43)] },
    { ...body, verifier: 'a'.repeat(42) }, { ...body, verifier: 'a'.repeat(44) },
    { ...body, verifier: 'a'.repeat(42) + '=' }, { ...body, redirect_uri: 'https://example.org' }]) {
    assert.equal((await post({ body: input })).statusCode, 400)
  }
  assert.equal(calls.length, 0)
})

test('a missing server secret blocks the exchange', async t => {
  const { calls, post } = setup(t, '')
  assert.equal((await post()).statusCode, 503)
  assert.equal(calls.length, 0)
})

test('provider errors and malformed responses do not leak details', async t => {
  const { responses, post } = setup(t)
  responses.push(Response.json({ error_description: 'private' }, { status: 400 }),
    new Response('private', { status: 500 }), new Error('private'), new Response('private'),
    Response.json({ access_token: ['private'] }), Response.json({ access_token: ' ' }))
  for (const status of [400, 502, 502, 502, 502, 502]) {
    const res = await post()
    assert.equal(res.statusCode, status)
    assert.deepEqual(Object.keys(res.data), ['error'])
    assert.doesNotMatch(res.data.error, /private|mock-secret|abc/)
  }
})
