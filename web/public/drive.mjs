import { validate } from './model.mjs'

const maxBytes = 8 * 1024 * 1024
const query = encodeURIComponent("title='my-routine.json' and trashed=false")
const messages = {
  0: 'Google Drive에 연결할 수 없어요. 인터넷 연결을 확인하고 다시 동기화해 주세요.',
  401: '로그인이 만료됐어요. Google 계정으로 다시 로그인해 주세요.',
  403: 'Google Drive에 접근할 수 없어요. 앱 전용 데이터 권한과 저장 공간을 확인해 주세요.',
  404: '동기화 파일이 없어요. 먼저 Android 앱에서 동기화해 주세요.',
  409: '동기화 파일이 여러 개라 안전하게 열 수 없어요. Android 앱에서 동기화 상태를 확인해 주세요.',
  412: '다른 기기에서 기록이 바뀌었어요. 최신 기록을 불러온 뒤 다시 시도해 주세요.',
  413: '동기화 파일이 8 MiB를 넘었어요. Android 앱에서 기록 크기를 줄여 주세요.',
  422: 'Google Drive에서 받은 데이터를 확인할 수 없어요. 다시 동기화해 주세요.'
}

function fail(code) {
  throw Object.assign(new Error(messages[code] ?? `Google Drive 오류가 발생했어요. (${code})`), { code })
}

async function readJson(response) {
  const reader = response.body?.getReader()
  if (!reader) fail(422)
  const decoder = new TextDecoder('utf-8', { fatal: true })
  let bytes = 0
  let text = ''
  for (;;) {
    const { done, value } = await reader.read()
    if (done) break
    bytes += value.byteLength
    if (bytes > maxBytes) {
      await reader.cancel()
      fail(413)
    }
    text += decoder.decode(value, { stream: true })
  }
  return JSON.parse(text + decoder.decode())
}

export function drive(token) {
  if (!token) fail(401)

  async function request(path, body, etag) {
    const headers = { Authorization: `Bearer ${token}` }
    if (body) {
      headers['Content-Type'] = 'application/json; charset=UTF-8'
      headers['If-Match'] = etag
    }
    const abort = new AbortController()
    const timer = setTimeout(() => abort.abort(), 25000)
    try {
      const response = await fetch(`https://www.googleapis.com/${path}`, {
        method: body ? 'PUT' : 'GET', headers, body, signal: abort.signal,
        cache: 'no-store', redirect: 'error', credentials: 'omit'
      }).catch(() => fail(0))
      if (!response.ok) fail(response.status)
      return await readJson(response).catch(error => fail(error.code === 413 ? 413 : 422))
    } finally {
      clearTimeout(timer)
    }
  }

  async function owner() {
    const user = (await request('drive/v3/about?fields=user(permissionId,emailAddress)'))?.user
    if (typeof user?.permissionId !== 'string' || !user.permissionId.trim() ||
        typeof user.emailAddress !== 'string' || !user.emailAddress.trim()) fail(422)
    return user
  }

  // Drive v2 exposes the same ETag used by the Android app's conditional writes.
  async function find() {
    const result = await request(`drive/v2/files?spaces=appDataFolder&q=${query}&fields=items(id,etag),nextPageToken`)
    if (!result || typeof result !== 'object' || Array.isArray(result)) fail(422)
    const { items = [], nextPageToken } = result
    if (!Array.isArray(items)) fail(422)
    if (nextPageToken || items.length > 1) fail(409)
    if (!items.length) return null
    const file = items[0]
    if (typeof file?.id !== 'string' || !/^[A-Za-z0-9_-]+$/.test(file.id) ||
        typeof file.etag !== 'string' || !file.etag.trim() || /[*,\r\n]/.test(file.etag)) fail(422)
    return { id: file.id, etag: file.etag }
  }

  async function verify(file) {
    const current = await find()
    if (!current || current.id !== file.id || current.etag !== file.etag) fail(412)
  }

  async function load() {
    const file = await find()
    if (!file) return null
    const data = validate(await request(`drive/v3/files/${file.id}?alt=media`))
    await verify(file)
    return { ...file, data }
  }

  async function save(snapshot, nextData) {
    if (!snapshot) fail(404)
    const data = { ...snapshot.data, ...nextData }
    // Android may need these receipts to recover an interrupted sync.
    if (snapshot.data.syncReceipts) data.syncReceipts = snapshot.data.syncReceipts
    const body = JSON.stringify(validate(data))
    if (new TextEncoder().encode(body).byteLength > maxBytes) fail(413)
    await verify(snapshot)
    const written = await request(`upload/drive/v2/files/${snapshot.id}?uploadType=media&fields=id`, body, snapshot.etag)
    if (written?.id !== snapshot.id) fail(412)
    const saved = await load()
    if (saved?.id !== snapshot.id || JSON.stringify(saved.data) !== body) fail(412)
    return saved
  }

  return { owner, load, save }
}
