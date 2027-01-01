import test from 'node:test'
import assert from 'node:assert/strict'
import { drive } from '../public/drive.mjs'

const file = { id: 'routine-id_1', etag: '"v1"' }
const updated = { ...file, etag: '"v2"' }
const data = {
  schema: 1, items: [], checks: [],
  todos: [{ id: 'a', title: '산책', date: '2027-01-01', extra: 'preserve' }],
  syncReceipts: [`${crypto.randomUUID()}:${crypto.randomUUID()}`],
  extra: { otherDevice: true }
}
const next = { schema: 1, items: [], checks: ['todo:a'], todos: data.todos }
const expected = { ...data, ...next }
const snapshot = { ...file, data }

function connection(t, ...responses) {
  const requests = []
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    requests.push(new Request(url, options))
    const result = responses.shift()
    if (result instanceof Error) throw result
    return result instanceof Response ? result : Response.json(result)
  })
  return { api: drive('test-token'), requests }
}

test('계정 정보와 앱 전용 파일만 읽고 Android의 식별자와 메타데이터를 유지한다', async t => {
  const user = { permissionId: 'abc', emailAddress: 'a@example.org' }
  const { api, requests } = connection(t, { user }, { items: [file] }, data, { items: [file] })
  assert.deepEqual(await api.owner(), user)
  assert.deepEqual(await api.load(), snapshot)
  for (const req of requests) {
    assert.equal(new URL(req.url).origin, 'https://www.googleapis.com')
    assert.equal(req.headers.get('Authorization'), 'Bearer test-token')
    assert.equal(req.redirect, 'error')
    assert.equal(req.cache, 'no-store')
  }
  const list = new URL(requests[1].url)
  assert.equal(list.pathname, '/drive/v2/files')
  assert.equal(list.searchParams.get('spaces'), 'appDataFolder')
  assert.equal(list.searchParams.get('q'), "title='my-routine.json' and trashed=false")
  assert.equal(requests[2].url, 'https://www.googleapis.com/drive/v3/files/routine-id_1?alt=media')
})

test('기존 동기화 파일이 없으면 빈 파일을 만들지 않는다', async t => {
  const { api, requests } = connection(t, { items: [] }, {})
  assert.equal(await api.load(), null)
  assert.equal(await api.load(), null)
  await assert.rejects(api.save(null, next), { code: 404 })
  assert.deepEqual(requests.map(r => r.method), ['GET', 'GET'])
})

test('복수 파일, 다음 페이지, 안전하지 않은 파일 ID와 무조건 쓰기를 허용하는 ETag를 거부한다', async t => {
  const { api, requests } = connection(t, { items: [file, updated] },
    { items: [file], nextPageToken: 'more' }, { items: [{ ...file, id: '../other' }] },
    { items: [{ ...file, etag: '*' }] })
  await assert.rejects(api.load(), { code: 409 })
  await assert.rejects(api.load(), { code: 409 })
  await assert.rejects(api.load())
  await assert.rejects(api.load())
  assert.equal(requests.length, 4)
})

test('다운로드 도중 다른 기기에서 수정하면 이전 버전을 채택하지 않는다', async t => {
  const { api } = connection(t, { items: [file] }, data, { items: [updated] })
  await assert.rejects(api.load(), { code: 412 })
})

test('Android 파일 버전 조건으로만 쓰고 서버에 반영된 기록을 재확인한다', async t => {
  const { api, requests } = connection(t, { items: [file] }, updated, { items: [updated] }, expected, { items: [updated] })
  assert.deepEqual(await api.save(snapshot, next), { ...updated, data: expected })
  const writes = requests.filter(r => r.method !== 'GET')
  assert.equal(writes.length, 1)
  const [put] = writes
  const upload = new URL(put.url)
  assert.equal(upload.pathname, '/upload/drive/v2/files/routine-id_1')
  assert.equal(upload.searchParams.get('uploadType'), 'media')
  assert.equal(put.method, 'PUT')
  assert.equal(put.headers.get('If-Match'), '"v1"')
  assert.deepEqual(await put.json(), expected)
  assert.deepEqual(snapshot.data.checks, [])
})

test('보던 파일이 바뀌거나 없어지면 쓰기 전에 멈춘다', async t => {
  const { api, requests } = connection(t, { items: [updated] }, { items: [] }, { items: [{ ...file, id: 'other' }] })
  for (let i = 0; i < 3; i++) await assert.rejects(api.save(snapshot, next), { code: 412 })
  assert.ok(requests.every(r => r.method === 'GET'))
})

test('쓰기 경합을 무조건 재시도하지 않는다', async t => {
  const { api, requests } = connection(t, { items: [file] }, new Response('private', { status: 412 }))
  await assert.rejects(api.save(snapshot, next), { code: 412 })
  assert.deepEqual(requests.map(r => r.method), ['GET', 'PUT'])
})

test('저장 직후 읽은 데이터가 다르면 성공으로 처리하지 않는다', async t => {
  const { api } = connection(t, { items: [file] }, updated, { items: [updated] }, data, { items: [updated] })
  await assert.rejects(api.save(snapshot, next), { code: 412 })
})

test('저장 응답의 파일 ID나 다시 읽은 파일 ID가 바뀌면 동기화를 중단한다', async t => {
  const other = { ...updated, id: 'different' }
  const { api } = connection(t, { items: [file] }, other,
    { items: [file] }, updated, { items: [other] }, expected, { items: [other] })
  await assert.rejects(api.save(snapshot, next), { code: 412 })
  await assert.rejects(api.save(snapshot, next), { code: 412 })
})

test('호환되지 않는 기록은 Google에 요청을 보내기 전에 거부한다', async t => {
  const { api, requests } = connection(t)
  await assert.rejects(api.save(snapshot, { ...next, checks: ['todo:unknown'] }), /[가-힣]/)
  assert.equal(requests.length, 0)
})

test('Google 오류와 접속 실패는 응답 본문이나 토큰을 노출하지 않는다', async t => {
  const { api } = connection(t, new Response('private', { status: 401 }),
    new Response('private', { status: 403 }), new TypeError('private'))
  for (const code of [401, 403, 0]) {
    await assert.rejects(api.owner(), error => error.code === code &&
      /[가-힣]/.test(error.message) && !/private|test-token/.test(error.message))
  }
})

test('계정 정보 누락과 유효하지 않은 UTF-8, 새 스키마를 거부한다', async t => {
  const { api } = connection(t, { user: { emailAddress: 'a@example.org' } },
    { items: [file] }, new Response(new Uint8Array([255])),
    { items: [file] }, { ...data, schema: 99 })
  await assert.rejects(api.owner(), { code: 422 })
  await assert.rejects(api.load(), { code: 422 })
  await assert.rejects(api.load(), /[가-힣]/)
})

test('8 MiB 제한은 글자 수가 아닌 UTF-8 바이트로 적용한다', async t => {
  const large = { ...next, todos: [{ ...next.todos[0], memo: '가'.repeat(3_000_000) }] }
  const { api, requests } = connection(t, { items: [file] }, large)
  await assert.rejects(api.load(), { code: 413 })
  await assert.rejects(api.save(snapshot, large), { code: 413 })
  assert.ok(requests.every(r => r.method === 'GET'))
})
