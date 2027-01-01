import test from 'node:test'
import assert from 'node:assert/strict'
import { validate, prepare, upsert, removeRow } from '../public/model.mjs'

const day = '2028-02-29'
const task = { id: 't', title: '도서관', date: day }
const routine = { id: 'r', title: '책 읽기', days: 31 }
const data = { schema: 1, items: [routine], todos: [task], checks: ['r:' + day, 'todo:t'] }
const withRule = fields => ({ ...data, items: [{ ...routine, ...fields }] })
const invalid = value => assert.throws(() => validate(value), /[가-힣]/)

test('reserved identifiers are invalid on their own, without checks',()=>{
  for (const id of ['todo','a:b','', ' ', 'a'.repeat(257)]) {
    invalid({...withRule({id}),checks:[]})
    invalid({...data,todos:[{...task,id}],checks:[]})
  }
})

test('accepts legacy omitted defaults without rewriting or coercing values', () => {
  assert.equal(validate(data), data)
  assert.deepEqual(prepare(data), data)
  validate(withRule({ time: '00:00:01.123456789', start: '0001-01-01', end: '9999-12-31', color: 31 }))
  for (const bad of [
    { id: 'todo' }, { id: 'a:b' }, { title: ' ' }, { days: '31' }, { days: 128 },
    { goal: 0 }, { goal: 1.2 }, { color: 32 }, { time: '24:00' }, { time: '1:30' },
    { status: 'deleted' }, { end: '1969-12-31' }, { keepFrom: '0000-01-01' },
    { start: '2027-02-29' }, { counts: { [day]: 2147483648 } }, { notes: { [day]: 3 } },
    { counts: { [day]: -1 } }, { notes: null }, { remind: 1 }, { days: 0 },
  ]) invalid(withRule(bad))
  for (const bad of [{ date: '2027-04-31' }, { dateAssigned: 'false' }, { remind: null }]) {
    invalid({ ...data, todos: [{ ...task, ...bad }] })
  }
})

test('invalid files and conflicting references stop the whole operation', () => {
  for (const bad of [
    { schema: 5 }, { schema: '1' }, { items: [routine, routine] }, { todos: [task, task] },
    { checks: ['todo:unknown'] }, { checks: ['r:2027-02-29'] }, { checks: ['r:2028-01-01:'] },
    { checks: ['unknown:' + day] }, { checks: ['todo:t', 'todo:t'] }, { checks: null },
    { syncReceipts: ['bad'] }, { syncReceipts: null },
  ]) invalid({ ...data, ...bad })
  invalid(withRule({ completedOn: { '2028-02-01': day } }))
  assert.throws(() => prepare({ ...data, schema: 5 }))
  const receipt = crypto.randomUUID() + ':' + crypto.randomUUID()
  const receipts = Array(64).fill(receipt)
  assert.deepEqual(prepare({ ...data, syncReceipts: receipts }).syncReceipts, receipts)
  invalid({ ...data, syncReceipts: [...receipts, receipt] })
})

test('schema tracks the newest Android feature still in use', () => {
  const interval = { every: 1, rest: 0, grouped: false }
  const completedOn = { [day]: '2028-03-01' }
  assert.equal(prepare(withRule({ interval, additional: [] })).schema, 1)
  assert.equal(prepare(withRule({ interval: { ...interval, every: 2 } })).schema, 2)
  assert.equal(prepare(withRule({ additional: [{ days: 65 }] })).schema, 2)
  assert.equal(prepare(withRule({ completedOn })).schema, 3)
  assert.equal(prepare(withRule({ completedOn, keepFrom: day })).schema, 4)
})

test('checks grouped intervals, monthly/yearly schedules and legacy choices', () => {
  const schedule = { months: [2], dates: [29, 32], weeks: [], weekdays: 0 }
  const yearly = { repeat: 'yearly', schedule }
  assert.equal(prepare(withRule(yearly)).schema, 2)
  validate(withRule({ repeat: 'monthly', choice: 31, mode: 'any' }))
  validate(withRule({ repeat: 'daily', mode: 'any', interval: { every: 2, rest: 0, grouped: true } }))
  for (const bad of [
    { ...yearly, mode: 'any' }, { ...yearly, schedule: { ...schedule, dates: [30] } },
    { ...yearly, schedule: { ...schedule, months: [2, 2] } },
    { repeat: 'monthly', schedule }, { repeat: 'monthly', mode: 'week', choice: 6 },
    { repeat: 'daily', mode: 'any' }, { repeat: 'yearly', mode: 'month', choice: 0 },
    { additional: [{ days: 1, additional: [] }] }, { additional: Array(31).fill({ days: 1 }) },
    { interval: { every: 2, rest: 0, grouped: true } }, { interval: {} },
  ]) invalid(withRule(bad))
})

test('edits preserve history, extension fields and row order without mutating the source', () => {
  const history = { notes: { [day]: '완료' }, completedOn: { [day]: '2028-03-01' }, counts: { [day]: 2 } }
  const old = { ...withRule({ ...history, extra: 'retained' }), metadata: { custom: 1 } }
  const added = upsert(old, 'items', { ...routine, id: 'rr' })
  const edited = upsert(added, 'items', { ...old.items[0], title: '독서', notes: {}, counts: {}, completedOn: {} })
  assert.deepEqual(prepare(edited).items, [{ ...old.items[0], title: '독서' }, { ...routine, id: 'rr' }])
  assert.deepEqual(edited.metadata, old.metadata)
  assert.equal(added.items[0].title, routine.title)
  assert.equal(old.items.length, 1)
  const moved = upsert(old, 'todos', { ...task, date: '2028-03-01' })
  assert.deepEqual(moved.checks, ['r:' + day])
  assert.deepEqual(upsert(old, 'todos', { ...task, title: '책 반납' }).checks, data.checks)
  assert.deepEqual(old.todos, [task])
})

test('deleting an entry only drops its own checks', () => {
  const original = { ...data, items: [routine, { ...routine, id: 'rr' }], checks: [...data.checks, 'rr:' + day] }
  assert.deepEqual(prepare(removeRow(original, 'items', 'r')).checks, ['todo:t', 'rr:' + day])
  assert.deepEqual(prepare(removeRow(original, 'todos', 't')).checks, ['r:' + day, 'rr:' + day])
  assert.equal(original.checks.length, 3)
})
