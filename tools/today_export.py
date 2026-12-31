# task: 오늘의 루틴 앱에서 보이는 할 일과 루틴을 나의 루틴으로 옮기기
# step: 현재 홈과 타임라인을 읽고 시작 화면으로 돌아온 뒤 PC에 전송 파일 저장
"""Run on the PC as UTF-8 stdin to Phone Harness in local Android mode.

Start on today's home checklist with tasks expanded. Timeline must be set to
1M, grouped by tag, active filter, scrolled to the top. Set ROUTINE_EXPORT to
a new private .json file and ROUTINE_DETAILS=1 to include visible start/end dates.
Windows reads known 1M stripe colors from one temporary screenshot per page.
Set ROUTINE_COLORS=0 to disable screenshot capture.
To export only future tasks, start on today's expanded Monday-first home and
set ROUTINE_FUTURE_UNTIL=YYYY-MM-DD (inclusive). Verify the final date in the log.
Keep the phone unlocked and idle. Only read-only navigation is used. Missing
fields (notably history, alarms and goals) must be reviewed after import.
"""
import datetime
from collections import Counter
from contextlib import redirect_stdout
import io
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import uuid


PACKAGE = "cc.underthehood.lutin.app"
STATUSES = {"진행 중": "active", "진행예정": "active", "휴식 중": "paused", "종료됨": "ended"}
DAYS = "월화수목금토일"
STRIPE_COLORS = {
    "ff2ab1e7": 1, "ff38a896": 2, "fff7b600": 3, "ffec8fb8": 4, "ff8e7bd5": 5,
    "ffd597c0": 22, "ffe5470a": 23, "ff228753": 24, "fff9c700": 25, "ff1954a2": 26,
    "ffd5bfda": 27, "ffe64313": 28, "ff3e53a0": 29, "ff299e8d": 30, "fff5c2ae": 31,
}


class Stopped(Exception):
    """A screen guard failed. No further unverified actions are allowed."""


def schedule(label):
    """Return only schedules with a known equivalent in the target app."""
    label = label.strip()
    if label == "매일":
        return dict(days=127, repeat="daily")
    if label in ("평일", "주말"):
        return dict(days=31 if label == "평일" else 96, repeat="weekly")
    if label in ("매주", "주중 아무때나"):
        return dict(days=127, repeat="weekly", mode="any")
    if label == "매달":
        return dict(days=127, repeat="monthly", mode="any")
    if re.fullmatch(r"[월화수목금토일](?:요일)?(?:\s*[,·]\s*[월화수목금토일](?:요일)?)*", label):
        days = set(label.replace("요일", "").replace(",", "").replace("·", "").replace(" ", ""))
        if days <= set(DAYS):
            return dict(days=sum(1 << DAYS.index(day) for day in days), repeat="weekly")
    match = re.fullmatch(r"매[월달]\s*(\d{1,2})일", label)
    if match and 1 <= int(match[1]) <= 31:
        return dict(days=127, repeat="monthly", mode="date", choice=int(match[1]))
    return None


def home_tasks(rows, width, height):
    heading = re.compile(r".*오늘의\s*할\s*일\s*(\d+)\s*/\s*(\d+)$", re.S)
    header = next((heading.fullmatch(r["text"]) for r in rows if heading.fullmatch(r["text"])), None)
    start = next((r["y"] for r in rows if re.fullmatch(r"\+\s*할\s*일\s*추가", r["text"])), None)
    if not header or start is None:
        raise Stopped("오늘의 할 일 목록을 펼친 홈 화면이 필요합니다.")
    end = min([r["y"] for r in rows if re.fullmatch(r"전체\s*\d+", r["text"])] + [height * .795])
    total = int(header[2])
    titles = [r["text"].strip() for r in sorted(rows, key=lambda b: b["y"])
              if start < r["y"] < end and width * .85 < r["w"] <= width
              and abs(r["x"] - width / 2) < width * .05 and "\n" not in r["text"] and r["text"].strip()]
    return titles[:total], int(header[1]), total


def future_tasks(rows, width, height, day: datetime.date):
    """The caller verifies the year. The expanded list must match its month and day."""
    headers = [r for r in rows if re.fullmatch(r"✅.*할\s*일\s*\d+\s*/\s*\d+", r["text"], re.S)]
    buttons = [r for r in rows if re.fullmatch(r"\+\s*할\s*일\s*추가", r["text"])]
    if len(headers) != 1 or len(buttons) != 1:
        raise Stopped("날짜별 할 일 목록이 하나만 펼쳐져 있어야 합니다.")
    header, button = headers[0], buttons[0]
    match = re.fullmatch(rf"✅\s*{day.month}월\s*{day.day}일\s*할\s*일\s*0\s*/\s*(\d+)", header["text"])
    # Some weeks horizontally scroll the filter strip to the last tag. Its
    # leftmost visible label can be a tag instead of '전체'. Ignore the full-screen root.
    end = min([r["y"] - r["h"] / 2 for r in rows
               if button["y"] < r["y"] and r["w"] < width * .5 and
               (r["text"] == "태그 관리" or re.fullmatch(r".+\s+\d+", r["text"]))] + [height * .795])
    if (not match or header.get("source") != "tree" or button.get("source") != "tree"
            or not 0 < header["y"] < button["y"] < end):
        raise Stopped("할 일 날짜가 다르거나 미완료 목록을 확인할 수 없습니다.")
    items = sorted((r for r in rows if button["y"] < r["y"] < end and r["h"] < height * .5), key=lambda r: r["y"])
    if len(items) != int(match[1]):
        raise Stopped("해당 날짜의 할 일이 모두 보이는지 확인할 수 없습니다.")
    date = day.isoformat()
    tasks = []
    previous_y = button["y"]
    for i, row in enumerate(items):
        title = row["text"].strip()
        if (row.get("source") != "tree" or not width * .85 < row["w"] <= width
                or abs(row["x"] - width / 2) >= width * .05 or row["y"] <= previous_y
                or row["y"] + row["h"] / 2 >= end or not title or len(row["text"].splitlines()) != 1
                or title.endswith(("…", "..."))):
            raise Stopped("잘리거나 구분할 수 없는 할 일이 있습니다.")
        tasks.append(dict(id=stable_id("task", date, i, title), title=title, date=date, dateAssigned=True))
        previous_y = row["y"]
    return tasks


def cards_on_page(rows, width, height, tag):
    cards = []
    for row in sorted(rows, key=lambda b: (b["y"], b["x"])):
        if not height * .17 < row["y"] < height * .797:
            continue
        lines = [s.strip() for s in row["text"].splitlines() if s.strip()]
        if len(lines) != 2:
            continue
        if row["w"] >= width * .75 and lines[1].isdigit():
            tag = "" if lines[0] == "태그 없음" else lines[0]
        elif (.39 < row["w"] / width < .49 and abs(abs(row["x"] / width - .5) - .235) < .05
              and not lines[1].endswith(("…", "..."))):
            cards.append((lines[0], lines[1], tag, row))
    return cards, tag


def continuing_tag(previous, rows, width, height, fallback):
    # The last header can be BELOW cards that are still visible after scrolling.
    current, _ = cards_on_page(rows, width, height, None)
    if current and current[0][2] is None:
        for n in range(min(len(current), len(previous)), 0, -1):
            overlap = zip(previous[-n:], current[:n])
            if all(old[:2] == new[:2] and old[3]["x"] == new[3]["x"] and old[3]["y"] > new[3]["y"]
                   and (new[2] is None or old[2] == new[2]) for old, new in overlap):
                return previous[-n][2]
    return fallback


def detail_fields(texts, title):
    if title not in texts or not any(t.startswith("정보\n탭 ") for t in texts):
        return None
    try:
        labels = [part.strip() for t in texts for part in t.splitlines() if part.strip()]
        section = labels.index("반복 주기 및 시간")
        period_index = labels.index("진행 기간", section)
        period = re.sub(r"\s", "", labels[period_index + 1])
        match = re.fullmatch(r"(\d{4}\.\d{1,2}\.\d{1,2})[~～](.*)", period)
        if not match:
            return None
        def parse_date(s):
            return datetime.date(*map(int, s.split("."))).isoformat()
        start = parse_date(match[1])
        end = parse_date(match[2]) if re.fullmatch(r"\d{4}\.\d{1,2}\.\d{1,2}", match[2]) else ""
        if end and end < start:
            return None
        fields = dict(start=start, end=end)
        extra = labels[period_index + 2:]
        if len(extra) >= 2 and extra[0] == "태그":
            fields["tag"] = "" if extra[1] in ("없음", "태그 없음", "메모") else extra[1]
        clock = next((v for v in labels[section + 1:period_index]
                      if re.fullmatch(r"(?:[01]\d|2[0-3]):[0-5]\d", v)), None)
        if clock:
            fields["time"] = clock
        return fields
    except (IndexError, ValueError):
        return None


def stable_id(*fields):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, json.dumps((PACKAGE, *fields), ensure_ascii=False)))


def require_today():
    try:
        foreground = current_app()
    except (OSError, RuntimeError, ValueError, subprocess.SubprocessError):
        raise Stopped("현재 앱을 확인하지 못해 중지했습니다.") from None
    if foreground != PACKAGE:
        raise Stopped("오늘의 루틴이 화면에 표시되지 않아 중지했습니다.")


def _read_pixels(path, width, height, points):
    # Use a fixed command, keeping routine names and other card text out of its inputs.
    script = """
    $ErrorActionPreference = 'Stop'
    Add-Type -AssemblyName System.Drawing
    $request = ConvertFrom-Json -InputObject $env:STRIPE_POINTS
    $image = [System.Drawing.Bitmap]::new($env:STRIPE_FILE)
    try {
        if ($image.Width -ne $request.width -or $image.Height -ne $request.height) { throw 'size' }
        foreach ($p in $request.points) { $image.GetPixel([int]$p[0], [int]$p[1]).Name }
    } finally { $image.Dispose() }
    """
    powershell = Path(os.environ["SystemRoot"]) / "System32/WindowsPowerShell/v1.0/powershell.exe"
    request = json.dumps(dict(width=width, height=height, points=points))
    result = subprocess.run(
        [str(powershell), "-NoProfile", "-NonInteractive", "-Command", script],
        env=dict(os.environ, STRIPE_FILE=str(path), STRIPE_POINTS=request),
        capture_output=True, check=True, timeout=10, creationflags=subprocess.CREATE_NO_WINDOW)
    return result.stdout.decode("ascii").splitlines()


def page_colors(cards, width, height):
    if "screenshot" not in globals() or os.getenv("ROUTINE_COLORS") == "0" or "SystemRoot" not in os.environ:
        return {}
    # Relative to a 650 x 617 card on the 1440px-wide 1M grid. Sample across
    # the stripe and just outside it to rule out a solid panel or cropped edge.
    scale = width / 1440
    inside = [(dx, dy) for dx in (4, 7) for dy in (61, 94, 131, 164)]
    offsets = inside + [(5, 46), (5, 179), (17, 109)]
    keys, points = [], []
    for _, _, _, box in cards:
        left, top = box["x"] - box["w"] / 2, box["y"] - box["h"] / 2
        if (abs(box["w"] / scale - 650) > 12 or not 180 <= box["h"] / scale <= 630
                or top + 46 * scale < height * .13 or top + 179 * scale >= height * .797):
            continue
        keys.append((box["x"], box["y"]))
        points.extend((round(left + x * scale), round(top + y * scale)) for x, y in offsets)
    if not keys:
        return {}
    require_today()
    try:
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "page.png"
            try:
                with redirect_stdout(io.StringIO()):
                    screenshot(str(path))
            finally:
                require_today()
            pixels = _read_pixels(path, width, height, points)
    except (OSError, RuntimeError, ValueError, subprocess.SubprocessError):
        return {}
    if len(pixels) != len(points):
        return {}
    colors = {}
    for i, key in enumerate(keys):
        start = i * len(offsets)
        stripe = pixels[start:start + len(inside)]
        outside = pixels[start + len(inside):start + len(offsets)]
        if len(set(stripe)) == 1 and stripe[0] in STRIPE_COLORS and stripe[0] not in outside:
            colors[key] = STRIPE_COLORS[stripe[0]]
    return colors


def press_box(box):
    require_today()
    if not box or box.get("source") != "tree":
        raise Stopped("확인된 접근성 버튼이 없습니다.")
    tap(box["x"], box["y"])


def read_screen():
    require_today()
    boxes = [r for r in screen() if r.get("source") == "tree"]
    require_today()
    if not boxes:
        raise Stopped("화면 텍스트를 확인할 수 없습니다.")
    return boxes


def tab(rows, title, height):
    return next((r for r in rows if r["text"].split("\n")[0] == title
                 and "탭 3개 중" in r["text"] and height * .83 < r["y"] < height * .96), None)


def chip(rows, label, height):
    for r in rows:
        match = re.fullmatch(re.escape(label) + r"\s*(\d+)", r["text"])
        if match and height * .065 < r["y"] < height * .22 and r["w"] < height * .18:
            return r, int(match[1])
    return None, 0


def timeline(rows, height):
    if not tab(rows, "홈", height) or not tab(rows, "타임라인", height):
        return False
    header = any(r["text"] == "타임라인" and r["y"] < height * .16 for r in rows)
    sticky_filters = all(chip(rows, label, height)[0] for label in STATUSES)
    return header or sticky_filters


def read_timeline(height):
    for _ in range(2):
        rows = read_screen()
        if timeline(rows, height):
            return rows
    raise Stopped("타임라인이 확인되지 않습니다.")


def move(rows, width, height, direction):
    if not timeline(rows, height):
        raise Stopped("타임라인 밖에서 스크롤하지 않습니다.")
    require_today()
    scroll(direction, amount=.32, at=(width // 2, int(height * .48)))
    return read_timeline(height)


def fingerprint(rows, height):
    return tuple((r["text"], r["y"] // 8) for r in rows if height * .17 < r["y"] < height * .795)


def top(rows, width, height):
    for _ in range(50):
        if chip(rows, "진행 중", height)[0] and any(r["text"] == "태그 관리" for r in rows):
            return rows
        before = fingerprint(rows, height)
        rows = move(rows, width, height, "up")
        if before == fingerprint(rows, height):
            break
    raise Stopped("기존 필터 위치로 돌아오지 못했습니다.")


def inspect_card(row, title, height):
    press_box(row)
    details = read_screen()
    texts = [r["text"] for r in details]
    if not any(t.startswith("정보\n탭 ") for t in texts) or "반복 주기 및 시간" not in texts:
        raise Stopped("예상한 루틴 상세 화면이 아닙니다.")
    fields = detail_fields(texts, title)
    require_today()
    back()
    return fields, read_timeline(height)


def collect_status(rows, width, height, label, records, date, detailed):
    button, total = chip(rows, label, height)
    if not button or not total:
        return rows
    press_box(button)
    rows = read_timeline(height)
    seen = set()
    collected = set()
    tag = ""
    missing = 0
    clipped = {}
    for _ in range(50):
        cards, next_tag = cards_on_page(rows, width, height, tag)
        colors = page_colors(cards, width, height)
        # A clipped card may be readable on both pages, but only reveal its
        # stripe after scrolling. Reuse only a unique, matching adjacent card.
        multiplicity = Counter(card[:3] for card in cards)
        previous, clipped = clipped, {}
        appearances = Counter()
        for frequency, title, group, box in cards:
            key = (frequency, title, group)
            appearances[key] += 1
            occurrence = (key, appearances[key])
            if occurrence in seen:
                earlier = previous.get(key)
                if earlier and multiplicity[key] == 1:
                    old, record = earlier
                    color = colors.get((box["x"], box["y"]))
                    if old["x"] == box["x"] and old["y"] > box["y"] and color is not None:
                        record["color"] = color
                continue
            spec = schedule(frequency)
            if not spec:
                seen.add(occurrence)
                continue
            fields = None
            if detailed:
                current, _ = cards_on_page(rows, width, height, tag)
                target = next((b for f, t, g, b in current if (f, t, g) == key and
                               b["x"] == box["x"] and b["y"] == box["y"] and
                               b["h"] > width * .22 and height * .21 < b["y"] < height * .736), None)
                if not target:
                    continue
                fields, rows = inspect_card(target, title, height)
            seen.add(occurrence)
            observed_start = fields["start"] if fields else ""
            if not fields:
                missing += 1
                if label == "진행예정":
                    continue
                fields = dict(start=date)
            fields.setdefault("tag", group)
            status = STATUSES[label]
            identity = stable_id("routine", fields["tag"], frequency, title, status, observed_start, fields.get("end", ""))
            if identity in collected:
                continue
            collected.add(identity)
            color = colors.get((box["x"], box["y"]))
            if color is not None:
                fields["color"] = color
            record = dict(id=identity, title=title, status=status, **fields, **spec)
            records.append(record)
            if (color is None and multiplicity[key] == 1 and box["h"] < width * .22
                    and box["y"] > height * .70 and "screenshot" in globals()
                    and os.getenv("ROUTINE_COLORS") != "0"):
                clipped[key] = (box, record)
        if len(collected) >= total and not clipped:
            break
        before = fingerprint(rows, height)
        rows = move(rows, width, height, "down")
        if before == fingerprint(rows, height):
            break
        tag = continuing_tag(cards, rows, width, height, next_tag)
    count = len(collected)
    print(f"{label}: {count}/{total}, 기간 미확인 {missing}", flush=True)
    if count < total:
        print(f"{label}: 반복·시작일·중복 여부 등을 확인할 수 없는 {total - count}개는 제외했습니다.", flush=True)
    return top(rows, width, height)


def week_buttons(rows, width, height, monday):
    """Only navigate from the verified Korean Monday-first home calendar."""
    dates = [monday + datetime.timedelta(days=i) for i in range(7)]
    months = {f"{day.year}년 {day.month}월" for day in dates}
    titles = [r for r in rows if r["y"] < height * .11 and r["text"] in months]
    if len(titles) != 1 or not tab(rows, "홈", height) or not tab(rows, "타임라인", height):
        raise Stopped("홈 달력의 연도와 월을 확인할 수 없습니다.")
    buttons = {}
    for i, day in enumerate(dates):
        label = f"{DAYS[day.weekday()]}\n{day.day}"
        matches = [r for r in rows if r["text"] == label and r.get("source") == "tree"
                   and .095 < r["y"] / height < .21 and abs(r["x"] / width - (i + .5) / 7) < .05]
        if len(matches) != 1:
            raise Stopped("예상한 주간 달력이 아닙니다. 월요일 시작과 홈 화면을 확인하세요.")
        buttons[day] = matches[0]
    return buttons


def next_week(buttons):
    values = list(buttons.values())
    require_today()
    drag(values[-2]["x"], values[-2]["y"], values[1]["x"], values[1]["y"], duration=.3)


def future_days(rows, width, height, today, until, resume=None):
    # Resume only when the user is already on the exact week of the requested date.
    anchor = resume or today
    monday = anchor - datetime.timedelta(days=anchor.weekday())
    buttons = week_buttons(rows, width, height, monday)
    day = resume - datetime.timedelta(days=1) if resume else today
    while day < until:
        day += datetime.timedelta(days=1)
        if day not in buttons:
            next_week(buttons)
            monday += datetime.timedelta(days=7)
            buttons = week_buttons(read_screen(), width, height, monday)
        press_box(buttons[day])
        rows = read_screen()
        buttons = week_buttons(rows, width, height, monday)
        try:
            tasks = future_tasks(rows, width, height, day)
        except Stopped:
            # A date change can expose the new count before the list finishes expanding.
            rows = read_screen()
            buttons = week_buttons(rows, width, height, monday)
            tasks = future_tasks(rows, width, height, day)
        yield day, tasks


def return_today(rows, width, height, today):
    # The shortcut appears only outside the current week.
    shortcut = [r for r in rows if r["text"] == "오늘" and r["y"] < height * .12 and r["x"] > width * .7]
    if len(shortcut) == 1:
        press_box(shortcut[0])
        rows = read_screen()
    monday = today - datetime.timedelta(days=today.weekday())
    buttons = week_buttons(rows, width, height, monday)
    if not any("오늘의 할 일" in r["text"] for r in rows):
        press_box(buttons[today])
        rows = read_screen()
    home_tasks(rows, width, height)
    return rows


def export_future(rows, width, height, until, output):
    today = datetime.date.fromisoformat(shell("date +%F").strip())
    end = datetime.date.fromisoformat(until)
    if end <= today:
        raise Stopped("ROUTINE_FUTURE_UNTIL에 휴대폰의 오늘 이후 날짜를 지정하세요.")
    start = os.getenv("ROUTINE_FUTURE_FROM")
    resume = datetime.date.fromisoformat(start) if start else None
    if resume is not None and not today < resume <= end:
        raise Stopped("이어 읽을 시작일은 내일부터 종료일 사이여야 합니다.")
    if not resume:
        home_tasks(rows, width, height)
    todos = []
    last = today
    restored = False
    try:
        for day, tasks in future_days(rows, width, height, today, end, resume):
            todos.extend(tasks)
            last = day
            if tasks or day.weekday() == 6 or day == end:
                print(f"{day} 확인 · 예약 할 일 누적 {len(todos)}개", flush=True)
        return_today(read_screen(), width, height, today)
        restored = True
    finally:
        if last > today:
            with output.open("x", encoding="utf-8") as file:
                json.dump(dict(schema=1, items=[], todos=todos, checks=[]), file, ensure_ascii=False, indent=2)
        print(f"{last}까지 확인, 요청 종료일 {end}, 할 일 {len(todos)}개, 홈 복귀 {restored}", flush=True)


def main():
    output = Path(os.environ.get("ROUTINE_EXPORT", ""))
    if not output.is_absolute() or output.suffix.lower() != ".json" or output.exists() or not output.parent.is_dir():
        raise Stopped("ROUTINE_EXPORT에 새 JSON 파일의 절대 경로를 지정하세요.")
    device = ensure_device()
    width, height = device["w"], device["h"]
    if not device.get("id") or device["id"].startswith("emulator-") or width >= height:
        raise Stopped("세로 화면의 실제 휴대폰에서 실행하세요.")
    rows = read_screen()
    until = os.getenv("ROUTINE_FUTURE_UNTIL")
    if until:
        return export_future(rows, width, height, until, output)
    titles, done, total = home_tasks(rows, width, height)
    date = datetime.date.today().isoformat()
    todos = [dict(id=stable_id("task", date, i, title), title=title, date=date) for i, title in enumerate(titles)]
    checks = ["todo:" + t["id"] for t in todos] if done == total else []
    print(f"할 일: {len(todos)}/{total}, 완료 표시 {len(checks)}/{done}", flush=True)
    records = []
    press_box(tab(rows, "타임라인", height))
    restored = False
    try:
        rows = read_timeline(height)
        for label in STATUSES:
            rows = collect_status(rows, width, height, label, records, date, os.getenv("ROUTINE_DETAILS") == "1")
        press_box(chip(rows, "진행 중", height)[0])
        rows = read_timeline(height)
        press_box(tab(rows, "홈", height))
        home_tasks(read_screen(), width, height)
        restored = True
    finally:
        unique = {}
        for record in records:
            unique.setdefault(record["id"], record)
        if len(unique) < len(records):
            print(f"구분할 수 없는 동일 항목 {len(records) - len(unique)}개를 제외했습니다.", flush=True)
        if todos or unique:
            with output.open("x", encoding="utf-8") as file:
                json.dump(dict(schema=1, items=list(unique.values()), todos=todos, checks=checks), file, ensure_ascii=False, indent=2)
        print(f"전송 파일: 루틴 {len(unique)}개, 할 일 {len(todos)}개, 홈 복귀 {restored}", flush=True)
        print("보이는 제목과 지원되는 반복만 포함합니다. 기간 미확인 시 시작일은 오늘입니다. 목표·알림·과거 기록은 별도로 확인하세요.")


if __name__ == "__main__":
    try:
        main()
    except Stopped as exc:
        raise SystemExit(str(exc))
