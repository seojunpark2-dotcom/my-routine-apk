import { timeline } from './timeline.mjs'
import { openMonth } from './month.mjs'
import { actualDate, remainingDays, dayRows, toggle, repeatLabel } from './calendar.mjs'
import { prepare, upsert, removeRow } from './model.mjs'
import { editRow, repeatOption, shift, iso } from './editor.mjs'
import { connect } from './session.mjs'
import { drive } from './drive.mjs'

const $ = id => document.getElementById(id)
const form = $('form')
const fields = form.elements
const colors = 'ED5E40 2AB1E7 38A896 F7B600 EC8FB8 8E7BD5 9CDCCA B4C7FF F2B6D2 B8D99B CFB8F2 9DD9F4 F5D38B A2DED4 E6B4E8 C7DCA3 B9BDF5 F1BFAC 9BC6E5 DFD494 BDD2C4 E6AFC0 D597C0 E5470A 228753 F9C700 1954A2 D5BFDA E64313 3E53A0 299E8D F5C2AE'.split(' ')
const weekNames = '월화수목금토일'
const titles = {items:'루틴',todos:'할 일'}
const maxDay = '9999-12-31'
const minDay = '0001-01-01'
let session = {guest:true,data:{items:[],todos:[],checks:[],schema:1}}, editing, expired, signingIn = false
let today = iso(), selected = today, view = 'day'

function element(tag, text, className) {
  const node = document.createElement(tag)
  if (text !== undefined) node.textContent = text
  if (className) node.className = className
  return node
}
function icon(name) {
  const svg = document.createElementNS('http://www.w3.org/2000/svg','svg')
  svg.setAttribute('class','icon')
  svg.setAttribute('aria-hidden','true')
  if (name) {
    const use = document.createElementNS(svg.namespaceURI,'use')
    use.setAttribute('href','#'+name)
    svg.append(use)
  }
  return svg
}
function button(text, label, action, className) {
  const node = element('button',text,className)
  node.setAttribute('aria-label',label)
  node.onclick = action
  return node
}

function demo() {
  let data = {
    schema:1, checks:['water:'+today,'walk:'+today,'todo:post'],
    items:[['water','아침 물 한 잔','07:00',2],['walk','가볍게 산책하기','08:30',5],['book','책 10쪽 읽기','21:00',3]]
      .map(([id,title,time,color])=>({id,title,time,color,start:shift(today,-3),repeat:'daily',days:127})),
    todos:[['post','우편물 보내기','10:00'],['market','저녁 장보기','18:30'],['flowers','화분에 물 주기','']]
      .map(([id,title,time])=>({id,title,date:today,dateAssigned:true,time}))
  }
  enter({get data() { return data }, write:async next=>{ data=prepare(next) }})
}

function enter(next) {
  session = next
  expired = false
  $('visitor').hidden = true
  $('member').hidden = false
  $('trial').hidden = !!session.owner
  $('notice').textContent = ''
  $('identity').textContent = session.owner?.emailAddress ?? '체험 모드'
  view = 'day'
  $('logout').textContent = session.owner ? '로그아웃' : '체험 종료'
  $('sync').hidden = !session.owner
  $('sync').setAttribute('aria-label','지금 동기화')
  $('sync').querySelector('span').textContent = '지금 동기화'
  synced()
  render()
}

function login() {
  if (signingIn || session?.busy) return
  const oauth = window.google?.accounts?.oauth2
  const message = $('notice')
  if (!oauth) {
    message.textContent = 'Google 로그인을 불러오지 못했어요. 연결 상태를 확인하고 잠시 뒤 다시 눌러 주세요.'
    loadGoogle()
    return
  }
  message.textContent = 'Google 계정을 연결하고 있어요…'
  signingIn = true
  lock(true)
  const finish = error => {
    signingIn = false
    message.textContent = error || ''
    lock(false)
  }
  try {
    const client = oauth.initTokenClient({
      client_id:'578828384430-si4hgansfkupmmgfhgvlj4scmnfkm7ko.apps.googleusercontent.com',
      scope:'https://www.googleapis.com/auth/drive.appdata',
      include_granted_scopes:false,
      callback:async result=>{
        if (result.error || !result.access_token) return finish('Google 로그인을 완료하지 못했어요. Drive의 앱 데이터 접근을 허용해 주세요.')
        try {
          const next = await connect(drive(result.access_token), session?.owner?.permissionId)
          finish()
          enter(next)
        } catch (error) { finish(error.message) }
      },
      error_callback:()=>finish('로그인 창이 닫혔어요. 팝업을 허용하고 다시 시도해 주세요.')
    })
    client.requestAccessToken({prompt:'select_account'})
  } catch { finish('Google 로그인 창을 열 수 없어요. 브라우저에서 팝업을 허용해 주세요.') }
}

function loadGoogle() {
  if (document.getElementById('gis')) return
  const script = element('script')
  script.id = 'gis'
  script.src = 'https://accounts.google.com/gsi/client'
  script.onerror = () => script.remove()
  document.head.append(script)
}
function lock(locked) {
  for (const id of ['login','demo','sync','logout','save','remove','delete']) $(id).disabled = locked
  $('fab').disabled = locked
  $('lists').inert = locked
  $('form').inert = locked
  $('editor').oncancel = event => { if (locked) event.preventDefault() }
}
function synced() {
  $('syncStatus').textContent = session.owner ?
    '마지막 동기화 · ' + new Date().toLocaleTimeString('ko-KR',{hour:'2-digit',minute:'2-digit',second:'2-digit'}) :
    '체험 중 · 변경 내용은 이 탭에서만 보여요.'
}
function report(error) {
  const message = error.message
  $('notice').textContent = message + ' 내정보에서 동기화 상태를 확인해 주세요.'
  if ($('editor').open) $('editError').textContent = message
  if (error.code === 401) {
    expired = true
    $('sync').querySelector('span').textContent = '다시 로그인'
    $('sync').setAttribute('aria-label','다시 로그인')
  }
}
async function refresh(manual=false) {
  if (!session?.owner || session.busy || signingIn || document.querySelector('dialog[open]')) return
  if (expired) return manual && login()
  lock(true)
  if (manual) $('notice').textContent = '동기화 중…'
  try {
    const previous = session.data
    await session.refresh()
    $('notice').textContent = ''
    synced()
    if (manual || JSON.stringify(previous) !== JSON.stringify(session.data)) render()
  } catch (error) { report(error) }
  finally { lock(false) }
}
async function save(next) {
  if (session.busy || signingIn) return
  lock(true)
  $('syncStatus').textContent = '저장 중…'
  $('save').textContent = '저장 중…'
  try {
    await session.write(next)
    $('notice').textContent = ''
    $('editor').close()
    synced()
    render()
  } catch (error) {
    $('syncStatus').textContent = '저장 결과를 확인하지 못했어요. 다시 동기화해 주세요.'
    report(error)
  } finally {
    $('save').textContent = '저장'
    lock(false)
  }
}

function showInfo(id) {
  for (const section of $('info').querySelectorAll('section')) section.hidden = section.id !== id
  $('infoTitle').textContent = {display:'화면 설정',options:'루틴 및 할 일 설정',help:'사용 방법',privacy:'개인정보 처리방침'}[id]
  $('info').showModal()
}
document.querySelectorAll('[data-info]').forEach(node=>node.onclick=()=>showInfo(node.dataset.info))
document.querySelectorAll('[data-close]').forEach(node=>node.onclick=()=>node.closest('dialog').close())
$('logout').onclick = ()=>location.reload()
$('login').onclick = login
$('sync').onclick = ()=>refresh(true)
$('demo').onclick = demo
$('trial').onclick = ()=>go('profile')
$('notice').onclick = ()=>{ if (!signingIn) $('notice').textContent = '' }
$('notice').onkeydown = e=>{ if (['Enter',' '].includes(e.key)) $('notice').click() }
if (location.hostname === 'myrtn.vercel.app') loadGoogle()

function choose(date) {
  if (date?.length !== 10 || date < minDay || date > maxDay) return
  selected = date
  filter = ''
  render()
}
let expanded = true, layout = 0, grouping = 0, filter = ''
const weekday = day => (new Date(day+'T00:00:00Z').getUTCDay()+6)%7
const dayName = day => Number(day.slice(5,7))+'월 '+Number(day.slice(-2))+'일'
const prefix = () => selected === today ? '오늘의' : dayName(selected)
const startOfWeek = day => shift(day,-weekday(day))
const week = step => choose(shift(selected,step*7))
$('today').onclick = ()=>choose(iso())
$('jump').onclick = ()=>openMonth(selected,today,choose,fraction)
$('prev').onclick = ()=>week(-1)
$('next').onclick = ()=>week(1)
let gesture
$('days').onpointerdown = e=>{ gesture = e.clientX }
$('days').onpointerup = e=>{
  if (gesture != null && Math.abs(e.clientX-gesture)>45) week(e.clientX > gesture ? -1 : 1)
  gesture = null
}
$('days').onpointercancel = ()=>{ gesture = null }
$('layout').onclick = ()=>{
  layout = (layout+1)%4
  expanded = layout===0
  render()
}
function menu(title,actions) {
  $('menuTitle').textContent = title
  $('menuList').replaceChildren(...actions.map(([name,action])=>button(name,name,()=>{
    $('menu').close()
    action()
  })))
  $('menu').showModal()
}
$('group').onclick = ()=>menu('그룹 설정',['기본','태그','통합'].map((name,i)=>[
  (i===grouping?'✓  ':'')+'그룹: '+name,()=>{grouping=i;render()}
]))
function go(target) {
  view = target
  window.scrollTo(0,0)
  render()
}
document.querySelectorAll('[data-view]').forEach(tab=>tab.onclick=()=>go(tab.dataset.view))
$('fab').onclick = ()=>edit(view==='todos'?'todos':'items',null)
$('share').onclick = async()=>{
  const url = 'https://myrtn.vercel.app'
  try {
    if (navigator.share) await navigator.share({title:'나의 루틴',url})
    else {
      await navigator.clipboard.writeText(url)
      $('notice').textContent = '사이트 주소를 복사했어요.'
    }
  } catch(error) { if (error.name !== 'AbortError') $('notice').textContent = url }
}
function theme() {
  const value = $('theme').value
  const light = value === 'light' || value==='system' && matchMedia('(prefers-color-scheme:light)').matches
  document.documentElement.classList.toggle('light',light)
  document.querySelector('meta[name=theme-color]').content = light ? '#f4f5f7' : '#101314'
}
matchMedia('(prefers-color-scheme:light)').onchange = theme
$('theme').onchange = theme
for (const id of ['last','showTodos','hour24']) $(id).onchange = render

function fraction(day) {
  if (day>today) return 0
  const entries = dayRows(session.data,day,today)
  const all = entries.routines.filter(e=>day===today || !e.flexible || e.done)
  if ($('showTodos').checked) all.push(...entries.todos)
  return all.filter(e=>e.done).length / (all.length || 1)
}
function showDay() {
  $('heading').textContent = Number(selected.slice(0,4))+'년 '+Number(selected.slice(5,7))+'월'
  const current = startOfWeek(selected) === startOfWeek(today)
  $('today').hidden = current
  $('today').textContent = selected > today ? '‹ 오늘' : '오늘 ›'
  $('layout').hidden = $('group').hidden = !current
  $('layout').replaceChildren(icon(['tasks','tiles','grid','stack'][layout]))
  $('days').replaceChildren()
  for (let i = 0; i < 7; i++) {
    const day = shift(selected,i-weekday(selected))
    if (day.length !== 10 || day < minDay) continue
    const percent = Math.round(fraction(day)*100)+'%'
    const pick = button(weekNames[i],day+' 완료율 '+percent,()=>choose(day))
    const ring = element('b')
    ring.style.setProperty('--done',percent)
    ring.append(element('i',Number(day.slice(-2))))
    pick.append(ring)
    pick.setAttribute('aria-pressed',day === selected)
    if (day === today) pick.setAttribute('aria-current','date')
    if (day > today) pick.className='future'
    $('days').append(pick)
  }
}

function mark(entry) {
  if (session.busy || signingIn) return
  const day = entry.key.startsWith('todo:') ? iso() : selected
  if (entry.goal > 1 && !entry.done) {
    let count = entry.count+1
    const set = next=>{
      count=Math.max(0,Math.min(next,entry.goal))
      $('goalText').textContent='진행 횟수  '+count+' / '+entry.goal
    }
    set(count)
    $('goalTitle').textContent=entry.row.title
    $('minus').onclick=()=>set(count-1)
    $('increment').onclick=()=>set(count+1)
    $('reach').onclick=()=>set(entry.goal)
    $('goalSave').onclick=()=>{
      $('goalDialog').close()
      save(toggle(session.data,entry,day,count))
    }
    $('goalDialog').showModal()
  } else save(toggle(session.data,entry,day))
}
function rowMenu(row) {
  const change = status=>save(upsert(session.data,'items',{...row,status}))
  menu(row.title,[
    ['상세 보기',()=>edit('items',row)],
    ['진행 현황',()=>go('items')],
    ['수정하기',()=>edit('items',row)],
    ['잠시 쉬어가기',()=>change('paused')],
    ['루틴 끝내기',()=>change('ended')],
    ['삭제하기',()=>{edit('items',row);$('remove').click()}]
  ])
}
function listRow(type,entry) {
  const {row,done,goal,count} = entry
  const todo = type === 'todos'
  const tile = !todo && layout !== 0
  const node = element('div',undefined,'checkLine'+(done?' done':''))
  node.style.setProperty('--color',todo ? 'var(--orange)' : '#'+colors[row.color ?? 0])
  const action = done ? '완료 취소' : goal > 1 ? '진행 횟수 추가' : '완료'
  const check = button('',row.title+' '+action,()=>mark(entry),'toggle')
  check.setAttribute('aria-pressed',done)
  let badge = entry.time?.slice(0,5)
  if (badge && !$('hour24').checked) {
    const hour = Number(badge.slice(0,2))
    badge=(hour<12?'오전 ':'오후 ')+(hour%12||12)+badge.slice(2)
  }
  if (entry.flexible) {
    const days = remainingDays(row,selected)
    if (days>0) badge='D-'+days
  }
  if (goal>1) badge = count+'/'+goal + (badge?' · '+badge:'')
  if (!tile) check.append(icon(done?'check':null))
  else if (layout!==3) check.append(element('small',repeatLabel(row)+'  '+(badge||'')))
  check.append(element('span',row.title))
  if (badge && (!tile || layout===3)) check.append(element('small',badge))
  if (tile && layout===1) {
    const recorded = new Set(session.data.checks.filter(k=>k.startsWith(row.id+':')).map(k=>{
      const key = k.split(':')[1]
      return actualDate(row,key)
    }))
    check.append(element('div',Array.from({length:7},(_,i)=>recorded.has(shift(selected,i-weekday(selected)))?'✓':'×').join('   '),'marks'))
  }
  const more = button('',row.title+' 더보기',()=>todo ? edit(type,row) : rowMenu(row),'dots')
  more.append(icon('more'))
  node.append(check,more)
  return node
}
function heading(label,entries,collapsible) {
  const head = element(collapsible?'button':'h2',label,'listHead')
  head.append(element('span',entries.filter(e=>e.done).length+'/'+entries.length))
  if (collapsible) {
    head.append(icon('right'))
    head.setAttribute('aria-expanded',expanded)
    head.onclick = ()=>{expanded=!expanded;render()}
  }
  return head
}
function showTasks(entries) {
  const card = element('section',undefined,'list')
  card.append(heading('✅ '+prefix()+' 할 일',entries,true))
  if (expanded) {
    card.append(button('＋ 할 일 추가','할 일 추가',()=>edit('todos',null),'inlineAdd'))
    for (const entry of entries) card.append(listRow('todos',entry))
  }
  $('lists').append(card)
}
function showRoutines(entries) {
  if (!$('last').checked) {
    const order = new Map(session.data.items.map((r,i)=>[r.id,i]))
    entries.sort((a,b)=>order.get(a.row.id)-order.get(b.row.id))
  }
  const tags = [...new Set(entries.map(e=>e.row.tag).filter(Boolean))]
  const filters = [['','전체',()=>true],['open','미완료',e=>!e.done],['done','완료',e=>e.done],
    ...tags.map(tag=>['tag:'+tag,tag,e=>e.row.tag===tag])]
  if (!filters.some(([id])=>id===filter)) filter=''
  const panel = element('section',undefined,'routines')
  const chips = element('div',undefined,'filters')
  for (const [id,name,matches] of filters) {
    const label = name+' '+entries.filter(matches).length
    const chip = button(label,label,()=>{filter=id;render()})
    chip.setAttribute('aria-pressed',id===filter)
    chips.append(chip)
  }
  panel.append(chips)
  const title = '🔥 '+prefix()+' 루틴'
  const flexible = e=>e.flexible && remainingDays(e.row,selected)>0
  const groups = grouping===0 ?
    [['🗓️ 꼭 오늘이 아니어도 돼요',entries.filter(flexible)],[title,entries.filter(e=>!flexible(e))]] :
    grouping===1 ? [...tags,''].map(tag=>[tag || '태그 없음',entries.filter(e=>(e.row.tag||'')===tag)]) : [[title,entries]]
  const matches = filters.find(([id])=>id===filter)[2]
  for (const [name,all] of groups) {
    const rows = all.filter(matches)
    if (!rows.length) continue
    const list = element('div',undefined,'list'+(layout?' tiles mode'+layout:''))
    if (layout===2 || layout===1 && all.every(flexible)) list.classList.add('two')
    list.append(heading(name,all,false))
    for (const entry of rows) list.append(listRow('items',entry))
    panel.append(list)
  }
  if (!entries.length) panel.append(button('＋ 루틴 추가','새 루틴 추가',()=>edit('items',null),'empty'))
  else if (!entries.some(matches)) panel.append(element('p','해당하는 루틴이 없어요','empty'))
  $('lists').append(panel)
}
function tasksPage() {
  const container = element('section',undefined,'todoList')
  container.append(element('h1','할일목록'))
  const checked = new Set(session.data.checks)
  const groups = new Map()
  for (const row of session.data.todos) {
    const key = 'todo:'+row.id
    const done = checked.has(key)
    if (done && row.date!==today) continue
    const day = row.date<today ? today : row.date
    if (!groups.has(day)) groups.set(day,[])
    groups.get(day).push({row,key,done,time:row.time})
  }
  if (!groups.size) container.append(element('p','할 일이 없어요','empty'))
  for (const day of [...groups.keys()].sort()) {
    const label = (day===today?'오늘 · ':day.slice(0,4)+'년 ')+dayName(day)+' ('+weekNames[weekday(day)]+')'
    container.append(element('h2',label))
    for (const entry of groups.get(day).sort((a,b)=>Number(a.done)-Number(b.done))) container.append(listRow('todos',entry))
  }
  $('lists').append(container)
}
function render() {
  const profile = view==='profile'
  $('dayBar').hidden = view!=='day'
  $('profilePage').hidden = !profile
  $('homeSync').hidden = !session.guest || view!=='day'
  $(profile?'profileSync':'homeSync').append($('panel'))
  $('fab').hidden = profile
  $('fab').setAttribute('aria-label',view==='todos'?'할 일 추가':'루틴 추가')
  document.querySelectorAll('[data-view]').forEach(tab=>tab.setAttribute('aria-pressed',tab.dataset.view===view))
  $('lists').replaceChildren()
  $('lists').classList.remove('timeline')
  if (view==='day') {
    showDay()
    const entries = dayRows(session.data,selected,today)
    if ($('showTodos').checked) showTasks(entries.todos)
    showRoutines(entries.routines)
  } else if (view==='todos') tasksPage()
  else if (view==='items') timeline($('lists'),session.data,today,edit,colors)
}

function choice(name,value,label,checked,color) {
  const node = element('label')
  const input = element('input')
  input.name = name
  input.type = color ? 'radio' : 'checkbox'
  input.value = value
  input.checked = checked
  input.setAttribute('aria-label',label)
  if (color) node.style.setProperty('--color',color)
  node.append(input,element('span',color ? '' : label))
  return node
}
function repeatFields() {
  const value = fields.repeat.value
  $('weekdays').hidden = value !== 'weekly'
  $('keep').hidden = value === 'custom' || value.endsWith('-any')
  $('customNote').hidden = value !== 'custom'
}
fields.repeat.onchange = repeatFields
$('colors').onchange = e=>form.style.setProperty('--selected','#'+colors[e.target.value])
function edit(type,row) {
  if (session.busy || signingIn) return
  if (session.guest) {
    go('profile')
    $('notice').textContent = 'Google로 로그인하거나 예시로 둘러보기를 선택해 주세요.'
    return
  }
  $('editor').dataset.type = type
  editing = {type,row}
  form.reset()
  const routine = type === 'items'
  $('editTitle').textContent = titles[type]+(row?' 수정':' 추가')
  $('dateLabel').textContent = routine ? '시작일' : '날짜'
  $('groupLabel').textContent = routine ? '태그' : '그룹'
  $('rules').hidden = $('rules').disabled = !routine
  $('remove').hidden = !row
  $('editError').textContent = ''
  fields.namedItem('title').placeholder = routine ? '책 읽기, 5km 러닝 등' : '할 일을 입력하세요'
  fields.memo.placeholder = routine ? '메모를 입력하세요' : '할 일에 대한 메모를 추가해보세요.'
  fields.namedItem('title').value = row?.title ?? ''
  fields.date.readOnly = routine && repeatOption(row) === 'custom'
  fields.date.value = row ? (routine ? row.start ?? '1970-01-01' : row.date) : view === 'day' ? selected : today
  fields.time.value = row?.time?.slice(0,5) ?? ''
  fields.group.value = (routine ? row?.tag : row?.group) ?? ''
  fields.memo.value = row?.memo ?? ''
  if (routine) {
    fields.goal.value = row?.goal ?? 1
    fields.end.value = row?.end ?? ''
    fields.status.value = row?.status ?? 'active'
    fields.keep.checked = !!row?.keepFrom
    fields.repeat.value = repeatOption(row)
    fields.repeat.disabled = fields.repeat.value === 'custom'
    $('weekdays').replaceChildren(...[...weekNames].map((day,i)=>choice('days',1<<i,day,!!((row?.days ?? 127)&(1<<i)))))
    const selectedColor = row ? row.color ?? 0 : 1 + session.data.items.length % 5
    form.style.setProperty('--selected','#'+colors[selectedColor])
    const palette = ['주홍','하늘','청록','노랑','분홍','보라']
    if (selectedColor > 5) palette[selectedColor] = '기존 색상'
    $('colors').replaceChildren(...palette.flatMap((name,i)=>[choice('color',i,name,i===selectedColor,'#'+colors[i])]))
    repeatFields()
  }
  $('editor').showModal()
  $('editor').scrollTop = 0
}
form.onsubmit = event=>{
  event.preventDefault()
  try {
    const input = new FormData(form)
    const values = {...Object.fromEntries(input),days:input.getAll('days').map(Number),repeat:fields.repeat.value}
    const {type,row} = editing
    const next = editRow(type,row,values,iso())
    save(upsert(session.data,type,next))
  } catch (error) { $('editError').textContent = error.message }
}
$('remove').onclick = ()=>{
  $('warning').textContent = '‘'+editing.row.title+'’ 항목과 완료 기록이 함께 삭제돼요.' +
    (session.owner ? ' 연결한 다른 기기에도 반영돼요.' : '')
  $('confirm').showModal()
}
$('delete').onclick = ()=>{
  $('confirm').close()
  save(removeRow(session.data,editing.type,editing.row.id))
}
function clock() {
  const now = iso()
  if (now === today || document.querySelector('dialog[open]')) return
  if (selected === today) selected = now
  today = now
  render()
}
function resume() {
  if (document.hidden) return
  clock()
  refresh()
}
window.addEventListener('focus',resume)
document.addEventListener('visibilitychange',resume)
setInterval(resume,60000)
window.addEventListener('beforeunload',event=>{
  if (session?.busy && $('save').textContent === '저장 중…') {
    event.preventDefault()
    event.returnValue = true
  }
})
render()
