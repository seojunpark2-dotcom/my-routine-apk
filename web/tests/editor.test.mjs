import test from 'node:test'
import assert from 'node:assert/strict'
import { editRow, repeatOption, iso, shift } from '../public/editor.mjs'

const day = '2027-01-01'
const form = { title: '  산책  ', memo: '한 바퀴', group:'저녁', date:day, time:'18:00', repeat:'daily', status:'active', color:'2', goal:'1', end:'' }

test('맞춤 반복의 시작일을 바꿔 도달할 수 없는 2월 31일을 만들지 않는다',()=>{
  const old = {id:'r',days:127,start:day,repeat:'monthly',mode:'fixed',
    interval:{every:12,rest:0,grouped:false},schedule:{months:[],dates:[31],weeks:[],weekdays:0}}
  const custom = {...form,repeat:'custom'}
  assert.throws(()=>editRow('items',old,{...custom,date:'2027-02-01'},day),/시작일/)
  assert.equal(editRow('items',old,custom,day).title,'산책')
  const leap = {...old,repeat:'yearly',start:'2028-02-01',interval:{...old.interval,every:4},
    schedule:{...old.schedule,months:[2],dates:[29]}}
  assert.throws(()=>editRow('items',leap,{...custom,date:'2027-02-01'},day),/시작일/)
})

test('날짜 이동은 월말과 윤년에도 현지 날짜를 유지', () => {
  assert.equal(shift(day,-1), '2026-12-31')
  assert.equal(shift('2028-02-28',1),'2028-02-29')
  assert.equal(iso(new Date(2027,0,1,0,1)),day)
})
test('새 할 일은 고유 ID와 지정 날짜를 가지고, 빈 제목은 저장하지 않음', () => {
  const row = editRow('todos', null, form, day)
  assert.equal(row.title, '산책')
  assert.equal(row.dateAssigned, true)
  assert.notEqual(row.id, editRow('todos',null,form,day).id)
  assert.throws(()=>editRow('todos',null,{ ...form, title:'  ' },day))
})
test('기존 무기한 할 일과 알림, 추가 필드 유지', () => {
  const old = { id:'x', date:day, dateAssigned:false, remind:true, other:'preserve', time:'18:00:10' }
  const row = editRow('todos',old,form,day)
  assert.equal(row.dateAssigned,false)
  assert.equal(row.other,'preserve')
  assert.equal(row.time,old.time)
  assert.equal(editRow('todos',old,{...form,time:''},day).remind,false)
})
test('요일, 이월, 주간 목표의 변환', () => {
  const weekly = {...form,repeat:'weekly',keep:true,days:[1,64]}
  assert.throws(()=>editRow('items',null,{...weekly,days:[]},day))
  const row=editRow('items',null,weekly,day)
  assert.deepEqual([row.days,row.mode,row.keepFrom],[65,'fixed',day])
  assert.equal(editRow('items',row,weekly,'2027-01-05').keepFrom,day)
  const flexible=editRow('items',row,{...form,repeat:'weekly-any',goal:'4'},day)
  assert.deepEqual([flexible.repeat,flexible.mode,flexible.goal],['weekly','any',4])
  assert.ok(!flexible.keepFrom)
})
test('복합 주기와 횟수, 날짜별 메모 보존', () => {
  const old={id:'r',start:day,days:127,repeat:'monthly',mode:'fixed',schedule:{months:[],dates:[1,32],weeks:[],weekdays:0},additional:[{days:1}],notes:{[day]:'ok'},counts:{[day]:1}}
  assert.equal(repeatOption(old),'custom')
  const out=editRow('items',old,{...form,repeat:'custom'},day)
  for (const key of ['schedule','additional','notes','counts','days','repeat','mode']) assert.deepEqual(out[key],old[key])
  assert.throws(()=>editRow('items',old,form,day))
})
test('기본 매월 및 매년은 시작일을 기준으로 하고 종료일 역전을 막음',()=>{
  assert.equal(editRow('items',null,{...form,repeat:'monthly'},day).choice,1)
  assert.deepEqual(editRow('items',null,{...form,repeat:'yearly'},day).schedule.dates,[1])
  assert.throws(()=>editRow('items',null,{...form,end:'2026-01-01'},day))
})
