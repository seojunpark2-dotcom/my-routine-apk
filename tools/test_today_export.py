import datetime
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import today_export as export


def box(text, x, y, w, h=100):
    return {"text": text, "x": x, "y": y, "w": w, "h": h, "source": "tree"}


@patch.dict(os.environ, SystemRoot=os.getenv("SystemRoot", "mock"), ROUTINE_COLORS="1")
class ColorTests(unittest.TestCase):
    def test_export_palette_indices_match_the_android_app(self):
        source = Path(__file__).resolve().parents[1] / "androidApp/src/main/java/com/example/myroutine/MainActivity.kt"
        block = source.read_text(encoding="utf-8").split("val routineColors = listOf(",1)[1].split(")",1)[0]
        android = [word.strip().lower().removeprefix("0x") for word in block.split(",") if word.strip()]
        self.assertEqual(15,len(export.STRIPE_COLORS))
        for value, index in export.STRIPE_COLORS.items():
            self.assertEqual(value,android[index])

    def test_one_capture_for_both_columns_and_a_card_with_only_the_bottom_clipped(self):
        page = [box("진행 중 3", 170, 405, 230), box("매일\n걷기", 381, 1573, 650, 617),
                box("매일\n연습", 1059, 1573, 650, 617), box("평일\n공부", 381, 2210, 650, 601)]

        def pixel(x, y):
            if 1318 <= y <= 1435:
                if 57 <= x <= 66:
                    return "ff38a896"
                if 735 <= x <= 744:
                    return "ff2ab1e7"
            if 1962 <= y <= 2079 and 57 <= x <= 66:
                return "fff5c2ae"
            return "ffffffff"

        records = []
        with patch.object(export, "press_box"), patch.object(export, "read_timeline", return_value=page), \
                patch.object(export, "top"), patch.object(export, "current_app", return_value=export.PACKAGE, create=True), \
                patch.object(export, "screenshot", side_effect=lambda path: Path(path).touch(), create=True) as capture, \
                patch.object(export, "_read_pixels",
                             side_effect=lambda path, w, h, points: [pixel(*p) for p in points]):
            export.collect_status(page, 1440, 3120, "진행 중", records, "2026-12-31", False)
        self.assertEqual([2, 1, 31], [r.get("color") for r in records])
        capture.assert_called_once()
        self.assertFalse(Path(capture.call_args.args[0]).exists())
        self.assertEqual(export.stable_id("routine", "", "매일", "걷기", "active", "", ""), records[0]["id"])

    def test_no_guess_for_clipped_stripe_uncertain_palette_or_capture_failure(self):
        cards, _ = export.cards_on_page([box("매일\n산책", 381, 1573, 650, 617)], 1440, 3120, "")
        clipped, _ = export.cards_on_page([box("매일\n산책", 381, 2440, 650, 141)], 1440, 3120, "")
        with patch.object(export, "current_app", return_value=export.PACKAGE, create=True), \
                patch.object(export, "screenshot", create=True) as capture, \
                patch.object(export, "_read_pixels") as pixels:
            self.assertEqual({}, export.page_colors(clipped, 1440, 3120))
            capture.assert_not_called()
            for name, first, last, outside in [
                ("unknown", "ff38a897", "ff38a897", "ffffffff"),
                ("solid", "ff38a896", "ff38a896", "ff38a896"),
                ("mixed", "ffec8fb8", "ff2ab1e7", "ffffffff"),
                ("partial", "ff38a896", "ffffffff", "ffffffff"),
            ]:
                with self.subTest(name=name):
                    pixels.side_effect = lambda path, w, h, points: [
                        (first if y < 1370 else last) if x <= 66 and 1318 <= y <= 1435 else outside
                        for x, y in points]
                    self.assertEqual({}, export.page_colors(cards, 1440, 3120))
            pixels.side_effect = FileNotFoundError()
            self.assertEqual({}, export.page_colors(cards, 1440, 3120))
            capture.side_effect = OSError()
            self.assertEqual({}, export.page_colors(cards, 1440, 3120))

    def test_color_capture_can_be_disabled(self):
        cards, _ = export.cards_on_page([box("매일\n산책", 381, 1573, 650, 617)], 1440, 3120, "")
        with patch.dict(os.environ, ROUTINE_COLORS="0"), patch.object(export, "screenshot", create=True) as capture:
            self.assertEqual({}, export.page_colors(cards, 1440, 3120))
            capture.assert_not_called()

    def test_color_capture_stops_if_foreground_changes(self):
        cards, _ = export.cards_on_page([box("매일\n산책", 381, 1573, 650, 617)], 1440, 3120, "")
        with patch.object(export, "current_app", side_effect=["other", export.PACKAGE, "other"], create=True), \
                patch.object(export, "screenshot", create=True) as capture:
            with self.assertRaises(export.Stopped):
                export.page_colors(cards, 1440, 3120)
            capture.assert_not_called()
            with self.assertRaises(export.Stopped):
                export.page_colors(cards, 1440, 3120)
            capture.assert_called_once()

    def test_cannot_confirm_foreground_after_capture(self):
        cards, _ = export.cards_on_page([box("매일\n산책", 381, 1573, 650, 617)], 1440, 3120, "")
        with patch.object(export, "current_app", side_effect=[export.PACKAGE, RuntimeError()], create=True), \
                patch.object(export, "screenshot", side_effect=lambda path: Path(path).touch(), create=True) as capture:
            with self.assertRaises(export.Stopped):
                export.page_colors(cards, 1440, 3120)
            self.assertFalse(Path(capture.call_args.args[0]).exists())


class FutureTaskTests(unittest.TestCase):
    day = datetime.date(2027, 1, 1)
    header = box("✅ 1월 1일 할 일\n0/2", 720, 720, 1356)
    add = box("+ 할 일 추가", 720, 870, 1356)
    first = box("연습", 720, 1020, 1356)
    second = box("연습", 720, 1170, 1356)
    end = box("전체 1", 150, 1450, 200)

    def test_assigns_verified_date_and_preserves_duplicate_titles_in_visual_order(self):
        rows = [self.header, self.add, self.second, self.first, self.end, box("루틴", 720, 1630, 1356)]
        expected = [dict(id=export.stable_id("task", "2027-01-01", i, "연습"), title="연습",
                         date="2027-01-01", dateAssigned=True) for i in range(2)]
        self.assertEqual(expected, export.future_tasks(rows, 1440, 3120, self.day))

    def test_chips_above_the_filter_center_do_not_count_as_tasks(self):
        rows = [self.header, self.add, self.first, self.second, self.end, box("미완료 1", 390, 1449, 200)]
        self.assertEqual(2, len(export.future_tasks(rows, 1440, 3120, self.day)))

    def test_scrolled_tag_bar_and_fullscreen_root_dont_hide_actual_tasks(self):
        rows = [box("페이지",720,1560,1440,3120), self.header, self.add, self.first, self.second,
                box("건강 3", 100, 1450, 200, 175), box("태그 관리",1100,1450,238,180),
                box("루틴",720,1700,1356)]
        self.assertEqual(2, len(export.future_tasks(rows,1440,3120,self.day)))

    def test_verified_expanded_empty_list(self):
        rows = [dict(self.header, text="✅ 1월 1일 할 일\n0/0"), self.add, self.end]
        self.assertEqual([], export.future_tasks(rows, 1440, 3120, self.day))

    def test_rejects_other_dates_duplicate_headers_and_completed_items(self):
        for text in ["✅ 11월 1일 할 일\n0/2", "✅ 1월 11일 할 일\n0/2", "✅ 오늘의 할 일\n0/2",
                     "✅ 1월 1일 할 일\n1/2", "✅ 1월 1일 할 일\n2/2"]:
            with self.subTest(text=text), self.assertRaises(export.Stopped):
                export.future_tasks([dict(self.header, text=text), self.add, self.first, self.second],
                                    1440, 3120, self.day)
        with self.assertRaises(export.Stopped):
            export.future_tasks([self.header, self.header, self.add, self.first, self.second], 1440, 3120, self.day)

    def test_rejects_collapsed_incomplete_or_ambiguous_lists(self):
        for section in [[self.first, self.second], [self.add, self.first], [self.add, self.add, self.first, self.second],
                        [self.add, self.first, self.second, box("더보기", 720, 1320, 1356)]]:
            with self.subTest(section=section), self.assertRaises(export.Stopped):
                export.future_tasks([self.header, *section, self.end], 1440, 3120, self.day)
        for change in [dict(text="여러\n줄"), dict(text="잘림…"), dict(text=" "), dict(w=250),
                       dict(y=1020), dict(y=2450), dict(source="ocr")]:
            with self.subTest(change=change), self.assertRaises(export.Stopped):
                export.future_tasks([self.header, self.add, self.first, dict(self.second, **change)], 1440, 3120, self.day)


@patch.dict(os.environ, ROUTINE_FUTURE_FROM="", ROUTINE_FUTURE_UNTIL="")
class ExportTests(unittest.TestCase):
    def test_recognized_schedules_only(self):
        self.assertEqual(31, export.schedule("평일")["days"])
        self.assertEqual(45, export.schedule("월, 수, 목, 토요일")["days"])
        self.assertEqual(64, export.schedule("일요일")["days"])
        self.assertEqual("any", export.schedule("매주")["mode"])
        self.assertEqual(27, export.schedule("매월 27일")["choice"])
        self.assertEqual(dict(days=127, repeat="monthly", mode="any"), export.schedule("매달"))
        self.assertEqual(dict(days=127, repeat="monthly", mode="date", choice=1), export.schedule("매달 1일"))
        self.assertIsNone(export.schedule("주 3일"))
        self.assertIsNone(export.schedule("매월 32일"))
        self.assertIsNone(export.schedule("요일 미정"))

    def test_home_never_collects_controls_or_routines(self):
        rows = [box("✅ 오늘의 할 일\n0/2", 720, 720, 1356),
                box("+ 할 일 추가", 720, 870, 1356), box("test task", 720, 1020, 1356),
                box("두 번째", 720, 1170, 1356), box("전체 1", 150, 1450, 200),
                box("test routine", 720, 1630, 1356)]
        tasks, done, total = export.home_tasks(rows, 1440, 3120)
        self.assertEqual(["test task", "두 번째"], tasks)
        self.assertEqual((0, 2), (done, total))

    def test_cards_exclude_banner_and_preserve_tag_between_pages(self):
        rows = [box("집중\n2", 720, 1180, 1330), box("평일\n연습", 381, 1573, 650, 617),
                box("매일\n산책", 1059, 1573, 650, 617), box("매일\n광고", 381, 2620, 650, 200)]
        cards, tag = export.cards_on_page(rows, 1440, 3120, "")
        self.assertEqual("집중", tag)
        self.assertEqual([("평일", "연습", "집중"), ("매일", "산책", "집중")], [c[:3] for c in cards])
        following, _ = export.cards_on_page([rows[1]], 1440, 3120, tag)
        self.assertEqual("집중", following[0][2])

    def test_detail_requires_correct_title_and_valid_period(self):
        details = ["연습", "정보\n탭 3개 중 1번째", "진행 중", "연습", "반복 주기 및 시간",
                   "평일", "진행 기간", "2026.02.06~진행 중", "태그", "집중", "메모"]
        fields = export.detail_fields(details, "연습")
        self.assertEqual("2026-02-06", fields["start"])
        self.assertEqual("집중", fields["tag"])
        self.assertIsNone(export.detail_fields(details, "다른 항목"))
        details[7] = "2026.02.31~진행 중"
        self.assertIsNone(export.detail_fields(details, "연습"))

    def test_another_app_is_never_tapped(self):
        with patch.object(export, "current_app", return_value="example.other", create=True), \
                patch.object(export, "tap", create=True) as tap:
            with self.assertRaises(export.Stopped):
                export.press_box(box("타임라인", 720, 2800, 400))
            tap.assert_not_called()

    def test_detail_without_tag_still_keeps_the_upcoming_date(self):
        texts = ["공부", "정보\n탭 3개 중 1번째", "반복 주기 및 시간", "평일",
                 "진행 기간", "2027. 1. 8 ~ 진행예정", "메모"]
        self.assertEqual({"start": "2027-01-08", "end": ""}, export.detail_fields(texts, "공부"))
        texts[-2] = "2027.01.08~2027.02.28"
        self.assertEqual("2027-02-28", export.detail_fields(texts, "공부")["end"])

    def test_incomplete_lower_card_gets_color_when_fully_visible_next(self):
        first = [box("진행 중 2", 170, 405, 230), box("기본\n2", 720, 720, 1330),
                 box("매일\n산책", 381, 2440, 650, 141)]
        second = [box("매일\n산책", 381, 1310, 650, 617), box("매일\n정리", 381, 2000, 650, 617)]
        records = []
        with patch.object(export, "screenshot", create=True), patch.dict(os.environ, ROUTINE_COLORS="1"), \
                patch.object(export, "press_box"), patch.object(export, "read_timeline", return_value=first), \
                patch.object(export, "move", return_value=second), patch.object(export,"top"), \
                patch.object(export, "page_colors", side_effect=[{}, {(381,1310): 3, (381,2000): 1}]):
            export.collect_status(first,1440,3120,"진행 중",records,"2026-12-31",False)
        self.assertEqual([3,1], [item.get("color") for item in records])

    def test_same_name_in_two_tags_and_an_overlapping_card(self):
        start = [box("진행 중 3", 170, 405, 230), box("학교\n1", 720, 720, 1330),
                 box("매일\n산책", 381, 1090, 650, 617), box("집\n2", 720, 1540, 1330),
                 box("매일\n산책", 381, 1910, 650, 617)]
        scrolled = [box("매일\n산책", 381, 940, 650, 617), box("매일\n운동", 381, 1600, 650, 617)]
        result = []
        with patch.object(export, "press_box"), patch.object(export, "read_timeline", return_value=start), \
                patch.object(export, "move", return_value=scrolled), patch.object(export, "top"), \
                patch.object(export, "inspect_card", side_effect=[
                    (dict(start="2026-01-01"), start), (dict(start="2026-01-01"), start),
                    (dict(start="2026-01-01"), scrolled)]) as inspect:
            export.collect_status(start, 1440, 3120, "진행 중", result, "2026-12-31", True)
        self.assertEqual([1090,1910,1600], [c.args[0]["y"] for c in inspect.call_args_list])
        self.assertEqual([("학교","산책"),("집","산책"),("집","운동")],
                         [(r["tag"], r["title"]) for r in result])
        self.assertEqual(3, len({r["id"] for r in result}))

    def test_same_named_history_does_not_overwrite_current_routine(self):
        result = []
        for state, first, last in [("진행 중", "2026-12-01", ""), ("종료됨", "2026-01-01", "2026-02-01")]:
            page = [box(state + " 1", 170, 405, 230), box("매일\n산책", 381, 1573, 650, 617)]
            with patch.object(export, "press_box"), patch.object(export, "read_timeline", return_value=page), \
                    patch.object(export, "top"), patch.object(export, "inspect_card",
                        return_value=(dict(start=first, end=last, tag="집"), page)):
                export.collect_status(page, 1440, 3120, state, result, "2026-12-31", True)
        self.assertNotEqual(result[0]["id"], result[1]["id"])
        self.assertEqual(["active","ended"], [r["status"] for r in result])

    def test_tag_at_bottom_does_not_reclassify_overlap_or_stop_a_page_early(self):
        first = [box("진행 중 3", 170,405,230), box("오전\n1",720,1180,1330),
                 box("매일\n산책",381,1800,650,617), box("저녁\n2",720,2230,1330)]
        second = [box("매일\n산책",381,830,650,617), box("저녁\n2",720,1260,1330),
                  box("매달\n리뷰",381,1740,650,617)]
        last = [box("매달\n리뷰",381,770,650,617), box("평일\n운동",381,1490,650,617)]
        records = []
        with patch.object(export, "press_box"), patch.object(export, "read_timeline", return_value=first), \
                patch.object(export, "move", side_effect=[second, last]), patch.object(export, "top"):
            export.collect_status(first, 1440, 3120, "진행 중", records, "2026-12-31", False)
        self.assertEqual([("오전","산책"),("저녁","리뷰"),("저녁","운동")],
                         [(r["tag"], r["title"]) for r in records])

    def test_duplicate_detail_observations_do_not_consume_a_status_slot(self):
        first = [box("진행 중 2",170,405,230), box("오전\n1",720,1180,1330),
                 box("매일\n공부",381,1573,650,617), box("매일\n공부",1059,1573,650,617)]
        second = [box("저녁\n1",720,1150,1330), box("매일\n휴식",381,1573,650,617)]
        records = []
        with patch.object(export, "press_box"), patch.object(export, "read_timeline", return_value=first), \
                patch.object(export, "move", return_value=second), patch.object(export, "top"), \
                patch.object(export, "inspect_card", side_effect=[
                    (dict(start="2026-01-01", tag="오전"), first), (dict(start="2026-01-01", tag="오전"), first),
                    (dict(start="2026-01-02", tag="저녁"), second)]):
            export.collect_status(first, 1440, 3120, "진행 중", records, "2026-12-31", True)
        self.assertEqual(["공부", "휴식"], [r["title"] for r in records])

    def test_ended_cards_with_same_title_tag_and_different_periods_remain_distinct(self):
        page = [box("종료됨 2", 170, 405, 230), box("집\n2", 720, 1180, 1330),
                box("매일\n산책", 381, 1573, 650, 617), box("매일\n산책", 1059, 1573, 650, 617)]
        records = []
        with patch.object(export, "press_box"), patch.object(export, "read_timeline", return_value=page), \
                patch.object(export, "move", return_value=page), patch.object(export, "top"), \
                patch.object(export, "inspect_card", side_effect=[
                    (dict(start="2026-01-01", end="2026-02-01"), page),
                    (dict(start="2026-04-01", end="2026-04-30"), page)]) as inspect:
            export.collect_status(page, 1440, 3120, "종료됨", records, "2026-12-31", True)
        self.assertEqual([381, 1059], [c.args[0]["x"] for c in inspect.call_args_list])
        self.assertEqual(2, len({r["id"] for r in records}))

    def test_header_can_scroll_out_without_confusing_home_or_grid_controls(self):
        tabs = [box("홈\n탭 3개 중 1번째", 230, 2830, 400), box("타임라인\n탭 3개 중 2번째", 720, 2830, 400)]
        cards = [box("평일\n연습", 381, 1573, 650, 617)]
        chips = [box(f"{label} 1", 180 + i * 255, 236, 235) for i, label in enumerate(export.STATUSES)]
        self.assertTrue(export.timeline(tabs + chips + cards, 3120))
        self.assertFalse(export.timeline(tabs + [box("전체 2", 160, 920, 180)], 3120))
        self.assertFalse(export.timeline(tabs + [box("오늘의 할 일\n1/2", 720, 720, 1356)] + cards, 3120))

    def test_only_navigation_targets_and_no_overwriting_previous_output(self):
        tabs = [box("홈\n탭 3개 중 1번째", 230, 2830, 400), box("타임라인\n탭 3개 중 2번째", 720, 2830, 400)]
        home = tabs + [box("✅ 오늘의 할 일\n1/1", 720, 720, 1356),
                       box("+ 할 일 추가", 720, 870, 1356), box("예시", 720, 1020, 1356)]
        timeline = tabs + [box("타임라인", 140, 220, 260), box("태그 관리", 1290, 405, 150),
                           box("진행 중 1", 170, 405, 230), box("학습\n1", 720, 1180, 1330),
                           box("매일\n발표", 381, 1573, 650, 617)]
        detail = [box(t, 720, y, 400) for y, t in enumerate(["정보\n탭 3개 중 1번째", "발표",
                  "반복 주기 및 시간", "매일", "진행 기간", "2026.02.06~진행 중", "태그", "학습"])]
        with tempfile.TemporaryDirectory() as directory:
            target = Path(directory) / "result.json"
            with patch.dict(os.environ, ROUTINE_EXPORT=str(target), ROUTINE_DETAILS="1"), \
                    patch.object(export, "current_app", return_value=export.PACKAGE, create=True), \
                    patch.object(export, "ensure_device", return_value=dict(w=1440,h=3120,id="phone"), create=True), \
                    patch.object(export, "screen", side_effect=[home, timeline, timeline, detail, timeline, timeline, home], create=True), \
                    patch.object(export, "back", create=True) as back, patch.object(export, "tap", create=True) as tap:
                export.main()
                data = json.loads(target.read_text(encoding="utf-8"))
                self.assertEqual("2026-02-06", data["items"][0]["start"])
                self.assertEqual("todo:" + data["todos"][0]["id"], data["checks"][0])
                self.assertEqual([(720,2830),(170,405),(381,1573),(170,405),(230,2830)],
                                 [call.args for call in tap.call_args_list])
                back.assert_called_once()
                with self.assertRaises(export.Stopped):
                    export.main()


if __name__ == "__main__":
    unittest.main()
