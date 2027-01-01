import test from 'node:test'
import assert from 'node:assert/strict'
import { connect } from '../public/session.mjs'

const data = {schema:1, items:[], todos:[{id:'x',title:'산책',date:'2027-01-01'}],checks:[]}
const edited = {...data,checks:['todo:x']}
const file = {id:'a',etag:'v1',data}
const owner = async()=>({permissionId:'demo',emailAddress:'demo@example.com'})
const load = async()=>file

test('다음 저장은 이전 저장 및 새로고침이 반환한 ETag를 사용한다', async()=>{
  const versions=[]
  let remote=file
  const session=await connect({owner,load:async()=>remote,save:async(snapshot,data)=>{
    versions.push(snapshot.etag)
    return {...file,data,etag:'v2'}
  }})
  await session.write(edited)
  await session.write(data)
  remote={...file,etag:'v3'}
  await session.refresh()
  await session.write(edited)
  assert.deepEqual(versions,['v1','v2','v3'])
})

test('폰에서 먼저 동기화해야 하며 다른 계정 재연결을 거부한다',async()=>{
  await assert.rejects(connect({owner,load:async()=>null}),/Android/)
  await assert.rejects(connect({owner,load},async id=>id==='another'),/계정/)
})
test('동시에 편집 중인 기록에 저장이 실패하면 화면에 반영하지 않는다', async()=>{
  const api = {owner,load,save:async(s,next)=>{
    assert.equal(s.etag,'v1')
    assert.deepEqual(next,edited)
    throw Object.assign(Error('충돌'),{code:412})
  }}
  const session=await connect(api)
  await assert.rejects(session.write(edited),/충돌/)
  assert.deepEqual(session.data,data)
})
test('저장 응답 대기 중 중복 저장 및 새로고침 방지, 완료 뒤 최신 버전 사용',async()=>{
  const pending=Promise.withResolvers()
  const session=await connect({owner,load,save:()=>pending.promise})
  const commit=session.write(edited)
  assert.equal(session.busy,true)
  await assert.rejects(session.write(data))
  await assert.rejects(session.refresh())
  pending.resolve({...file,etag:'v2',data:edited})
  await commit
  assert.equal(session.busy,false)
  assert.deepEqual(session.data,edited)
})
test('다른 기기에서 등록한 항목을 새로고침하고 파일 교체는 거부한다',async()=>{
  let current=file
  const session=await connect({owner,load:async()=>current})
  current={...file,etag:'v2',data:edited}
  await session.refresh()
  assert.deepEqual(session.data,edited)
  current={...file,id:'replaced'}
  await assert.rejects(session.refresh())
  assert.deepEqual(session.data,edited)
})
