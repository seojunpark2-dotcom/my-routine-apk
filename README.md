[나의 루틴 웹 열기](https://myrtn.vercel.app) · [웹 브랜치 소스 ZIP 다운로드](https://github.com/seojunpark2-dotcom/my-routine-apk/archive/refs/heads/web-sync.zip) · [나의 루틴 1.10.0 APK 다운로드](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/download/v1.10.0-debug/my-routine-1.10.0.apk)

# 나의 루틴

오늘 할 일과 반복 루틴을 한 화면에서 확인하고 날짜별 기록을 돌아보는 Android 앱입니다. 로그인 없이도 쓸 수 있습니다. 광고와 인앱 결제는 없습니다.

## 웹에서 이어서 쓰기

1. 휴대폰에서 나의 루틴 1.10.0 이상을 열고 **내정보 → Google 계정 동기화**에서 먼저 동기화합니다. 기기에만 있는 기록도 옮기려면 첫 로그인 때 복사를 선택하세요.
2. [myrtn.vercel.app](https://myrtn.vercel.app)에서 **Google로 로그인**을 누르고 같은 계정의 앱 전용 데이터 접근을 허용합니다. 파일이 없거나 여러 개인 경우 웹에서는 새 파일을 만들거나 덮어쓰지 않습니다.
3. 홈에서 항목을 눌러 완료하거나 해제합니다. 점 세 개를 눌러 내용을 바꾸고, **＋**로 새 루틴을 추가합니다. 모든 루틴은 **타임라인**에서 상태별로 확인할 수 있습니다.
4. 저장할 때마다 Drive의 변경 여부를 확인합니다. 다른 기기에서 먼저 저장했다면 입력한 내용을 따로 복사한 뒤 **내정보 → 지금 동기화**로 최신 기록을 불러와 다시 수정합니다. 웹은 돌아왔을 때와 활성 탭에서 1분마다 갱신합니다. 앱에서는 자동 동기화를 켜거나 직접 동기화합니다.

브라우저의 현지 자정을 기준으로 표시하며 복합 반복 설정과 알림은 Android 앱에서 관리합니다. 웹은 온라인에서 동작합니다. 로그인은 같은 탭에서 진행하며 Vercel 함수가 Google 인증 코드를 교환합니다. 일정은 브라우저가 Google Drive와 직접 주고받습니다. 새로고침하면 다시 로그인해야 합니다. **예시로 둘러보기**에서 만든 기록은 저장되지 않습니다. 자세한 내용은 웹의 **내정보 → 개인정보 처리방침**에서 확인하세요.

웹 소스는 `web-sync` 브랜치에 있습니다. Node.js 24에서 `node --test web/tests/*.test.mjs`로 검사합니다. 로컬에서는 `python -m http.server 8080 --bind 127.0.0.1 --directory web/public`로 예시 화면을 확인할 수 있습니다. Google 로그인은 등록된 프로덕션 주소 전용입니다. Vercel의 프로젝트 루트는 `web`, 공개 폴더는 `public`입니다.

## 설치와 업데이트

Android에서 위 링크로 받은 APK를 열어 설치합니다. 기존 버전을 쓰고 있다면 앱을 지우지 말고 **업데이트**를 선택하세요. 기존 기록과 연결한 계정은 유지됩니다. 설치가 차단되면 파일을 연 앱의 설치 권한을 확인하세요.

## 화면별 사용법

- **홈**에서 날짜를 좌우로 넘기거나 월을 눌러 달력을 엽니다. 보기 버튼으로 체크리스트, 주간 카드, 두 열, 한 줄 보기를 바꿀 수 있습니다. 루틴마다 태그, 색상, 기간, 반복, 목표 횟수와 알림을 설정합니다.
- **할일목록**에서는 미완료 항목과 오늘 완료한 항목을 날짜별로 확인하고 상세 화면에서 일정을 바꿉니다. 홈과 같은 하루 종료 시각과 시간 표시 방식을 사용합니다.
- **타임라인**은 진행 상태와 태그로 루틴을 찾고 월·년·주 단위로 기록을 보여 줍니다. 카드를 열면 기간과 완료 기록, 날짜별 메모를 확인할 수 있습니다.
- **내정보**에서 화면, 날짜, 알림, 위젯 설정을 바꾸고 Google 동기화와 가져오기를 관리합니다.

## 목록 순서 바꾸기

홈에서 할 일이나 루틴의 제목을 길게 누르고 원하는 자리로 끌어다 놓으세요. 두 열 보기에서는 옆 칸으로도 옮길 수 있습니다. 짧게 누르면 기존처럼 완료 상태가 바뀝니다.

- 홈과 할일목록에서 오른쪽 **점 세 개(⋮)**를 길게 누르고 끌면 순서를 바꿀 수 있습니다. 짧게 누르면 할 일 상세 화면이나 루틴 메뉴가 열립니다.
- 홈에서 완료된 할 일은 미완료 할 일 아래로 부드럽게 이동합니다. 완료를 해제하면 직접 정했던 순서로 돌아옵니다. 할 일은 완료 상태가 같은 항목끼리 옮길 수 있습니다.
- 홈과 할일목록에서 같은 날짜에 보이는 할 일끼리 이동합니다. 날짜 자체를 바꾸려면 상세 화면을 사용하세요.
- 루틴은 같은 그룹 안에서 이동합니다. 필터로 숨긴 항목은 자리를 유지하며, 바꾼 순서는 다른 날짜의 같은 루틴에도 적용됩니다.
- 완료한 루틴을 아래로 보내는 설정을 켜면 완료와 미완료 안에서 각각 옮길 수 있습니다.
- Google 동기화를 쓰면 변경한 순서도 저장됩니다. 두 기기에서 같은 목록을 서로 다른 순서로 바꾸면 적용할 쪽을 선택합니다. 두 기기 모두 1.7.0 이상을 권장합니다.

## 다음 날의 목록

- 완료한 할 일과 루틴은 체크한 날에 기록합니다. 다음 날 홈 상단에서 전날을 선택하면 그날 완료한 항목이 체크된 채로 보입니다. 예정일에 놓쳐서 뒤늦게 체크했다면 실제로 체크한 날을 선택하세요.
- 미완료 할 일은 완료할 때까지 오늘 목록으로 넘어옵니다. 완료 다음 날부터는 오늘 목록과 할일목록, 위젯에서 빠지고 날짜별 기록에 남습니다. 이전 버전에서 이미 삭제된 할 일은 복원되지 않습니다.
- 루틴 추가·수정 화면의 **완료할 때까지 유지**는 기존 루틴과 새 루틴 모두 기본으로 꺼져 있습니다. 토요일로 지정한 루틴은 체크 여부와 관계없이 토요일에만 보입니다. 매일 루틴은 매일 보이고 주말 루틴은 토요일과 일요일에 각각 나타납니다.
- 유지가 꺼져 있으면 이전 버전에서 예정일을 지나 체크한 항목도 오늘의 루틴과 위젯에서 숨깁니다. 실제 완료 날짜는 타임라인에 남습니다.
- 이 스위치를 켜면 켠 날부터 예정일에 놓친 루틴이 오늘 목록과 위젯에 한 번씩만 표시됩니다. 토요일에 놓친 루틴을 수요일에 완료하면 수요일에는 체크된 채로 보이고 목요일부터 숨겨졌다가 다음 토요일에 다시 나타납니다. 스위치를 켜기 전 일정은 이월하지 않습니다.
- 주중·월중·연중 아무때나가 포함된 루틴에는 유지 스위치가 없습니다. 기간 안에 목표를 채울 때까지 매일 표시하고 완료한 다음 날부터 숨깁니다. 각각 월요일, 매월 1일, 매년 1월 1일에 체크가 풀려 다시 보입니다. 맞춤 간격을 지정했다면 해당 간격을 따릅니다.
- 하루는 내정보에서 설정한 하루 종료 시각에 바뀝니다. 과거 버전이 주기 시작일만 기록한 경우 실제 완료일을 복원할 수 없어 기존 기록일을 사용합니다. 루틴별 유지 설정을 동기화하려면 모든 기기를 1.10.0 이상으로 업데이트하세요.

## 할 일 입력과 루틴 추가

- 홈에서 **＋ 할 일 추가**를 눌러 그 자리에서 입력하고 키보드의 **완료**를 누릅니다. 기존 **할일목록** 탭도 그대로 사용할 수 있습니다.
- 새 루틴은 제목을 입력하면 상단에 저장 버튼이 나타납니다. 뒤로가면 작성 중인 새 루틴을 저장하지 않고 닫습니다. 기존 루틴을 편집할 때는 변경 내용을 버릴지 확인합니다.
- 주·월·년은 각 기간 중 아무 때나 1회로 시작합니다. 월별로 날짜와 말일을 함께 고르거나, 매년 특정 달의 첫 번째와 마지막 주에 요일을 지정할 수 있습니다.
- 달력 아이콘에서 간격을 설정합니다. **반복 주기 추가**를 누르면 같은 루틴에 주기가 하나 더 생깁니다. 주기 제목을 옆으로 밀어 삭제합니다. 날짜가 겹칠 때는 고정 일정이 우선하며 같은 날은 한 번만 완료됩니다.
- 새 루틴에는 보라·청록·노랑·분홍·하늘색 중 가장 적게 사용한 색을 배정하고 동률이면 무작위로 고릅니다. 제목 오른쪽 색상 원에서 테마와 색을 고른 뒤 **확인**을 누르면 편집 화면에 반영됩니다.
- 홈에서 직접 완료를 누르면 해당 색으로 짧은 색종이 효과가 나타납니다. 완료 취소에는 색종이가 없고, 완료한 루틴을 뒤로 보내는 설정은 그대로 적용됩니다. 타임라인 상단은 날짜별로 완료한 비율에 따라 색의 농도가 달라집니다.

## 홈 화면 위젯

Android 홈 화면의 빈 곳을 길게 누른 뒤 **위젯 → 나의 루틴**에서 **루틴**과 **할 일**을 각각 추가합니다. 기존에 추가한 나의 루틴 위젯은 할 일 목록으로 유지됩니다.

- 왼쪽 **원형 체크박스**를 누르면 완료되고 다시 누르면 해제됩니다. 여러 번 수행하는 루틴은 한 번에 목표 달성으로 표시합니다. 부분 진행은 앱에서 입력할 수 있습니다.
- 완료한 할 일은 미완료 항목 아래로 이동하고, 해제하면 원래 순서로 돌아옵니다. 루틴은 **완료한 루틴 뒤로 보내기** 설정을 따릅니다. 직접 정한 순서는 유지됩니다.
- 위젯에서 할 일이나 루틴을 완료하면 누른 체크박스에서 같은 색의 종이 조각이 퍼집니다. 체크를 해제할 때는 나타나지 않습니다.
- 할 일 위젯의 **＋**를 누르면 오늘의 할 일 입력란이 열립니다.
- 그 외의 영역은 오늘의 홈을 엽니다. 제목, 항목 이름, 시간이나 빈 공간을 눌러도 완료 상태가 바뀌지 않습니다.
- 목록은 스크롤할 수 있습니다. **내정보**에서 위젯 테마를 선택할 수 있습니다. 홈 화면에 항목 이름이 표시되므로 기기를 공유할 때는 노출 범위를 확인하세요.
- 위젯에서 체크한 결과는 기기에 저장되고 앱이 열리면 기존 자동 동기화 설정에 따라 연결된 계정에 반영됩니다. 기기 절전 상태에 따라 날짜 변경 직후 표시가 늦어질 수 있습니다.

## 두 기기에서 같은 기록 사용하기

복수 날짜, 맞춤 반복 또는 여러 주기가 있는 루틴은 새 형식으로 저장합니다. 구버전 앱은 이 형식을 읽을 수 없으니 동기화하는 기기를 모두 1.5.0 이상으로 업데이트하세요. 새로 추가된 색상 테마는 1.6.0 이상에서 읽을 수 있으므로 사용하기 전에 모든 기기를 1.6.0 이상으로 업데이트하세요.

1. 첫 기기의 **내정보**에서 Google 계정을 선택합니다. 이 기기에 있던 기록도 옮기려면 처음 연결할 때 **이 기기의 로그인 전 기록도 복사**를 체크하세요. 기본값은 꺼져 있습니다.
2. Drive 권한을 허용한 후 동기화가 끝났는지 확인합니다. 다른 기기에서 같은 Google 계정을 선택합니다. 각 사용자의 데이터는 해당 사용자의 Google Drive 앱 전용 공간에 저장되며 그 계정의 저장 용량을 사용합니다.
3. 자동 동기화는 앱이 열리거나 기록이 바뀔 때 실행됩니다. 앱이 닫힌 동안 실시간으로 계속 실행되지는 않습니다. 두 기기에서 같은 항목을 다르게 바꿨다면 수동 동기화에서 충돌한 항목에 적용할 쪽을 고릅니다.
4. 로그아웃하면 로그인 전 기록으로 돌아갑니다. 로그인했던 계정의 기록은 이 기기에 따로 남습니다. 동기화 직전 기록을 복원하면 자동 동기화가 꺼집니다.

동기화 대상은 루틴과 할 일, 완료 내역, 메모입니다. 기기별 화면과 알림 설정은 공유하지 않습니다. Drive 권한은 `drive.appdata`로 제한하며 동기화 파일은 최대 8 MiB입니다. Drive 용량 부족, 권한 철회, 네트워크 오류가 표시되면 원인을 해결하고 다시 동기화하세요. 앱에서 저장공간을 구매하거나 결제를 신청하는 기능은 없습니다.

[개인정보 처리방침 원문](PRIVACY.md)도 확인할 수 있습니다.

## 오늘의 루틴 기록 가져오기

**내정보 → 오늘의 루틴 가져오기**에서 제목을 한 줄에 하나씩 붙여넣거나 전송 파일을 선택합니다. UTF-8 JSON 파일은 최대 5 MiB까지 읽습니다. 미리보기에서 중복을 확인하고 필요한 항목만 골라 추가하세요.

전송 파일을 만들려면 PC와 Phone Harness에 연결한 Android 실물폰이 필요합니다. 오늘의 루틴 타임라인에서 태그별 보기, 1M, 진행 중, 맨 위 상태를 맞추고 오늘 홈 체크리스트의 할 일을 펼쳐 두세요. PowerShell에서 새 파일 경로를 지정하고 실행합니다.

```powershell
$env:PHONE_HARNESS_PLATFORM = "android"
$env:ROUTINE_EXPORT = Join-Path $HOME "my-routine-transfer.json"
$env:ROUTINE_DETAILS = "1"
$OutputEncoding = [Text.UTF8Encoding]::new($false)
Get-Content -Raw -Encoding utf8 tools/today_export.py | phone-harness
```

화면이 바뀌는 동안 휴대폰을 조작하지 마세요. 출력된 건수를 실제 목록과 대조하고 파일을 본인 휴대폰으로 복사하세요. 전송 파일은 제목과 기간 등 개인 정보가 든 평문이므로 공개 저장소에 올리지 마세요.

도구는 오늘 홈에 펼쳐진 할 일과 타임라인에서 읽을 수 있는 루틴을 대상으로 합니다. 제목, 지원하는 반복 형태, 태그, 읽을 수 있는 진행 기간과 상태를 옮깁니다. 원본의 전체 완료 이력, 알림, 목표, 상세 메모는 자동으로 복원되지 않습니다. 일부만 완료한 할 일은 완료 여부를 확인해 주세요. 기간을 읽을 수 없으면 시작일은 오늘로 표시됩니다.

Windows에서는 색상 띠를 확인하기 위해 타임라인 화면을 임시로 캡처합니다. 인식한 색상 번호만 전송 파일에 남깁니다. 캡처를 생략하려면 실행 전에 `$env:ROUTINE_COLORS = "0"`을 설정하세요. 이미 가져온 루틴은 새로 만든 파일을 열고 **색상만 변경**을 누르면 동일한 ID를 가진 기본 주황색 루틴만 바꿀 수 있습니다. 직접 고른 주황색도 포함될 수 있으니 확인 목록을 검토하세요. 완료 기록과 메모는 그대로 유지됩니다.

### 미래 할 일을 날짜별로 가져오기

오늘 이후의 할 일은 별도 파일로 보냅니다. 오늘의 루틴에서 한국어, **월요일 시작**, 체크리스트 보기로 맞추고 오늘의 할 일 목록을 펼쳐 두세요. 아래 예시는 휴대폰의 내일부터 2027년 12월 31일까지를 확인합니다. 종료일은 원하는 날짜로 변경할 수 있습니다.

```powershell
$env:PHONE_HARNESS_PLATFORM = "android"
$env:ROUTINE_EXPORT = Join-Path $HOME "my-routine-future.json"
$env:ROUTINE_FUTURE_UNTIL = "2027-12-31"
$OutputEncoding = [Text.UTF8Encoding]::new($false)
Get-Content -Raw -Encoding utf8 tools/today_export.py | phone-harness
Remove-Item Env:ROUTINE_FUTURE_UNTIL
```

- 도구는 한 번에 하루씩 선택합니다. 휴대폰의 달력, 요일, 할 일 제목의 월·일과 건수를 함께 확인합니다. 1년을 확인하는 데 수십 분이 걸릴 수 있습니다.
- 한 화면에서 제목을 온전히 읽을 수 있는 미완료 할 일이 대상입니다. 날짜, 보이는 제목과 건수를 확인할 수 없거나 완료 항목이 섞여 있으면 멈춥니다. 마지막으로 확인한 날짜까지의 결과만 저장하므로 출력된 마지막 날짜와 종료일이 같은지 확인하세요.
- 중간에 멈추면 다음으로 읽을 날짜가 포함된 주를 직접 열고 위 명령에서 새 파일명을 사용하세요. 실행 전에 `$env:ROUTINE_FUTURE_FROM`에 이어 읽을 첫날을 `YYYY-MM-DD`로 지정합니다. 작업을 마치면 해당 환경 변수도 지우세요.
- **내정보 → 오늘의 루틴 가져오기 → JSON 파일 선택**에서 파일을 열어 건수와 날짜를 대조하고 가져오기를 누르세요. 내용이 같은 할 일도 날짜가 다르면 각각 저장됩니다. 같은 날짜에 내용이 완전히 같은 항목은 하나로 합쳐질 수 있습니다. 알림, 시간, 그룹과 상세 메모는 별도로 확인하세요.

## 배포 이력

### 1.10.0

2027-01-01에 게시한 MINOR 업데이트입니다. 루틴별 **완료할 때까지 유지** 설정을 추가했습니다. 기존 루틴과 새 루틴 모두 기본 꺼짐이며, 주기 중 아무때나 루틴은 이 설정을 사용하지 않습니다. 완료한 할 일과 루틴은 홈에서 실제 체크한 날짜를 선택해 다시 볼 수 있습니다.

- `com.example.myroutine` · versionCode 15 · 1.9.0과 같은 서명입니다. [소스 커밋](https://github.com/seojunpark2-dotcom/my-routine-apk/commit/b1d7f40ff4b19eb36dc596fe2d93be3d57444854)에서 빌드했습니다.
- **여러 기기에서 동기화한다면 모두 1.10.0 이상으로 업데이트하세요.** 1.9.0은 지난 날짜의 완료 할 일을 자동 삭제할 수 있습니다.
- JVM 177건과 Python 35건이 통과했습니다. Android Lint 오류 0건, 경고 36건입니다. 실물폰에서 요일별 표시와 스위치를 확인하고, 별도 테스트 앱에서 날짜 전환 후 앱을 재시작해 전날의 완료 기록을 확인했습니다. 두 기기 간 실제 동기화는 시험하지 않았습니다.
- [1.10.0 릴리스와 체크섬](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/tag/v1.10.0-debug) · [1.10.0 한글 파일명 ZIP](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/download/v1.10.0-debug/my-routine-1.10.0.zip)
- 실물폰 설치본과 GitHub에서 다시 내려받은 APK의 SHA256은 `804e568116852cfc81614a60293397c076a001064ccf60aaee21caf04ef241bb`로 일치합니다.

### 1.9.0

2027-01-01에 게시한 MINOR 업데이트입니다. 할 일 점 세 개로 순서를 바꾸고, 미완료 루틴을 이월하는 기능을 추가했습니다. 완료 당일에는 체크를 유지하고 다음 날부터 할 일은 삭제하며 루틴은 다음 주기에 다시 표시합니다.

- `com.example.myroutine` · versionCode 14 · 1.8.2와 같은 서명입니다. [소스 커밋](https://github.com/seojunpark2-dotcom/my-routine-apk/commit/304a35e69c6bca31577e830b59f5db18ee9f9648)에서 빌드했습니다.
- JVM 167건과 Python 35건이 통과했습니다. Android Lint 오류 0건, 경고 36건입니다. Android 17 실물폰에 별도 테스트 앱으로 드래그·완료·해제·날짜 전환·재실행을 확인하고 기존 앱의 업데이트 설치 및 실행도 확인했습니다. 실제 두 기기 간 동기화는 검증하지 않았습니다.
- [1.9.0 APK와 체크섬](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/tag/v1.9.0-debug), [한글 파일명 ZIP](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/download/v1.9.0-debug/my-routine-1.9.0.zip)을 다시 내려받아 원본과 대조했습니다. README 상단 링크로 받은 APK도 일치했습니다.
- `my-routine-1.9.0.apk` SHA256은 `1d178fdbbd1039c0e1cff58b94855431f7122c9ebac7d63d50bc271013fc53d5`입니다.

### 1.8.2

2026-12-31에 게시한 PATCH 업데이트입니다. 루틴과 할 일 위젯에서 체크박스를 누르면 그 자리에서 종이 조각 26개가 약 0.66초 동안 퍼졌다가 사라집니다. 루틴은 지정한 색, 할 일은 주황색을 사용합니다. 체크를 해제할 때는 효과가 나타나지 않습니다. 위젯 가장자리에서는 일부 조각이 잘릴 수 있고, 조각이 회전하고 뒤집히는 속도는 앱과 조금 다릅니다.

- `com.example.myroutine` · versionCode 13 · 1.8.1과 같은 서명입니다. [소스 커밋](https://github.com/seojunpark2-dotcom/my-routine-apk/commit/3d0ed6d795ffec1d20e7939288bf0b3102a95b01)에서 빌드했습니다.
- JVM 테스트 151건과 Python 테스트 35건이 통과했습니다. Android Lint 오류 0건, 경고 40건입니다. 삼성 실물폰에서 예시 데이터로 두 위젯의 완료와 해제, 정렬을 끈 루틴, 빠른 연속 입력, 할 일 104개가 있는 목록을 확인했습니다. 다른 런처와 API 26~30은 실기기에서 검증하지 않았습니다.
- [릴리스의 APK와 체크섬](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/tag/v1.8.2-debug)을 내려받아 확인했습니다. [한글 파일명 ZIP](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/download/v1.8.2-debug/my-routine-1.8.2.zip) 안의 `나의 루틴 - 1.8.2.apk`도 직접 다운로드 파일과 동일합니다.
- `my-routine-1.8.2.apk` SHA256은 `7b8bc1a76c758c6e221168f884168c3c9438e9702bec5fa0b687b7c331070bb3`입니다.

### 1.8.1

2026-12-31에 게시한 PATCH 업데이트입니다. 할 일 위젯의 정렬을 홈과 맞췄습니다. 두 위젯에서 체크와 해제로 순서가 바뀌면 항목이 홈과 같은 0.25초 곡선을 따라 이동합니다. 움직이는 동안 같은 자리를 다시 눌러도 다른 항목이 완료되지 않도록 했습니다.

- `com.example.myroutine` · versionCode 12 · 1.8.0과 같은 서명입니다. [소스 커밋](https://github.com/seojunpark2-dotcom/my-routine-apk/commit/e84e7e5861010cd17c52072cfe42ce34dde0e0fe)에서 빌드했습니다.
- JVM 테스트 146건과 Python 테스트 35건이 통과했습니다. Android Lint 오류 0건, 경고 39건입니다. 삼성 실물폰에서 예시 데이터로 두 위젯의 양방향 이동, 할 일의 빠른 연속 입력, 104개 할 일 목록의 스크롤과 위치 복귀를 확인했습니다. 다른 런처와 API 26~30은 실기기에서 검증하지 않았습니다.
- [릴리스의 APK와 체크섬](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/tag/v1.8.1-debug)을 내려받아 확인했습니다. [한글 파일명 ZIP](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/download/v1.8.1-debug/my-routine-1.8.1.zip) 안의 `나의 루틴 - 1.8.1.apk`도 직접 다운로드 파일과 동일합니다.
- `my-routine-1.8.1.apk` SHA256은 `28a436946df7f8097e62e2c0d0bf0abab47d90bec55e6edd53a968a3ac0a836b`입니다.

### 1.8.0

2026-12-31에 게시한 MINOR 업데이트입니다. 루틴과 할 일 위젯의 왼쪽 체크박스에서 완료와 해제를 할 수 있습니다. 할 일 위젯의 **＋**는 오늘의 할 일 입력란을 열고, 나머지 영역은 오늘의 홈을 엽니다. 수정하던 내용이 있을 때는 편집을 계속할지 먼저 묻습니다.

- `com.example.myroutine` · versionCode 11 · 1.7.1과 같은 서명입니다. [소스 커밋](https://github.com/seojunpark2-dotcom/my-routine-apk/commit/d69334d8d46bdac1b8be077455e5717b1c99221f)에서 빌드했습니다.
- JVM 테스트 141건과 Python 테스트 35건이 통과했습니다. Android Lint 오류 0건, 경고 39건입니다. 삼성 실물폰에서 예시 데이터로 두 위젯의 체크와 해제, 홈 이동, ＋로 할 일 추가, 상세 화면과 시간 선택창에서 홈 복귀, 편집 중인 내용 보호를 확인했습니다. 다른 런처와 Android API 26~30의 목록 표시 경로는 실기기에서 검증하지 않았습니다.
- [릴리스의 APK와 체크섬](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/tag/v1.8.0-debug)을 내려받아 확인했습니다. [한글 파일명 ZIP](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/download/v1.8.0-debug/my-routine-1.8.0.zip) 안의 `나의 루틴 - 1.8.0.apk`도 직접 다운로드 파일과 동일합니다.
- `my-routine-1.8.0.apk` SHA256은 `bad554e9f7d1888904884c02e5abd9c8ecd2eddcdc33104a58060a83005f6eda`입니다.

### 1.7.1

2026-12-31에 게시한 PATCH 업데이트입니다. 루틴의 더보기 영역에서 순서 변경이 시작되지 않던 문제를 고쳤습니다. 홈에서 완료와 해제로 항목 위치가 달라질 때 약 0.25초 동안 부드럽게 움직입니다.

- `com.example.myroutine` · versionCode 10 · 1.7.0과 같은 서명입니다. [소스 커밋](https://github.com/seojunpark2-dotcom/my-routine-apk/commit/dd660bd0d7c59511f815d9aaed57d10f8d6d8913)에서 빌드했습니다.
- JVM 테스트 137건과 Python 테스트 35건이 통과했습니다. Android Lint 오류 0건, 경고 40건입니다. 실물폰에서 목록과 두 열 카드의 더보기 드래그, 짧은 탭, 체크와 해제 후 위치 복원을 확인했습니다. 이미 움직이는 행에서 길게 누르기를 시작하는 예외는 단위 테스트로 검증했습니다.
- [릴리스의 APK와 체크섬](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/tag/v1.7.1-debug)을 내려받아 확인했습니다. [한글 파일명 ZIP](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/download/v1.7.1-debug/my-routine-1.7.1.zip) 안의 `나의 루틴 - 1.7.1.apk`도 직접 다운로드 파일과 동일합니다.
- `my-routine-1.7.1.apk` SHA256은 `cd92093509878f1fe6448b5031cc7ab04611aa7e85ad7830c44de132384731e9`입니다.

### 1.7.0

2026-12-31에 게시한 MINOR 업데이트입니다. 홈과 할일목록에서 항목을 길게 누른 뒤 끌어다 놓으면 순서가 바뀝니다. 끌던 중 화면을 닫으면 저장하지 않습니다. 다른 기기에서 추가한 항목과 바꾼 순서를 함께 병합합니다.

- `com.example.myroutine` · versionCode 9 · 1.6.0과 같은 서명입니다. [소스 커밋](https://github.com/seojunpark2-dotcom/my-routine-apk/commit/c54299a7d73fec9e59ce93e2fd1917db482a399a)에서 빌드했습니다.
- JVM 테스트 131건과 Python 테스트 35건이 통과했습니다. Android Lint 오류 0건, 경고 40건입니다. 실물폰에서 두 열 보기, 제목 길이가 다른 카드, 할 일 60개 목록의 자동 스크롤, 취소와 재실행을 확인했습니다. 두 기기의 동시 변경은 병합 함수 테스트로 확인했습니다.
- [릴리스의 APK와 체크섬](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/tag/v1.7.0-debug)을 내려받아 대조했습니다. [한글 파일명 ZIP](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/download/v1.7.0-debug/my-routine-1.7.0.zip) 안의 `나의 루틴 - 1.7.0.apk`도 직접 다운로드 파일과 동일합니다.
- APK SHA256은 `59595b68973d354ece8478c0f766f60670208e536ee07b451c799cfbd99bc321`입니다.

### 1.6.0

2026-12-31에 게시한 MINOR 업데이트입니다. 홈 체크 색상과 완료 효과, 타임라인의 날짜별 농도와 간격을 조정하고 색상 선택 테마를 추가했습니다. 기존 기본색 루틴을 ID로 대조해 색상만 바꾸거나 미래 날짜의 미완료 할 일을 따로 가져올 수 있습니다.

- `com.example.myroutine` · versionCode 8 · 1.5.0과 같은 서명입니다. [소스 커밋](https://github.com/seojunpark2-dotcom/my-routine-apk/commit/3f33a8e0eb5ed69456ff9e6acb541c8e6ed6536b)에서 빌드했습니다.
- JVM 테스트 111건과 Python 테스트 35건이 통과했습니다. Android Lint 오류 0건, 경고 40건입니다. 실물폰에서 체크와 취소, 월·년 전환, 색상 선택창, 기존 앱 업데이트와 로그인 유지를 확인했습니다. 두 기기 간 실제 동기화는 이번 버전에서 재검증하지 않았습니다.
- [릴리스의 APK와 체크섬](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/tag/v1.6.0-debug)을 내려받아 확인했습니다. [한글 파일명 ZIP](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/download/v1.6.0-debug/my-routine-1.6.0.zip) 안의 `나의 루틴 - 1.6.0.apk`도 직접 다운로드 파일과 동일합니다.
- APK SHA256은 `ad683f032b3c4ffd05d5f780265d099290d9eaffd6c091dc771e9043aeece982`입니다.

### 1.5.0

2026-12-31에 게시한 MINOR 업데이트입니다. 할 일 인라인 입력, 주·월·년의 기본값과 복수 선택, 맞춤 간격, 여러 반복 주기, 완료와 취소를 지원하는 홈 위젯 두 종류를 추가했습니다.

- `com.example.myroutine` · versionCode 7 · 1.4.0과 같은 서명입니다. [소스 커밋](https://github.com/seojunpark2-dotcom/my-routine-apk/commit/1b358ceb5ba8a3873df319aa1e1860adb212edd7)에서 빌드했습니다.
- JVM 테스트 93건과 Python 테스트 13건이 통과했습니다. Android Lint 오류 0건, 경고 40건입니다. 실물폰에서 업데이트 설치와 로그인 유지, 할 일 입력과 새 루틴 작성 화면을 확인했습니다. 위젯의 직접 완료·취소와 스크롤은 같은 실물폰에 설치한 별도 테스트 패키지와 예시 데이터로 확인했습니다. 두 기기 간 실제 동기화는 이번 버전에서 재검증하지 않았습니다.
- [최신 릴리스로 게시한 APK와 체크섬](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/tag/v1.5.0-debug)을 다시 내려받아 검증했습니다. `my-routine-1.5.0.apk`와 [한글 파일명 ZIP](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/download/v1.5.0-debug/my-routine-1.5.0.zip) 안의 `나의 루틴 - 1.5.0.apk`는 실물폰 설치본과 동일합니다.
- APK SHA256은 `56b7ee21d7a156cddcf886816e12cdc8a98b40d59f6d4271b6418412744afcd6`입니다.

### 1.4.0

2026-12-31에 게시한 MINOR 업데이트입니다. 홈 보기와 타임라인, 내정보를 개편하고 기존 할일목록을 유지했습니다. 선택 가져오기와 계정별 Drive 동기화를 추가했습니다.

- 실물폰 업데이트와 기존 기록 표시, Google 로그인과 수동 동기화, 가져오기 미리보기를 확인했습니다. Android 테스트 58개와 Python 테스트 13개가 통과했습니다. Android Lint 오류는 0건이고 경고는 27건입니다. 실제 두 기기의 동시 쓰기는 확인하지 못했습니다.
- [소스 커밋](https://github.com/seojunpark2-dotcom/my-routine-apk/commit/13b7936b7c3aee73feaba51d8308e14138eb281b)에서 빌드했습니다. GitHub Releases의 최신 버전과 태그를 확인했고, 다시 받은 APK와 ZIP 안의 APK가 로컬 원본과 일치했습니다.
- 직접 다운로드 파일명은 `my-routine-1.4.0.apk`입니다. [한글 파일명 ZIP](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/download/v1.4.0-debug/my-routine-1.4.0.zip)에는 `나의 루틴 - 1.4.0.apk`가 들어 있습니다.
- APK SHA256은 `2287e3d000b1006f0dae95a2c1849f5c60f59e7af82e9942ff8ca4609c94491e`입니다.
- `com.example.myroutine` · versionCode 6 · 기존 1.3.0과 같은 서명입니다.
- [릴리스와 SHA256](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/tag/v1.4.0-debug) · [버전 소스](https://github.com/seojunpark2-dotcom/my-routine-apk/tree/v1.4.0-debug)

### 1.3.0

2026-12-08 최신 릴리스로 게시했습니다. 날짜별 루틴 바로 보기, 선택 날짜를 유지하는 연속 스크롤, 유연한 루틴의 D-day를 추가한 MINOR 버전입니다. 홈에서는 월 제목과 화살표로 월간 달력을 엽니다.

- Android 패키지는 `com.example.myroutine`, versionCode는 `5`입니다. 빌드, Android Lint 오류 0건, 1.2.0과의 서명 일치, 에뮬레이터 업데이트 설치와 홈 날짜 동작을 검증했습니다. 실제 휴대폰에서는 확인하지 않았습니다.
- GitHub 다운로드 파일명은 `my-routine-1.3.0.apk`이며 표시 이름은 `나의 루틴 - 1.3.0.apk`입니다. 원격 APK와 SHA256 파일을 다시 내려받아 원본과 일치함을 확인했습니다. APK SHA256은 `923943aab080fb4b1add79315269843a63e289b102260bbaa5948936dac18529`입니다.
- [릴리스 및 SHA256 파일](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/tag/v1.3.0-debug) · [소스 커밋](https://github.com/seojunpark2-dotcom/my-routine-apk/commit/48bb61203f40cad07c93c3ca143a0ceaf263f2ff)

### 1.2.0

2026-12-07 최신 릴리스로 게시했습니다. 월간 날짜 선택과 미완료 할일목록을 추가한 MINOR 버전입니다. 상세 화면을 상단으로 옮기고 홈 화살표와 앱 아이콘을 바꿨습니다.

- Android 패키지는 `com.example.myroutine`, versionCode는 `4`입니다. 빌드, Android Lint, 1.1.0과의 서명 인증서 일치, 에뮬레이터 업데이트와 일정 흐름을 검증했습니다. 실제 휴대폰에서는 검증하지 않았습니다.
- GitHub가 한글 자산명을 변환해 `my-routine-1.2.0.apk`로 등록했습니다. 표시 이름과 로컬 파일명은 `나의 루틴 - 1.2.0.apk`입니다.
- GitHub에서 다시 내려받은 APK와 SHA256 파일이 로컬 원본과 일치했습니다. APK SHA256은 `4bc73ebbe9296cb23748b276dcd1ea138580c3249ce1392a1b791dbbd2f3a257`입니다.
- [릴리스 및 SHA256 파일](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/tag/v1.2.0-debug) · [소스 커밋](https://github.com/seojunpark2-dotcom/my-routine-apk/commit/2cef665f14509d59873d0680dc0add0a0910d64a)

### 1.1.0

2026-12-07 배포. 할 일 날짜 이동 기능을 추가한 MINOR 버전이며 versionCode는 `3`입니다. 빌드, Android Lint, 기존 APK와 서명 일치, 에뮬레이터의 업데이트 설치와 할 일 흐름, GitHub 재다운로드 및 SHA256 일치를 확인했습니다. [릴리스 및 SHA256 파일](https://github.com/seojunpark2-dotcom/my-routine-apk/releases/tag/v1.1.0-debug) · [소스 커밋](https://github.com/seojunpark2-dotcom/my-routine-apk/commit/b1e7d9e3411906364ab02dc655408e55b062143a)
