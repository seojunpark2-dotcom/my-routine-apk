const key = 'routine:login'
const encode = bytes => btoa(String.fromCharCode(...bytes)).replaceAll('+','-').replaceAll('/','_').replaceAll('=','')
const random = () => encode(crypto.getRandomValues(new Uint8Array(32)))

async function digest(value) {
  const hash = await crypto.subtle.digest('SHA-256',new TextEncoder().encode(value))
  return encode(new Uint8Array(hash))
}

export async function authorize(tab, {owner,now=Date.now()} = {}) {
  const verifier = random()
  const state = random()
  const ownerCheck = owner ? await digest(verifier+':'+owner) : null
  const url = new URL('https://accounts.google.com/o/oauth2/v2/auth')
  url.search = new URLSearchParams({
    client_id:'578828384430-si4hgansfkupmmgfhgvlj4scmnfkm7ko.apps.googleusercontent.com',
    redirect_uri:'https://myrtn.vercel.app/',response_type:'code',
    scope:'https://www.googleapis.com/auth/drive.appdata',prompt:'select_account',
    state, code_challenge:await digest(verifier), code_challenge_method:'S256'
  })
  tab.setItem(key, JSON.stringify({state,verifier,now,ownerCheck}))
  return url
}

export async function redeem(params, tab, request = fetch) {
  const pending = tab.getItem(key)
  tab.removeItem(key)
  const attempt = JSON.parse(pending || 'null')
  if (!attempt || !attempt.state || params.get('state') !== attempt.state ||
      !Number.isFinite(attempt.now) || Date.now()-attempt.now > 600000) {
    throw Error('로그인 요청이 만료됐어요. 다시 로그인해 주세요.')
  }
  const code = params.get('code')
  if (!code || params.has('error')) throw Error('Google 로그인이 취소됐어요. 다시 로그인해 주세요.')
  const response = await request('/api/oauth',{
    method:'POST',headers:{'Content-Type':'application/json'},
    body:JSON.stringify({code,verifier:attempt.verifier}),
    referrerPolicy:'strict-origin',credentials:'omit',cache:'no-store',
    redirect:'error',signal:AbortSignal.timeout(20000)
  })
  const result = response.ok ? await response.json() : null
  if (typeof result?.access_token !== 'string' || !result.access_token) {
    throw Error('Google 계정을 연결하지 못했어요. 다시 로그인해 주세요.')
  }
  return {
    token:result.access_token,
    matchesOwner:async id=>!attempt.ownerCheck || await digest(attempt.verifier+':'+id)===attempt.ownerCheck
  }
}
