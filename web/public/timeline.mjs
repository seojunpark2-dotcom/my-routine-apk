import { actualDate, scheduledAnchor, repeatLabel } from './calendar.mjs'
import { shift } from './editor.mjs'

const labels = {active:'진행 중', upcoming:'진행예정', paused:'휴식 중', ended:'종료됨'}
const nextPeriod = {'1M':['1Y','연간 보기'], '1Y':['1W','주간 보기'], '1W':['1M','월간 보기']}
const mondayOffset = day => (new Date(day).getUTCDay()+6)%7

export function timelineStatus(row, today) {
  if (row.status === 'ended' || (row.end && row.end < today)) return 'ended'
  if (row.status === 'paused') return 'paused'
  return row.start > today ? 'upcoming' : 'active'
}

export function timelineDays(today, period) {
  if (period === '1M') {
    const first = today.slice(0,8)+'01'
    const leading = mondayOffset(first)
    const month = new Date(first)
    month.setUTCMonth(month.getUTCMonth()+1, 0)
    const end = leading + month.getUTCDate()
    return Array.from({length:Math.ceil(end/7)*7}, (_,i) =>
      i < leading || i >= end ? null : shift(first,i-leading))
  }
  const weeks = period === '1Y' ? 53 : period === '1W' ? 1 : 22
  const offset = mondayOffset(today)+(weeks-1)*7
  return Array.from({length:weeks*7}, (_,i) =>
    weeks > 1 && i > offset ? null : shift(today,i-offset))
}

export function timelineHistory({items, checks}, today) {
  const records = new Map(items.map(row => [row.id,new Set()]))
  const rows = new Map(items.map(row => [row.id,row]))
  const levels = new Map()
  const from = shift(today,-154)
  for (const key of checks) {
    const [id, anchor] = key.split(':')
    const row = rows.get(id)
    if (!row) continue
    const day = actualDate(row,anchor)
    records.get(id).add(day)
    if (day >= from && day <= today) levels.set(day,0)
  }
  for (const date of levels.keys()) {
    let done = 0, total = 0
    for (const row of items) {
      if (records.get(row.id).has(date)) { done++; total++ }
      else {
        const anchor = scheduledAnchor(row,date)
        if (anchor && (date === row.start || date === anchor)) total++
      }
    }
    levels.set(date,done/total)
  }
  return {records,levels}
}

function frequency(row) {
  if (row.additional?.length) return [row,...row.additional].map(rule =>
    repeatLabel({...rule,start:row.start,additional:[]})).join(' · ')
  if (row.interval || row.schedule) return repeatLabel(row)
  if ((row.repeat ?? 'weekly') === 'weekly' && row.mode !== 'any') {
    return ({31:'평일',96:'주말',127:'매일'})[row.days] ??
      [...'월화수목금토일'].filter((_,i)=>row.days & (1<<i)).join(', ')+'요일'
  }
  return repeatLabel(row).replace('매달','매월')
}

function el(tag, cls, text) {
  const node = document.createElement(tag)
  node.className = cls
  if (text !== undefined) node.textContent = text
  return node
}
function button(cls, text, click) {
  const node = el('button',cls,text)
  node.type = 'button'
  node.onclick = click
  return node
}

function grid(days, period, today, history, row) {
  const annual = period === '1Y'
  const heat = annual || !row
  const cells = el('span',heat ? annual ? 'tl-heat tl-year' : 'tl-heat' : 'tl-month')
  cells.setAttribute('role','img')
  const doneDates = []
  days.forEach((date,i) => {
    const cell = el('span','tl-cell')
    cells.append(cell)
    if (!date) return
    const scheduled = !row || scheduledAnchor(row,date) !== null
    const level = row ? Number(history.records.get(row.id).has(date)) : history.levels.get(date) ?? 0
    cell.classList.add(scheduled || level ? 'tl-on' : 'tl-off')
    if (scheduled && date === today) cell.classList.add('tl-today')
    if (level) {
      cell.style.setProperty('--level',level*100+'%')
      doneDates.push(date)
    }
    if (!heat) cell.textContent = period === '1W' ? '월화수목금토일'[i] : Number(date.slice(-2))
    if (annual && date.endsWith('-01')) {
      const label = new Date(date).toLocaleString('en',{month:'short',timeZone:'UTC'})
      const marker = el('span','tl-month-label',label)
      marker.style.left = 'calc('+Math.floor(i/7)+' * var(--step))'
      cells.append(marker)
    }
    cell.title = date+' · '+(row ? level ? '완료' : scheduled ? '미완료' : '일정 없음' : Math.round(level*100)+'%')
  })
  cells.setAttribute('aria-label',row ? doneDates.length ? '완료한 날 '+doneDates.join(', ') : '완료 기록 없음' : '최근 22주 루틴 완료 기록')
  return cells
}

export function timeline(container, data, today, edit, colors) {
  container.classList.add('timeline')
  const history = timelineHistory(data,today)
  let status = 'active', period = '1M', byTag = true
  const collapsed = new Set()
  const states = new Map(Object.keys(labels).map(key => [key,[]]))
  for (const row of data.items) states.get(timelineStatus(row,today)).push(row)
  const heading = el('div','tl-heading')
  const filters = el('div','tl-filters')
  const tabs = el('div','tl-tabs')
  const content = el('div','tl-content')
  const heat = el('div','tl-summary')
  heat.append(grid(timelineDays(today,'heat'), 'heat',today,history))
  const periodBtn = button('tl-period','',()=>{
    period = nextPeriod[period][0]
    render()
  })
  const groupBtn = button('tl-group','',null)
  groupBtn.setAttribute('aria-label','루틴 그룹')
  groupBtn.innerHTML = '<svg class="icon" aria-hidden="true"><use href="#groupIcon"/></svg>'
  const menu = el('div','tl-menu')
  menu.popover = 'auto'
  groupBtn.popoverTargetElement = menu
  for (const tagged of [true,false]) {
    const option = button('tl-option',tagged ? '그룹: 태그' : '그룹: 통합',()=>{
      byTag = tagged
      menu.hidePopover()
      render()
    })
    option.append(el('small','',tagged ? '태그별로 루틴을 모아보세요.' : '모든 루틴을 한눈에 볼 수 있어요.'))
    menu.append(option)
  }
  heading.append(el('h1','','타임라인'),periodBtn,groupBtn,menu)
  for (const [id,rows] of states) {
    const tab = button('tl-tab',labels[id]+' '+rows.length,()=>{ status=id; render() })
    tab.dataset.status = id
    tabs.append(tab)
  }
  const tags = el('dialog','tl-tags')
  tags.append(el('h2','','태그 관리'),button('tl-close','닫기',()=>tags.close()),
    el('p','','루틴을 선택해 태그를 변경하세요.'))
  for (const row of data.items) {
    const option = button('tl-option',row.title,()=>{ tags.close(); edit('items',row) })
    option.append(el('small','',row.tag || '태그 없음'))
    tags.append(option)
  }
  const tagBtn = button('tl-tag','태그 관리',()=>tags.showModal())
  tagBtn.hidden = !data.items.length
  filters.append(tabs,tagBtn)
  container.replaceChildren(heading,filters,heat,content,tags)

  function render() {
    periodBtn.replaceChildren(el('span','',period))
    periodBtn.setAttribute('aria-label',nextPeriod[period][1])
    for (const tab of tabs.children) tab.setAttribute('aria-pressed',tab.dataset.status === status)
    menu.children[0].setAttribute('aria-pressed',byTag)
    menu.children[1].setAttribute('aria-pressed',!byTag)
    const days = timelineDays(today, period)
    const groups = new Map()
    for (const row of states.get(status)) {
      const tag = byTag ? row.tag ?? '' : '전체 루틴'
      if (!groups.has(tag)) groups.set(tag,[])
      groups.get(tag).push(row)
    }
    content.replaceChildren()
    if (!groups.size) content.append(el('p','tl-empty',status === 'active' ?
      '루틴을 추가해 기록을 시작하세요' : labels[status]+' 루틴이 없어요'))
    for (const [tag, rows] of groups) {
      const panel = el('div','tl-panel')
      const cards = el('div',period === '1Y' ? 'tl-cards tl-wide' : 'tl-cards')
      const toggle = button('tl-toggle','',()=>{
        cards.hidden = !cards.hidden
        if (cards.hidden) collapsed.add(tag)
        else collapsed.delete(tag)
        toggle.setAttribute('aria-expanded',!cards.hidden)
      })
      cards.hidden = collapsed.has(tag)
      toggle.setAttribute('aria-expanded',!cards.hidden)
      toggle.append(el('span','',tag || '태그 없음'),el('small','',rows.length))
      panel.append(toggle,cards)
      content.append(panel)
      for (const row of rows) {
        const card = button('tl-card','',()=>edit('items',row))
        card.style.setProperty('--color','#'+colors[row.color ?? 0])
        card.append(el('small','',frequency(row)),el('strong','',row.title))
        const marks = grid(days,period,today,history,row)
        if (period === '1Y') {
          const scroll = el('span','tl-scroll')
          scroll.append(marks)
          card.append(scroll)
        } else card.append(marks)
        cards.append(card)
      }
    }
  }
  render()
}
