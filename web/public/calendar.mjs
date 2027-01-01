// Android RepeatRule.kt uses LocalDate. Count whole UTC days to avoid DST and timezone shifts.
const DAY = 86400000
const EPOCH_WEEKDAY = 3 // 1970-01-01 was a Thursday, counting from Monday.
const dayOf = iso => Date.parse(iso) / DAY
const asDate = day => new Date(day * DAY)
const isoOf = day => asDate(day).toISOString().slice(0, 10)
const weekday = day => (asDate(day).getUTCDay() + 6) % 7
const monthDay = day => asDate(day).getUTCDate()
const monthOf = day => asDate(day).getUTCMonth() + 1
const monthEnd = day => new Date(asDate(day).setUTCMonth(monthOf(day), 0)).getUTCDate()
const repeatOf = rule => rule.repeat ?? 'weekly' // Legacy Drive records default to weekly.

function unit(rule, day) {
  switch (repeatOf(rule)) {
    case 'weekly': return Math.floor((day + EPOCH_WEEKDAY) / 7)
    case 'monthly': return asDate(day).getUTCFullYear() * 12 + monthOf(day) - 1
    case 'yearly': return asDate(day).getUTCFullYear()
    default: return day
  }
}

function unitStart(rule, index) {
  switch (repeatOf(rule)) {
    case 'weekly': return index * 7 - EPOCH_WEEKDAY
    case 'monthly': return new Date(0).setUTCFullYear(Math.floor(index / 12), index % 12, 1) / DAY
    case 'yearly': return new Date(0).setUTCFullYear(index, 0, 1) / DAY
    default: return index
  }
}

function skipped(rule, first, day) {
  const { every = 1, rest = 0, grouped } = rule.interval ?? {}
  if (grouped || (every === 1 && !rest)) return 0
  const phase = (unit(rule, day) - unit(rule, first)) % (every + rest)
  return rest ? Math.max(0, phase - every + 1) : phase
}

function matchesDay(rule, first, day) {
  const schedule = rule.schedule
  const date = monthDay(day)
  const week = Math.ceil(date / 7)
  const mask = 1 << weekday(day)
  if (schedule) {
    const { months, dates, weeks, weekdays } = schedule
    if (months.length && !months.includes(monthOf(day))) return false
    if (dates.length) return dates.includes(date) || (dates.includes(32) && date === monthEnd(day))
    if (!weeks.length) return true
    if (weekdays && !(mask & weekdays)) return false
    return weeks.includes(week) || (weeks.includes(5) && date > monthEnd(day) - 7)
  }
  if (rule.mode === 'any') return true
  switch (repeatOf(rule)) {
    case 'weekly': return !!(rule.days & mask)
    case 'monthly': return rule.mode === 'week' ? week === rule.choice : date === (rule.choice || monthDay(first))
    case 'yearly': return monthOf(day) === (rule.choice || monthOf(first))
    default: return true
  }
}

function selectedRule(rules, first, day) {
  let flexible
  for (const rule of rules) {
    if (skipped(rule, first, day) || !matchesDay(rule, first, day)) continue
    if (rule.mode !== 'any') return rule
    flexible ??= rule
  }
  return flexible
}

function lastDue(rules, first, day) {
  let latest = first - 1
  for (const rule of rules) {
    let cursor = day
    while (cursor > latest) {
      const skip = skipped(rule, first, cursor)
      if (skip) {
        cursor = unitStart(rule, unit(rule, cursor) - skip + 1) - 1
      } else if (matchesDay(rule, first, cursor)) {
        latest = cursor
        break
      } else if (repeatOf(rule) === 'yearly' && !rule.schedule?.months.includes(monthOf(cursor))) {
        cursor -= monthDay(cursor)
      } else {
        cursor--
      }
    }
  }
  return latest
}

// Inclusive start, exclusive end. The fourth and last week may overlap.
function period(rule, first, day) {
  if (rule.schedule) {
    const { weeks } = rule.schedule
    const last = monthEnd(day)
    const date = monthDay(day)
    const base = day - date + 1
    if (!weeks.length) return [base, base + last]
    const limit = weeks.includes(5) ? last - 7 : last
    if (date > limit) return [base + limit, base + last]
    const offset = Math.floor((date - 1) / 7) * 7
    return [base + offset, base + Math.min(offset + 7, limit)]
  }
  const size = rule.interval?.grouped ? rule.interval.every : 1
  const current = unit(rule, day)
  const anchor = current - (current - unit(rule, first)) % size
  return [unitStart(rule, anchor), unitStart(rule, anchor + size)]
}

function completionAnchor(rule, rules, first, day) {
  if (rule.mode !== 'any') return day
  const [start] = period(rule, first, day)
  if (rules.length === 1) return start
  // Preserve a partial first period unless another rule already owns its check.
  let cursor = Math.max(start, first)
  while (cursor < day) {
    const other = selectedRule(rules, first, cursor)
    if (other === rule) break
    cursor = other?.mode === 'any' ? period(other, first, cursor)[1] : cursor + 1
  }
  return cursor === first ? start : cursor
}

// Timeline cells show scheduled days regardless of other dates checked in this period.
export function scheduledAnchor(row, date) {
  const start = row.start ?? '1970-01-01'
  if ((row.status ?? 'active') !== 'active' || date < start || (row.end && date > row.end)) return null
  const first = dayOf(start), day = dayOf(date)
  const rules = [row, ...(row.additional ?? [])]
  const rule = selectedRule(rules, first, day)
  return rule ? isoOf(completionAnchor(rule, rules, first, day)) : null
}

export function actualDate(row, anchor) {
  const start = row.start ?? '1970-01-01'
  const day = row.completedOn?.[anchor] ?? anchor
  return day < start && scheduledAnchor({...row,status:'active'}, start) === day ? start : day
}

export function remainingDays(row, date) {
  const first = dayOf(row.start ?? '1970-01-01'), day = dayOf(date)
  const rule = row.additional?.length ? selectedRule([row, ...row.additional], first, day) : row
  if (!rule || (rule.schedule && rule.mode !== 'any')) return 0
  return period(rule, first, day)[1] - day - 1
}

function routineEntry(row, date, today, checks) {
  const start = row.start ?? '1970-01-01'
  if ((row.status ?? 'active') !== 'active' || date < start || (row.end && date > row.end)) return
  const first = dayOf(start)
  const day = dayOf(date)
  const rules = [row, ...(row.additional ?? [])]
  let due = day
  let rule = selectedRule(rules, first, day)
  if (!rule) {
    const carry = date === today && row.keepFrom && rules.every(r => r.mode !== 'any')
    const late = date < today && Object.values(row.completedOn ?? {}).includes(date)
    if (!carry && !late) return
    due = lastDue(rules, first, day)
    if (due < first || (carry && due < dayOf(row.keepFrom))) return
    rule = selectedRule(rules, first, due)
  }
  const anchor = isoOf(completionAnchor(rule, rules, first, due))
  const key = row.id + ':' + anchor
  const done = checks.has(key)
  const actual = row.completedOn?.[anchor] ?? (anchor < start ? start : anchor)
  if (done && date !== actual) return
  if (!done && due < day && date !== today) return
  const goal = rule.goal ?? 1
  const count = done ? goal : Math.min(row.counts?.[anchor] ?? 0, goal - 1)
  return { row, key, done, count, goal, due: isoOf(due), time: rule.time ?? '', flexible: rule.mode === 'any' }
}

export function dayRows(data, date, today) {
  const checks = new Set(data.checks)
  const todos = []
  for (const row of data.todos) {
    const key = 'todo:' + row.id
    const done = checks.has(key)
    const effective = !done && row.date < today ? today : row.date
    if (effective === date) todos.push({ row, key, done, time: row.time ?? '' })
  }
  const routines = data.items.map(row => routineEntry(row, date, today, checks)).filter(Boolean)
  const completedLast = (a, b) => Number(a.done) - Number(b.done)
  return { todos: todos.sort(completedLast), routines: routines.sort(completedLast) }
}

export function toggle(data, entry, date, requestedCount) {
  const { row, key, done } = entry
  const checks = new Set(data.checks)
  if (key.startsWith('todo:')) {
    if (done) checks.delete(key)
    else checks.add(key)
    const todos = done ? data.todos : data.todos.map(t => t.id === row.id ? { ...t, date } : t)
    return { ...data, todos, checks: [...checks] }
  }
  const count = requestedCount ?? (done ? 0 : entry.count + 1)
  if (!Number.isInteger(count) || count < 0 || count > entry.goal) throw new RangeError('진행 횟수를 확인하세요.')
  const anchor = key.split(':')[1]
  const complete = count === entry.goal
  if (complete) checks.add(key)
  else checks.delete(key)
  const items = data.items.map(item => {
    if (item.id !== row.id) return item
    const counts = { ...item.counts }
    const completedOn = { ...item.completedOn }
    if (count && !complete) counts[anchor] = count
    else delete counts[anchor]
    if (complete && date !== anchor) completedOn[anchor] = date
    else delete completedOn[anchor]
    return { ...item, counts, completedOn }
  })
  return { ...data, items, checks: [...checks] }
}

export function repeatLabel(row) {
  const repeat = repeatOf(row)
  const unit = { daily: '일', weekly: '주', monthly: '개월', yearly: '년' }[repeat]
  const { every = 1, rest = 0, grouped } = row.interval ?? {}
  let label = repeat === 'monthly' ? '매달' : '매' + unit
  if (grouped) label = '매 ' + every + unit + ' 중 아무때나'
  else if (rest) label = every + unit + ' 하고 ' + rest + unit + ' 쉬기'
  else if (every > 1) label = every + unit + '마다'
  const first = dayOf(row.start ?? '1970-01-01')
  const { months, dates, weeks, weekdays } = row.schedule ?? {}
  if (months?.length) label += ' ' + months.join(', ') + '월'
  if (dates?.length) label += ' ' + dates.map(d => d === 32 ? '말' : d).join(', ') + '일'
  if (weeks?.length) label += ' ' + weeks.map(w => w === 5 ? '마지막' : w + '번째').join(', ') + ' 주'
  const mask = weekdays || (repeat === 'weekly' && row.mode !== 'any' ? row.days : 0)
  if (mask) label += ' ' + [...'월화수목금토일'].filter((_, i) => mask & (1 << i)).join(', ')
  if (!row.schedule && row.mode !== 'any') {
    if (repeat === 'monthly') label += ' ' + (row.mode === 'week' ? row.choice + '번째 주' : (row.choice || monthDay(first)) + '일')
    if (repeat === 'yearly') label += ' ' + (row.choice || monthOf(first)) + '월'
  }
  if (row.additional?.length) label += ' 외 ' + row.additional.length + '개'
  return label
}
