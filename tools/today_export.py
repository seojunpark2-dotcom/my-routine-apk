# task: 오늘의 루틴 앱에서 보이는 할 일과 루틴을 나의 루틴으로 옮기기
# step: 현재 홈과 타임라인을 읽고 시작 화면으로 돌아온 뒤 PC에 전송 파일 저장
"""Run on the PC as UTF-8 stdin to Phone Harness in local Android mode.

Start on today's home checklist with tasks expanded. Timeline must be set to
1M, grouped by tag, active filter, scrolled to the top. Set ROUTINE_EXPORT to
a new private .json file and ROUTINE_DETAILS=1 to include visible start/end dates.
Keep the phone unlocked and idle. Only read-only navigation is used. Missing
fields (notably history, alarms and goals) must be reviewed after import.
"""
import datetime
from collections import Counter
import json
import os
from pathlib import Path
import re
import uuid


PACKAGE = "cc.underthehood.lutin.app"
STATUSES = {"진행 중": "active", "진행예정": "active", "휴식 중": "paused", "종료됨": "ended"}
DAYS = "월화수목금토일"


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
    if current_app() != PACKAGE:
        raise Stopped("오늘의 루틴이 화면에 표시되지 않아 중지했습니다.")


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
    for _ in range(50):
        cards, next_tag = cards_on_page(rows, width, height, tag)
        appearances = Counter()
        for frequency, title, group, box in cards:
            key = (frequency, title, group)
            appearances[key] += 1
            occurrence = (key, appearances[key])
            if occurrence in seen:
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
            records.append(dict(id=identity, title=title, status=status, **fields, **spec))
        if len(collected) >= total:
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


def main():
    output = Path(os.environ.get("ROUTINE_EXPORT", ""))
    if not output.is_absolute() or output.suffix.lower() != ".json" or output.exists() or not output.parent.is_dir():
        raise Stopped("ROUTINE_EXPORT에 새 JSON 파일의 절대 경로를 지정하세요.")
    device = ensure_device()
    width, height = device["w"], device["h"]
    if not device.get("id") or device["id"].startswith("emulator-") or width >= height:
        raise Stopped("세로 화면의 실제 휴대폰에서 실행하세요.")
    rows = read_screen()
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
