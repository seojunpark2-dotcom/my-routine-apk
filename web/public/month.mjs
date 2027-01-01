const days = '월화수목금토일'
const weekday = date => (date.getUTCDay() + 6) % 7

function add(parent, tag, className, text = '') {
  const node = document.createElement(tag)
  if (className) node.className = className
  node.textContent = text
  parent.append(node)
  return node
}

export function openMonth(selected, today, select, fraction) {
  const month = new Date(selected.slice(0, 7) + '-01T00:00:00Z')
  const dialog = add(document.body, 'dialog', 'monthPicker')
  dialog.setAttribute('aria-label', '날짜 선택')
  add(dialog, 'strong', '', '날짜 선택')
  const heading = add(dialog, 'div', 'monthHeading')
  heading.setAttribute('aria-live', 'polite')
  const bar = add(dialog, 'div', 'monthBar')
  const prev = add(bar, 'button')
  prev.setAttribute('aria-label', '이전 달')
  const jump = add(bar, 'select')
  jump.setAttribute('aria-label', '월 선택')
  const next = add(bar, 'button')
  next.setAttribute('aria-label', '다음 달')
  const labels = add(dialog, 'div', 'monthWeek')
  for (const day of days) add(labels, 'span', '', day)
  const grid = add(dialog, 'div', 'monthGrid')
  const actions = add(dialog, 'div', 'monthActions')
  add(actions, 'button', '', '취소').onclick = () => dialog.close()
  add(actions, 'button', '', '확인').onclick = () => {
    dialog.close()
    select(selected)
  }
  dialog.onclose = () => dialog.remove()

  function choose(day) {
    selected = day
    const date = new Date(day)
    heading.textContent = `${date.getUTCMonth()+1}월 ${date.getUTCDate()}일 (${days[weekday(date)]})`
    for (const button of grid.children) {
      button.setAttribute('aria-pressed', String(button.value === day))
    }
  }

  function draw(index) {
    month.setUTCMonth(index)
    const year = month.getUTCFullYear()
    const number = month.getUTCMonth()
    prev.disabled = year === 1 && number === 0
    next.disabled = year === 9999 && number === 11
    jump.replaceChildren()
    for (let n = 1; n <= 12; n++) add(jump, 'option', '', `${year}년 ${n}월`)
    jump.selectedIndex = number
    grid.replaceChildren()
    const date = new Date(month)
    while (date.getUTCMonth() === number) {
      const day = date.toISOString().slice(0, 10)
      const ratio = fraction(day)
      const button = add(grid, 'button', '', date.getUTCDate())
      if (date.getUTCDate() === 1) button.style.gridColumnStart = weekday(date) + 1
      button.value = day
      button.setAttribute('aria-label', `${year}년 ${number+1}월 ${date.getUTCDate()}일 ${days[weekday(date)]}요일, ${Math.round(ratio*100)}% 완료`)
      if (day === today) button.setAttribute('aria-current', 'date')
      if (ratio > 0) button.style.setProperty('--progress', ratio + 'turn')
      button.onclick = () => choose(day)
      date.setUTCDate(date.getUTCDate() + 1)
    }
    choose(selected)
  }

  prev.onclick = () => draw(month.getUTCMonth() - 1)
  next.onclick = () => draw(month.getUTCMonth() + 1)
  jump.onchange = () => draw(jump.selectedIndex)
  draw(month.getUTCMonth())
  dialog.showModal()
  grid.querySelector('[aria-pressed=true]').focus({ preventScroll: true })
}
