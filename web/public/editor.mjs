export function iso(date = new Date()) {
  return [String(date.getFullYear()).padStart(4, '0'), ...[date.getMonth()+1, date.getDate()].map(n=>String(n).padStart(2,'0'))].join('-')
}

export function shift(day, offset) {
  const date = new Date(day+'T12:00:00Z')
  date.setUTCDate(date.getUTCDate() + offset)
  return date.toISOString().slice(0,10)
}

export function repeatOption(row) {
  if (!row) return 'daily'
  const {repeat='weekly', mode='fixed', choice=0} = row
  if (row.additional?.length || row.interval) return 'custom'
  if (row.schedule) {
    const { dates, months, weeks, weekdays } = row.schedule
    return repeat === 'yearly' && !weeks.length && !weekdays &&
      dates.length === 1 && months.length === 1 &&
      dates[0] === Number(row.start?.slice(-2)) && months[0] === Number(row.start?.slice(5,7)) ? 'yearly' : 'custom'
  }
  if (mode === 'any') return repeat + '-any'
  if (repeat === 'yearly' || mode === 'week' || (repeat === 'monthly' && choice && choice !== Number(row.start?.slice(-2)))) return 'custom'
  return repeat
}

export function editRow(type, old, form, today) {
  const title = form.title.trim()
  if (!title) throw Error('제목을 입력해 주세요.')
  const time = old?.time?.slice(0,5) === form.time ? old.time : form.time
  const row = { ...(old || { id:crypto.randomUUID() }), title, time, memo:form.memo }
  if (!time) row.remind = false
  if (type === 'todos') {
    return { ...row, group:form.group.trim(), date:form.date,
      dateAssigned: old?.date === form.date ? old.dateAssigned ?? false : true }
  }

  if (form.end && form.end < form.date) throw Error('종료일은 시작일보다 빠를 수 없어요.')
  Object.assign(row,{ start:form.date, end:form.end, tag:form.group.trim(),
    color:Number(form.color), goal:Number(form.goal), status:form.status })
  const previous = repeatOption(old)
  if (previous === 'custom' && form.repeat !== previous) throw Error('맞춤 반복은 앱에서 변경해 주세요.')
  if (previous === 'custom' && form.date !== (old.start ?? '1970-01-01')) {
    throw Error('맞춤 반복의 시작일은 Android 앱에서 변경해 주세요.')
  }
  if (form.repeat !== 'custom' && (!old || previous !== form.repeat ||
    (old.start !== form.date && ['monthly','yearly'].includes(form.repeat)))) {
    delete row.schedule
    const [repeat,mode='fixed'] = form.repeat.split('-')
    Object.assign(row,{repeat, mode, days:127, choice:0})
    if (form.repeat === 'monthly') row.choice = Number(form.date.slice(-2))
    if (form.repeat === 'yearly') row.schedule = {
      months:[Number(form.date.slice(5,7))], dates:[Number(form.date.slice(-2))], weeks:[], weekdays:0
    }
  }
  if (form.repeat === 'weekly') {
    row.days = form.days.reduce((acc,bit)=>acc | bit,0)
    if (!row.days) throw Error('반복할 요일을 선택해 주세요.')
  }
  if (form.repeat !== 'custom') {
    if (form.keep && row.mode !== 'any') row.keepFrom ||= today
    else delete row.keepFrom
  }
  return row
}
