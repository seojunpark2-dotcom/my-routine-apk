import test from 'node:test'
import assert from 'node:assert/strict'
import { dayRows, toggle, repeatLabel } from '../public/calendar.mjs'

const daily = { id: 'r', title: '읽기', days: 127, start: '2027-01-01', repeat: 'daily' }
const data = row => ({ schema: 1, items: [row], checks: [], todos: [] })
const visible = (row, day) => dayRows(data(row), day, day).routines[0]
const monday = '2027-01-04'
const wed = '2027-01-06'

test('unfinished tasks carry to today, checked tasks stay on their actual day', () => {
  const task = { id: 'r', title: '예약', date: '2027-01-01', group: '병원', remind: true }
  const state = { ...data(daily), todos: [task, { ...task, id: 'future', date: wed }] }
  assert.deepEqual(dayRows(state, task.date, monday).todos, [])
  const [item] = dayRows(state, monday, monday).todos
  assert.equal(item.row, task)
  const done = toggle(state, item, monday)
  assert.deepEqual(done.todos[0], { ...task, date: monday })
  assert.equal(task.date, '2027-01-01')
  assert.deepEqual(done.checks, ['todo:r'])
  assert.equal(dayRows(done, monday, wed).todos[0].done, true)
  const future = dayRows(done, wed, monday).todos[0]
  assert.equal(future.key, 'todo:future')
  const early = toggle(done, future, monday)
  assert.equal(early.todos[1].date, monday)
  assert.deepEqual(dayRows(early, wed, wed).todos, [])
  const undone = toggle(done, dayRows(done, monday, wed).todos[0], wed)
  assert.equal(undone.todos[0].date, monday)
  assert.deepEqual(undone.checks, [])
})

test('completion sorting preserves raw order, including rows with legacy defaults', () => {
  const old = { id: 'legacy', title: '주간', days: 1 }
  const state = { items: [daily, old], todos: [], checks: ['r:' + monday] }
  const rows = dayRows(state, monday, monday).routines
  assert.deepEqual(rows.map(item => item.row.id), ['legacy', 'r'])
  assert.equal(visible(old, wed), undefined)
  assert.equal(visible({ ...daily, status: 'paused' }, wed), undefined)
  assert.equal(visible({ ...daily, status: 'ended' }, wed), undefined)
  assert.equal(visible({ ...daily, end: monday }, wed), undefined)
  assert.equal(visible({ ...daily, start: wed }, monday), undefined)
  assert.equal(visible({ ...daily, end: wed }, wed).key, 'r:' + wed)
  assert.equal(state.items[0], daily)
})

test('a missed fixed day only carries when enabled and stores the actual completion date', () => {
  const sat = { ...daily, repeat: 'weekly', days: 32 }
  const due = '2027-01-02'
  assert.equal(visible(sat, wed), undefined)
  assert.equal(visible({ ...sat, keepFrom: monday }, wed), undefined)
  const state = data({ ...sat, keepFrom: due })
  const item = dayRows(state, wed, wed).routines[0]
  assert.equal(item.due, due)
  assert.equal(item.key, 'r:' + due)
  const done = toggle(state, item, wed)
  assert.deepEqual(done.items[0].completedOn, { [due]: wed })
  assert.deepEqual(dayRows(done, due, wed).routines, [])
  assert.deepEqual(dayRows(done, '2027-01-07', '2027-01-07').routines, [])
  assert.equal(dayRows(done, '2027-01-09', wed).routines[0].done, false)
  const checked = dayRows(done, wed, '2027-01-12').routines[0]
  assert.equal(checked.done, true)
  const undone = toggle(done, checked, wed)
  assert.deepEqual(undone.checks, [])
  assert.equal(undone.items[0].completedOn?.[due], undefined)
  assert.deepEqual(done.items[0].completedOn, { [due]: wed })
  const off = { ...done, items: [{ ...done.items[0], keepFrom: '' }] }
  assert.deepEqual(dayRows(off, wed, wed).routines, [])
  assert.equal(dayRows(off, wed, '2027-01-12').routines[0].done, true)
})

test('weekly, monthly and yearly flexible goals reset at calendar boundaries', () => {
  for (const [repeat, anchor, next] of [
    ['weekly', monday, '2027-01-11'],
    ['monthly', daily.start, '2027-02-01'],
    ['yearly', daily.start, '2028-01-01'],
  ]) {
    const row = { ...daily, repeat, mode: 'any', keepFrom: '2026-01-01' }
    const item = visible(row, wed)
    assert.equal(item.flexible, true)
    assert.equal(item.key, 'r:' + anchor)
    const state = toggle(data(row), item, wed)
    assert.equal(dayRows(state, wed, next).routines[0].done, true)
    assert.deepEqual(dayRows(state, '2027-01-07', next).routines, [])
    assert.equal(dayRows(state, next, next).routines[0].done, false)
  }
})

test('shared partial counts are incremented under the anchor without changing notes or other periods', () => {
  const row = { ...daily, repeat: 'weekly', mode: 'any', goal: 3, notes: { [wed]: '책' },
    counts: { [monday]: 1, '2026-12-28': 2 } }
  const partial = toggle(data(row), visible(row, wed), wed)
  const second = dayRows(partial, '2027-01-07', '2027-01-07').routines[0]
  assert.equal(second.count, 2)
  assert.deepEqual(partial.checks, [])
  assert.equal(row.counts[monday], 1)
  const done = toggle(partial, second, '2027-01-07')
  assert.deepEqual(done.items[0].counts, { '2026-12-28': 2 })
  assert.deepEqual(done.items[0].notes, row.notes)
  assert.deepEqual(done.checks, ['r:' + monday])
  assert.equal(dayRows(done, '2027-01-07', '2027-01-07').routines[0].count, 3)
  assert.deepEqual(toggle(data(row), visible(row, wed), wed, 0).items[0].counts, { '2026-12-28': 2 })
  assert.deepEqual(toggle(data(row), visible(row, wed), wed, 3).checks, ['r:' + monday])
})

test('fixed days take priority over an additional flexible rule in either order', () => {
  const fixed = { repeat: 'weekly', days: 5, time: '07:00', goal: 2 }
  const any = { repeat: 'weekly', days: 127, mode: 'any', goal: 4, time: '18:00' }
  for (const [a, b] of [[fixed, any], [any, fixed]]) {
    const row = { ...daily, ...a, additional: [b] }
    assert.equal(visible(row, monday).key, 'r:' + monday)
    assert.equal(visible(row, wed).time, '07:00')
    assert.equal(visible(row, wed).goal, 2)
    const thursday = visible(row, '2027-01-07')
    assert.equal(thursday.key, 'r:2027-01-05')
    assert.equal(thursday.time, '18:00')
    assert.equal(thursday.goal, 4)
    assert.equal(visible(row, '2027-01-02').key, 'r:2026-12-28')
  }
})

test('rest periods, grouped intervals and large skips use calendar units', () => {
  const rest = { ...daily, interval: { every: 3, rest: 2 } }
  assert.equal(visible(rest, monday), undefined)
  assert.equal(visible({ ...rest, keepFrom: daily.start }, monday).due, '2027-01-03')
  assert.ok(visible(rest, wed))
  assert.equal(visible({ ...daily, interval: { every: 9999 }, keepFrom: daily.start }, wed).due, daily.start)
  const skip = { ...daily, repeat: 'weekly', days: 1, interval: { every: 2 } }
  assert.equal(visible(skip, monday), undefined)
  assert.ok(visible(skip, '2027-01-11'))
  assert.ok(visible({ ...skip, start: '1970-01-19' }, '1970-02-02'))
  const grouped = { ...skip, mode: 'any', interval: { every: 2, grouped: true } }
  assert.equal(visible(grouped, '2027-01-10').key, 'r:2026-12-28')
  assert.equal(visible(grouped, '2027-01-11').key, 'r:2027-01-11')
  assert.equal(visible({ ...grouped, repeat: 'monthly', start: '2028-01-31' }, '2028-02-29').key, 'r:2028-01-01')
  assert.equal(visible({ ...grouped, repeat: 'yearly' }, '2028-12-31').key, 'r:2027-01-01')
})

test('month ends, leap years, last weekdays, selected months and legacy fifth weeks', () => {
  const monthly = { ...daily, repeat: 'monthly' }
  const schedule = { months: [], dates: [], weeks: [], weekdays: 0 }
  assert.ok(visible({ ...monthly, schedule: { ...schedule, dates: [32] } }, '2028-02-29'))
  assert.equal(visible({ ...monthly, schedule: { ...schedule, dates: [31] } }, '2028-02-29'), undefined)
  const leap = { ...daily, repeat: 'yearly', keepFrom: daily.start, schedule: { ...schedule, months: [2], dates: [29] } }
  assert.equal(visible(leap, '2032-02-28').due, '2028-02-29')
  const friday = { ...monthly, schedule: { ...schedule, weeks: [5], weekdays: 16 } }
  assert.ok(visible(friday, '2027-02-26'))
  assert.equal(visible(friday, '2027-02-19'), undefined)
  assert.equal(visible({ ...monthly, mode: 'week', choice: 5 }, '2027-02-26'), undefined)
  const flexible = { ...daily, repeat: 'yearly', mode: 'any', schedule: { ...schedule, months: [1, 5], weeks: [4, 5] } }
  assert.equal(visible(flexible, '2027-05-24').key, 'r:2027-05-22')
  assert.equal(visible(flexible, '2027-05-26').key, 'r:2027-05-25')
  assert.equal(visible(flexible, '2027-04-26'), undefined)
})

test('short Korean labels reflect Monday-first bit masks and custom schedules', () => {
  assert.equal(repeatLabel(daily), '매일')
  assert.equal(repeatLabel({ ...daily, repeat: 'weekly', days: 5 }), '매주 월, 수')
  assert.equal(repeatLabel({ ...daily, repeat: 'monthly', schedule: { dates: [1, 32] } }), '매달 1, 말일')
  assert.equal(repeatLabel({ ...daily, interval: { every: 3, rest: 2 } }), '3일 하고 2일 쉬기')
  assert.equal(repeatLabel({ ...daily, mode: 'any', goal: 4, interval: { every: 3, grouped: true } }), '매 3일 중 아무때나')
})
