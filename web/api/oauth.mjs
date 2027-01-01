const origin = 'https://myrtn.vercel.app'
const clientId = '578828384430-si4hgansfkupmmgfhgvlj4scmnfkm7ko.apps.googleusercontent.com'
const jsonType = /^application\/json(?:\s*;\s*charset\s*=\s*(?:utf-8|"utf-8"))?$/i

export default async function oauth(req, res) {
  res.setHeader('Cache-Control', 'no-store')
  const fail = (status, error) => res.status(status).json({ error })
  if (req.method !== 'POST') {
    res.setHeader('Allow', 'POST')
    return fail(405, 'method_not_allowed')
  }
  if (req.headers.origin !== origin) return fail(403, 'forbidden')
  if (!jsonType.test(req.headers['content-type'])) return fail(415, 'unsupported_media_type')

  let body
  try {
    body = req.body
  } catch {
    return fail(400, 'invalid_request')
  }
  const { code, verifier } = body ?? {}
  if (typeof code !== 'string' || !/^[\x21-\x7e]{1,2048}$/.test(code) ||
      typeof verifier !== 'string' || !/^[a-zA-Z0-9_-]{43}$/.test(verifier) ||
      Object.keys(body).length !== 2) return fail(400, 'invalid_request')

  const secret = process.env.GOOGLE_CLIENT_SECRET
  if (!secret) return fail(503, 'unavailable')
  try {
    const response = await fetch('https://oauth2.googleapis.com/token', {
      method: 'POST', redirect: 'error', signal: AbortSignal.timeout(10000),
      body: new URLSearchParams({
        client_id: clientId, client_secret: secret, code, code_verifier: verifier,
        redirect_uri: origin + '/', grant_type: 'authorization_code'
      })
    })
    if (!response.ok) return fail(response.status === 400 ? 400 : 502, 'exchange_failed')
    const { access_token } = await response.json()
    if (typeof access_token !== 'string' || !/^\S+$/.test(access_token)) return fail(502, 'exchange_failed')
    return res.status(200).json({ access_token })
  } catch {
    return fail(502, 'exchange_failed')
  }
}
