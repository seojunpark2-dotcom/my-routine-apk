import datetime
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import today_export as export


def sample_week(start):
    def row(text, x, y):
        return dict(text=text, x=x, y=y, w=184, h=257, source="tree")

    return [row(f"{start.year}년 {start.month}월", 300, 227), row("홈\n탭 3개 중 1번째", 210, 2840),
            row("타임라인\n탭 3개 중 2번째", 720, 2840)] + [
        row(f"{export.DAYS[d.weekday()]}\n{d.day}", 120 + i * 200, 450)
        for i in range(7) for d in [start + datetime.timedelta(days=i)]]


@patch.dict(os.environ, ROUTINE_FUTURE_FROM="", ROUTINE_FUTURE_UNTIL="")
class FutureNavigationTest(unittest.TestCase):
    def test_december_week_includes_january_with_original_year_header(self):
        start = datetime.date(2026, 12, 28)
        week = export.week_buttons(sample_week(start), 1440, 3120, start)
        self.assertEqual(920, week[datetime.date(2027, 1, 1)]["x"])
        self.assertEqual(7, len(week))

    def test_rejects_foreign_page_wrong_year_and_incomplete_week(self):
        start = datetime.date(2026, 12, 28)
        cases = [sample_week(start)[1:], sample_week(start)[:-1], sample_week(start)]
        cases[-1][0]["text"] = "2027년 12월"
        for rows in cases:
            with self.assertRaises(export.Stopped):
                export.week_buttons(rows, 1440, 3120, start)

    def test_next_week_requires_new_read_before_tapping(self):
        start = datetime.date(2026, 12, 28)
        pages = [sample_week(start)] * 3 + [sample_week(start + datetime.timedelta(days=7))] * 2
        with patch.object(export, "read_screen", side_effect=pages) as refresh, \
                patch.object(export, "future_tasks", return_value=[]) as parse, \
                patch.object(export, "press_box") as press, patch.object(export, "next_week") as slide:
            result = list(export.future_days(sample_week(start), 1440, 3120, datetime.date(2026, 12, 31),
                                             datetime.date(2027, 1, 4)))
        self.assertEqual(4, len(result))
        self.assertEqual(1, slide.call_count)
        self.assertEqual(5, refresh.call_count)
        self.assertEqual(4, parse.call_count)
        self.assertEqual([920, 1120, 1320, 120], [call.args[0]["x"] for call in press.call_args_list])

    def test_resume_requires_confirmed_start_week(self):
        base = datetime.date(2027, 1, 25)
        today = datetime.date(2026, 12, 31)
        rows = sample_week(base)
        with patch.object(export, "read_screen", return_value=rows), \
                patch.object(export, "future_tasks", return_value=[]), \
                patch.object(export, "press_box") as tap:
            result = list(export.future_days(rows, 1440, 3120, today, base, base))
            self.assertEqual([(base, [])], result)
            tap.assert_called_once_with(rows[3])
            with self.assertRaises(export.Stopped):
                list(export.future_days(sample_week(datetime.date(2027,1,18)), 1440,3120,today,base,base))
            self.assertEqual(1, tap.call_count)

    def test_retries_without_a_second_tap_while_the_list_settles(self):
        rows = sample_week(datetime.date(2027, 2, 1))
        day = datetime.date(2027, 2, 2)
        with patch.object(export, "read_screen", return_value=rows) as refresh, \
                patch.object(export, "press_box") as tap, \
                patch.object(export, "future_tasks", side_effect=[export.Stopped("transition"), []]):
            result = list(export.future_days(rows, 1440,3120,day - datetime.timedelta(days=1),day))
            self.assertEqual([(day, [])], result)
            self.assertEqual(2, refresh.call_count)
            self.assertEqual(1, tap.call_count)

    def test_stop_never_writes_tasks_from_unverified_dates_or_taps_to_restore(self):
        first = datetime.date(2027, 1, 1)
        task = dict(id="a", title="예시", date="2027-01-01", dateAssigned=True)

        def partial(*args):
            yield first, [task]
            raise export.Stopped("another app")

        with tempfile.TemporaryDirectory() as folder, \
                patch.object(export,"shell",return_value="2026-12-31\n",create=True), \
                patch.object(export,"home_tasks"), patch.object(export,"future_days",side_effect=partial), \
                patch.object(export,"return_today") as restore:
            target = Path(folder) / "future.json"
            with self.assertRaises(export.Stopped):
                export.export_future([],1440,3120,"2027-01-02",target)
            restore.assert_not_called()
            self.assertEqual(dict(schema=1,items=[],todos=[task],checks=[]),
                             json.loads(target.read_text(encoding="utf-8")))

    def test_return_uses_todays_cell_in_same_week(self):
        today = datetime.date(2026,12,31)
        rows = sample_week(datetime.date(2026,12,28))
        with patch.object(export,"press_box") as tap, patch.object(export,"read_screen",return_value=rows), \
                patch.object(export,"home_tasks") as check:
            export.return_today(rows,1440,3120,today)
            tap.assert_called_once_with(rows[6])
            check.assert_called_once_with(rows,1440,3120)

    def test_return_from_another_week_stops_if_home_changed(self):
        today = datetime.date(2026,12,31)
        other = sample_week(datetime.date(2027,1,4))
        shortcut = dict(text="오늘", x=1311, y=227, source="tree")
        other.append(shortcut)
        with patch.object(export,"press_box") as tap, patch.object(export,"read_screen",return_value=[]):
            with self.assertRaises(export.Stopped):
                export.return_today(other,1440,3120,today)
            tap.assert_called_once_with(shortcut)

    def test_full_export_restores_today_and_keeps_only_verified_tasks(self):
        home = sample_week(datetime.date(2026,12,28))
        home.append(dict(text="✅ 오늘의 할 일\n0/0", x=720,y=734,source="tree"))
        home.append(dict(text="+ 할 일 추가", x=779,y=874,source="tree"))
        other = sample_week(datetime.date(2027,1,4))
        shortcut = dict(text="오늘", x=1311, y=227, source="tree")
        other.append(shortcut)
        day = datetime.date(2027,1,4)
        task = dict(id="b",title="예시",date=str(day),dateAssigned=True)
        with tempfile.TemporaryDirectory() as folder, \
                patch.object(export,"shell",return_value="2026-12-31",create=True), \
                patch.object(export,"future_days",return_value=[(day,[task])]), \
                patch.object(export,"read_screen",side_effect=[other,home]), \
                patch.object(export,"press_box") as tap:
            target = Path(folder) / "future.json"
            export.export_future(home,1440,3120,str(day),target)
            tap.assert_called_once_with(shortcut)
            self.assertEqual([task],json.loads(target.read_text(encoding="utf-8"))["todos"])
