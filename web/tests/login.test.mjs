import test from 'node:test'
import assert from 'node:assert/strict'
import { authorize, redeem } from '../public/login.mjs'
import { connect } from '../public/session.mjs'

const store = () => {
  const map = new Map()
  return {getItem:k=>map.get(k),setItem:(k,v)=>map.set(k,v),removeItem:k=>map.delete(k)}
}
test('일회용 요청만 같은 탭에서 교환하며 로그인 주소에 검증용 비밀이 없다',async()=>{
  const tab=store()
  const url = await authorize(tab)
  const q=url.searchParams
  assert.equal(url.origin,'https://accounts.google.com')
  assert.equal(q.get('redirect_uri'),'https://myrtn.vercel.app/')
  assert.equal(q.get('response_type'),'code')
  assert.equal(q.get('scope'),'https://www.googleapis.com/auth/drive.appdata')
  assert.equal(q.get('code_challenge_method'),'S256')
  const back=new URLSearchParams({state:q.get('state'),code:'sample-code'})
  const exchange=async(path,options)=>{
    const {code,verifier}=JSON.parse(options.body)
    assert.equal(path,'/api/oauth')
    assert.equal(options.method,'POST')
    assert.equal(options.referrerPolicy,'strict-origin')
    assert.equal(code,'sample-code')
    assert.equal(verifier.length,43)
    assert.ok(!url.href.includes(verifier))
    const digest=await crypto.subtle.digest('SHA-256',new TextEncoder().encode(verifier))
    assert.equal(q.get('code_challenge'),Buffer.from(digest).toString('base64url'))
    return Response.json({access_token:'demo'})
  }
  const result=await redeem(back,tab,exchange)
  assert.equal(result.token,'demo')
  assert.equal(await result.matchesOwner('first-account'),true)
  await assert.rejects(redeem(back,tab,exchange),/만료/)
})
test('만료 후 로그인은 원래 계정의 파일만 열고 검증값을 제거한다',async()=>{
  const tab=store()
  const url=await authorize(tab,{owner:'original-id'})
  assert.ok(!tab.getItem('routine:login').includes('original-id'))
  const back=new URLSearchParams({state:url.searchParams.get('state'),code:'code'})
  const {matchesOwner}=await redeem(back,tab,async()=>Response.json({access_token:'mock'}))
  assert.equal(tab.getItem('routine:login'),undefined)
  let reads=0
  const api=id=>({owner:async()=>({permissionId:id}),load:async()=>{reads++;return {id:'file'}}})
  await assert.rejects(connect(api('other-id'),matchesOwner),/기존 계정/)
  assert.equal(reads,0)
  await connect(api('original-id'),matchesOwner)
  assert.equal(reads,1)
})
test('다른 탭의 응답, 취소, 만료 및 잘못된 응답을 거부',async()=>{
  const tab=store()
  const original = await authorize(tab)
  const back = url=>new URLSearchParams({state:url.searchParams.get('state'),code:'sample'})
  let calls=0
  const exchange=async()=>{calls++;return Response.json({access_token:'mock'})}
  await assert.rejects(redeem(back(original),store(),exchange),/만료/)
  await assert.rejects(redeem(back(await authorize(store())),tab,exchange),/만료/)
  const cancel=back(await authorize(tab))
  cancel.set('error','access_denied')
  await assert.rejects(redeem(cancel,tab,exchange),/취소/)
  const expired=await authorize(tab,{now:0})
  await assert.rejects(redeem(back(expired),tab,exchange),/만료/)
  assert.equal(calls,0)
  await assert.rejects(redeem(back(await authorize(tab)),tab,async()=>Response.json({})))
})
