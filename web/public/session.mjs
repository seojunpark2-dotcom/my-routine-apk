import { prepare } from './model.mjs'

export async function connect(api, matchesOwner) {
  const owner = await api.owner()
  if (matchesOwner && !await matchesOwner(owner.permissionId)) {
    throw Error('기존 계정과 달라 기록을 열지 않았어요. 사용할 계정으로 새로 로그인해 주세요.')
  }
  let snapshot = await api.load()
  if (!snapshot) throw Error('동기화 파일이 없어요. Android 앱의 내정보에서 같은 계정으로 먼저 동기화해 주세요.')
  let busy = false
  async function change(operation) {
    if (busy) throw Error('앞선 동기화가 끝난 뒤 다시 시도해 주세요.')
    busy = true
    try {
      const next = await operation()
      if (next?.id !== snapshot.id) throw Error('연결한 파일이 변경됐어요. 다시 로그인해 주세요.')
      snapshot = next
    } finally {
      busy = false
    }
  }
  return {
    owner,
    get data() { return snapshot.data },
    get busy() { return busy },
    refresh: () => change(() => api.load()),
    write: data => change(() => api.save(snapshot,prepare(data)))
  }
}
