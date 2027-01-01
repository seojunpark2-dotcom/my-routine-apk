// Keep this boundary in step with RoutineData.kt. Older files omit optional
// fields, so validate their defaults without normalizing the saved records.
function requireValid(ok) {
  if (!ok) throw new Error('기록 형식이 올바르지 않거나 지원하지 않는 버전입니다. 저장을 중단했어요.')
}

const object = value => value !== null && typeof value === 'object' && !Array.isArray(value)
const string = value => typeof value === 'string'
const integer = (value, from, to) => Number.isInteger(value) && value >= from && value <= to
const date = value => {
  if (!string(value) || !/^\d{4}-\d\d-\d\d$/.test(value) || value.startsWith('0000')) return false
  const parsed = new Date(value)
  return Number.isFinite(parsed.getTime()) && parsed.toISOString().slice(0, 10) === value
}

function validateSchedule(schedule, repeat, mode) {
  requireValid(object(schedule))
  const { months, dates, weeks, weekdays } = schedule
  for (const [values, max] of [[months, 12], [dates, 32], [weeks, 5]]) {
    requireValid(Array.isArray(values) && new Set(values).size === values.length &&
      values.every(n => integer(n, 1, max)))
  }
  requireValid(repeat === 'monthly' ? !months.length : repeat === 'yearly' && months.length)
  requireValid(months.length || dates.length || weeks.length)
  requireValid(integer(weekdays, 0, 127) && (!weekdays || weeks.length) && !(dates.length && weeks.length))
  requireValid(mode === (!dates.length && !weekdays ? 'any' : 'fixed'))
  // Schedule.kt uses 32 for the last day and accepts leap-day schedules.
  const lengths = [31, 29, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31]
  requireValid(!months.length || !dates.length || dates.includes(32) ||
    months.some(m => dates.some(d => d <= lengths[m - 1])))
}

function validateTime({ time = '', remind = false }) {
  requireValid(typeof remind === 'boolean' && string(time) &&
    (!time || /^(?:[01]\d|2[0-3]):[0-5]\d(?::[0-5]\d(?:\.\d{0,9})?)?$/.test(time)))
}

const defaultInterval = { every: 1, rest: 0, grouped: false }

function validateRule(rule) {
  requireValid(object(rule))
  const { days, repeat = 'weekly', mode = 'fixed', choice = 0, goal = 1,
    schedule, interval = defaultInterval } = rule
  validateTime(rule)
  requireValid(integer(days, 0, 127) && integer(goal, 1, 9999) && object(interval))
  const { every, rest, grouped } = interval
  requireValid(integer(every, 1, 9999) && integer(rest, 0, 9999) && typeof grouped === 'boolean')
  if (grouped) requireValid(mode === 'any' && every >= 2 && !rest && schedule === undefined)
  if (schedule !== undefined) {
    requireValid(choice === 0)
    validateSchedule(schedule, repeat, mode)
  } else if (repeat === 'daily') {
    requireValid(choice === 0 && (mode === 'fixed' || (mode === 'any' && grouped)))
  } else if (repeat === 'weekly') {
    requireValid(choice === 0 && (mode === 'any' || (mode === 'fixed' && days !== 0)))
  } else if (repeat === 'monthly') {
    requireValid(((mode === 'fixed' || mode === 'any') && integer(choice, 0, 31)) ||
      (mode === 'date' && integer(choice, 1, 31)) || (mode === 'week' && integer(choice, 1, 5)))
  } else {
    requireValid(repeat === 'yearly' && (((mode === 'fixed' || mode === 'any') && integer(choice, 0, 12)) ||
      (mode === 'month' && integer(choice, 1, 12))))
  }
}

function validateRoutine(row, checks) {
  validateRule(row)
  const { start = '1970-01-01', end = '', color = 0, status = 'active', tag = '', quickNote = false,
    keepFrom = '', notes = {}, counts = {}, completedOn = {}, additional = [] } = row
  requireValid(date(start) && (end === '' || (date(end) && end >= start)))
  requireValid(integer(color, 0, 31) && ['active', 'paused', 'ended'].includes(status))
  requireValid(string(tag) && typeof quickNote === 'boolean' && (keepFrom === '' || date(keepFrom)))
  requireValid(Array.isArray(additional) && additional.length <= 30)
  for (const rule of additional) {
    validateRule(rule)
    requireValid(!Object.hasOwn(rule, 'additional'))
  }
  for (const map of [notes, counts, completedOn]) requireValid(object(map) && Object.keys(map).every(date))
  requireValid(Object.values(notes).every(string))
  requireValid(Object.values(counts).every(n => integer(n, 0, 2147483647)))
  for (const [anchor, actual] of Object.entries(completedOn)) {
    requireValid(date(actual) && checks.has(row.id + ':' + anchor))
  }
}

function indexRows(rows) {
  requireValid(Array.isArray(rows))
  const ids = new Set()
  for (const row of rows) {
    requireValid(object(row))
    const { id, title, memo = '' } = row
    requireValid(string(id) && id.trim() && id.length <= 256 && !id.includes(':') && id !== 'todo' && !ids.has(id))
    requireValid(string(title) && title.trim() && string(memo))
    ids.add(id)
  }
  return ids
}

export function validate(data) {
  requireValid(object(data) && integer(data.schema, 1, 4) && Array.isArray(data.checks))
  const items = indexRows(data.items)
  const todos = indexRows(data.todos)
  const checks = new Set(data.checks)
  requireValid(checks.size === data.checks.length)
  for (const key of checks) {
    requireValid(string(key) && key.includes(':'))
    const i = key.indexOf(':')
    const id = key.slice(0, i)
    const value = key.slice(i + 1)
    requireValid(id === 'todo' ? todos.has(value) : items.has(id) && date(value))
  }
  for (const row of data.items) validateRoutine(row, checks)
  for (const row of data.todos) {
    const { group = '', dateAssigned = false } = row
    requireValid(date(row.date) && string(group) && typeof dateAssigned === 'boolean')
    validateTime(row)
  }
  const { syncReceipts = [] } = data
  requireValid(Array.isArray(syncReceipts) && syncReceipts.length <= 64 &&
    syncReceipts.every(id => string(id) && id.length === 73 && id[36] === ':'))
  return data
}

export function prepare(data) {
  validate(data)
  const { items } = data
  const schema = items.some(row => row.keepFrom) ? 4
    : items.some(row => row.completedOn && Object.keys(row.completedOn).length) ? 3
    : items.some(({ schedule, interval, additional }) =>
      schedule || additional?.length || (interval && (interval.every !== 1 || interval.rest || interval.grouped))) ? 2 : 1
  return { ...data, schema }
}

export function upsert(data, type, row) {
  requireValid(type === 'items' || type === 'todos')
  const rows = [...data[type]]
  const index = rows.findIndex(old => old.id === row.id)
  const previous = rows[index]
  let checks = data.checks
  const edited = { ...row }
  if (previous && type === 'items') {
    // An open editor may predate another device's completion.
    for (const field of ['notes', 'counts', 'completedOn']) {
      if (Object.hasOwn(previous, field)) edited[field] = previous[field]
      else delete edited[field]
    }
  }
  if (previous && type === 'todos' && previous.date !== row.date) {
    checks = checks.filter(key => key !== 'todo:' + row.id)
  }
  rows[index < 0 ? rows.length : index] = edited
  return { ...data, [type]: rows, checks }
}

export function removeRow(data, type, id) {
  requireValid(type === 'items' || type === 'todos')
  const rows = data[type].filter(row => row.id !== id)
  const checks = data.checks.filter(key => type === 'todos' ? key !== 'todo:' + id : !key.startsWith(id + ':'))
  return { ...data, [type]: rows, checks }
}
