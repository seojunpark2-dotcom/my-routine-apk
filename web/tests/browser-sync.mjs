// Use a fresh ego-browser tab. Intercept same-tab navigation before leaving the site.
export async function verifyLogin(page,url='https://myrtn.vercel.app/') {
  try {
    await page.goto(url)
    await page.waitForFunction(()=>document.querySelector('#lists')?.childElementCount>0)
    await page.evaluate(()=>{
      navigation.addEventListener('navigate',event=>{
        const target=new URL(event.destination.url)
        if (target.origin!=='https://accounts.google.com') return
        event.preventDefault()
        const pending=JSON.parse(sessionStorage.getItem('routine:login'))
        window.correctState=target.pathname==='/o/oauth2/v2/auth' &&
          target.searchParams.get('state')===pending.state && target.searchParams.get('response_type')==='code'
      },{once:true})
    })
    await page.click('#login')
    await page.waitForFunction(()=>window.correctState===true,undefined,{timeout:5000})
    await page.evaluate(()=>{
      const {state}=JSON.parse(sessionStorage.getItem('routine:login'))
      location.assign('/?'+new URLSearchParams({state,error:'access_denied'}))
    })
    await page.waitForFunction(()=>!location.search && !sessionStorage.getItem('routine:login') &&
      document.querySelector('#notice')?.textContent.includes('취소') && !document.querySelector('#login').disabled)
  } finally {
    await page.close()
  }
}

// Pass two fresh ego-browser pages and the local web/public server URL.
// Only synthetic records are shared between tabs. No network access to Google.
export async function verifySync(a,b,url) {
  const origin = new URL(url).origin
  if (new URL(url).hostname !== '127.0.0.1') throw Error('Local test server only')
  const key = 'mock-drive-'+crypto.randomUUID()
  const find = async (page,name) => {
    const tree = await page.snapshot({scope:'full_page'})
    const line = tree.split('\n').find(l=>l.includes('button') && l.includes('"'+name+'"') && l.includes('@'))
    if (!line) throw Error('Missing button: '+name)
    return line.match(/@\d+/)[0]
  }
  const click = async (page,name)=>page.click(await find(page,name))
  try {
    for (const page of [a,b]) {
      function fixture({origin,key}) {
        if (location.origin!==origin) throw Error('Unexpected origin')
        localStorage[key] ??= JSON.stringify({v:1,data:{schema:1,items:[],todos:[],checks:[]}})
        sessionStorage.setItem('routine:login',JSON.stringify({state:'test',verifier:'x'.repeat(43),now:Date.now()}))
        window.mockRequests = 0
        window.fetch = async (path,req)=>{
          if (path==='/api/oauth') return Response.json({access_token:'mock'})
          window.mockRequests++
          const file = JSON.parse(localStorage[key])
          if (path.includes('/about?')) return Response.json({user:{emailAddress:'demo@example.test',permissionId:'test'}})
          if (path.includes('spaces=appDataFolder')) return Response.json({items:[{id:'test',etag:'v'+file.v}]})
          if (req.method==='PUT') {
            if (req.headers['If-Match']!=='v'+file.v) return new Response(null,{status:412})
            localStorage[key]=JSON.stringify({v:file.v+1,data:JSON.parse(req.body)})
            return Response.json({id:'test'})
          }
          if (path.endsWith('alt=media')) return Response.json(file.data)
          throw Error('Unexpected request')
        }
      }
      await page.cdp('Page.addScriptToEvaluateOnNewDocument',{
        source:'('+fixture.toString()+')('+JSON.stringify({origin,key})+')'
      })
      await page.goto(url+'?code=sample&state=test')
      await page.waitForFunction(()=>document.querySelector('#visitor').hidden)
    }
    await click(a,'할 일 추가')
    await a.fill('input[name=title]','교차 확인')
    await click(a,'저장')
    await find(a,'교차 확인 더보기')
    await click(b,'내정보')
    await click(b,'지금 동기화')
    await click(b,'홈')
    await find(b,'교차 확인 더보기')
    await click(a,'교차 확인 더보기')
    await a.fill('input[name=title]','수정 대기')
    await click(b,'교차 확인 완료')
    await find(b,'교차 확인 완료 취소')
    await a.evaluate(()=>{
      const before = window.mockRequests
      window.dispatchEvent(new Event('focus'))
      if (before !== window.mockRequests) throw Error('Unexpected refresh while editing')
    })
    await click(a,'저장')
    await a.waitForFunction(()=>document.querySelector('#editError').textContent.includes('다른 기기'))
    await a.evaluate(key=>{
      if (!document.querySelector('#editor').open || document.querySelector('input[name=title]').value!=='수정 대기' ||
        JSON.parse(localStorage[key]).data.todos[0].title!=='교차 확인') throw Error('Lost draft or stale write')
    },key)
    await click(a,'닫기')
    await click(a,'내정보')
    await click(a,'지금 동기화')
    await click(a,'홈')
    await find(a,'교차 확인 완료 취소')
  } finally {
    await a.evaluate(({origin,key})=>{if(location.origin===origin) localStorage.removeItem(key)}, {origin,key})
    await Promise.all([a.close(),b.close()])
  }
}
