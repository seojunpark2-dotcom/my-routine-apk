import test from 'node:test'
import assert from 'node:assert/strict'
import { timelineStatus, timelineHistory, timelineDays } from '../public/timeline.mjs'
import { remainingDays, actualDate } from '../public/calendar.mjs'

const today = '2027-01-06'
const row = { id:'r', start:'2027-01-01', repeat:'weekly', days:127, mode:'any' }

test('첫 주의 예전 완료 기록은 주간 카드와 타임라인에서 같은 시작일에 표시된다',()=>{
  assert.equal(actualDate(row,'2026-12-28'),row.start)
  assert.equal(actualDate({...row,completedOn:{'2026-12-28':'2027-01-03'}},'2026-12-28'),'2027-01-03')
  assert.equal(actualDate(row,'2026-12-21'),'2026-12-21')
})

test('status filters include boundaries and prioritize ended, then paused', () => {
  assert.equal(timelineStatus({ ...row, start:today, end:today },today), 'active')
  assert.equal(timelineStatus({ ...row, start:'2027-02-01' },today), 'upcoming')
  assert.equal(timelineStatus({ ...row, status:'paused', start:'2027-02-01' },today), 'paused')
  assert.equal(timelineStatus({ ...row, status:'paused', end:'2027-01-05' },today), 'ended')
})

test('grid starts on a Monday and only heatmaps hide future cells', () => {
  const month = timelineDays(today, '1M')
  assert.equal(month.length, 35)
  assert.equal(month[4], '2027-01-01')
  assert.equal(month.at(-1), '2027-01-31')
  assert.equal(timelineDays(today, '1W').at(-1), '2027-01-10')
  const history = timelineDays(today, '1Y')
  assert.equal(history.length, 371)
  assert.equal(history.at(-5), today)
  assert.equal(history.at(-4), null)
})

test('heat levels count recorded dates and one flexible opportunity per period', () => {
  const data = {
    items:[{ ...row, completedOn:{'2027-01-04':today} }, { ...row,id:'a' },
      { ...row,id:'b',repeat:'daily',mode:'fixed' }, { ...row,id:'c',status:'paused' }],
    checks:['r:2026-12-28','r:2027-01-04','c:2027-01-04','todo:ignored']
  }
  const {records, levels} = timelineHistory(data, today)
  assert.deepEqual([...records.get('r')], [row.start,today])
  assert.equal(levels.get(today), .5)
  assert.equal(levels.get('2027-01-04'), .25)
  assert.equal(levels.get(row.start), 1/3)
})

test('flexible deadlines use the selected rule, including overlapping fourth and last week', () => {
  assert.equal(remainingDays(row,today), 4)
  assert.equal(remainingDays({ ...row, additional:[{repeat:'weekly',days:4}] },today), 4)
  const month = { ...row, repeat:'monthly',schedule:{months:[],dates:[],weeks:[4,5],weekdays:0} }
  assert.equal(remainingDays(month,'2027-05-24'), 0)
  assert.equal(remainingDays(month,'2027-05-25'), 6)
})
