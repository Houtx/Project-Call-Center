from __future__ import annotations

import datetime as dt
import http.client
import ipaddress
import json
import re
import sqlite3
import struct
import tempfile
import threading
import unittest
import urllib.parse
from pathlib import Path
from zoneinfo import ZoneInfo

from city_geo import CityGeoResolver, format_china_city_region
from ip_geo import (
    XDB_HEADER_LENGTH,
    XDB_VECTOR_INDEX_LENGTH,
    IpGeoResolver,
    XdbSearcher,
    parse_ip2region_text,
)
from telemetry_server import (
    Config,
    TelemetryDatabase,
    TelemetryServer,
    business_today,
    encode_password,
    ipv6_prefix,
    masked_ip,
    regions_match,
    resolve_business_timezone,
    select_preferred_ip,
    validate_payload,
    validate_announcement,
    verify_password,
)


def build_synthetic_prefectures(path: Path) -> None:
    """Build a minimal China prefectures GeoJSON for unit tests."""
    def box_feature(code: str, name: str, w: float, s: float, e: float, n: float) -> dict:
        return {
            "type": "Feature",
            "properties": {"区划码": code, "地名": name, "id": code, "name": name},
            "geometry": {
                "type": "Polygon",
                "coordinates": [[[w, s], [e, s], [e, n], [w, n], [w, s]]],
            },
        }

    xuzhou = {
        "type": "Feature",
        "properties": {"区划码": "320300", "地名": "徐州市", "id": "320300", "name": "Xuzhou"},
        "geometry": {
            "type": "Polygon",
            "coordinates": [
                [[116.3, 34.0], [118.0, 34.0], [118.0, 35.0], [116.3, 35.0], [116.3, 34.0]],
                [[116.9, 34.4], [117.1, 34.4], [117.1, 34.5], [116.9, 34.5], [116.9, 34.4]],
            ],
        },
    }
    collection = {
        "type": "FeatureCollection",
        "features": [
            xuzhou,
            box_feature("320100", "南京市", 118.3, 31.2, 119.3, 32.6),
            box_feature("310000", "上海市", 120.8, 30.6, 122.0, 31.9),
            box_feature("110000", "北京市", 115.4, 39.4, 117.5, 41.1),
            box_feature("150200", "包头市", 109.5, 40.4, 110.5, 41.2),
        ],
    }
    path.write_text(json.dumps(collection, ensure_ascii=False), encoding="utf-8")


def build_synthetic_xdb(path: Path, ip_version: int, entries: list[tuple[str, str]]) -> None:
    """Build a minimal valid ip2region v3 .xdb file for unit tests."""
    vector_index = bytearray(XDB_VECTOR_INDEX_LENGTH)
    data_section = bytearray()
    data_base = XDB_HEADER_LENGTH + XDB_VECTOR_INDEX_LENGTH
    data_offsets: dict[str, tuple[int, int]] = {}

    parsed_entries = []
    for cidr, region_text in entries:
        network = ipaddress.ip_network(cidr, strict=False)
        if region_text not in data_offsets:
            encoded = region_text.encode("utf-8")
            ptr = data_base + len(data_section)
            data_section.extend(encoded)
            data_offsets[region_text] = (len(encoded), ptr)
        parsed_entries.append((network, data_offsets[region_text]))

    parsed_entries.sort(key=lambda item: (item[0].network_address.packed, item[0].broadcast_address.packed))
    index_size = 14 if ip_version == 4 else 38
    start_index_ptr = data_base + len(data_section)
    index_section = bytearray()
    buckets: dict[tuple[int, int], list[int]] = {}

    for idx, (network, (data_len, data_ptr)) in enumerate(parsed_entries):
        entry_offset = start_index_ptr + idx * index_size
        start_bytes = network.network_address.packed
        end_bytes = network.broadcast_address.packed
        if ip_version == 4:
            index_section.extend(
                struct.pack(
                    "<IIHI",
                    int(network.network_address),
                    int(network.broadcast_address),
                    data_len,
                    data_ptr,
                )
            )
        else:
            index_section.extend(start_bytes)
            index_section.extend(end_bytes)
            index_section.extend(struct.pack("<HI", data_len, data_ptr))
        key = (start_bytes[0], start_bytes[1])
        buckets.setdefault(key, []).append(entry_offset)

    for (b0, b1), offsets in buckets.items():
        slot = (b0 * 256 + b1) * 8
        struct.pack_into("<II", vector_index, slot, offsets[0], offsets[-1])

    end_index_ptr = start_index_ptr + max(0, len(index_section) - index_size)
    header = bytearray(XDB_HEADER_LENGTH)
    struct.pack_into("<HHIIIHH", header, 0, 3, 1, 0, start_index_ptr, end_index_ptr, ip_version, 4)
    path.write_bytes(bytes(header) + bytes(vector_index) + bytes(data_section) + bytes(index_section))


def payload(identifier: str = "8d21d0ef-23ae-4df0-a090-6b7d44d4a111") -> dict:
    now_utc = dt.datetime.now(dt.timezone.utc).replace(microsecond=0)
    today_iso = business_today().isoformat()
    return {
        "anonymousId": identifier,
        "date": today_iso,
        "appVersion": "0.6.6",
        "androidApi": 35,
        "mode": "offline",
        "locale": "zh-CN",
        "timezone": "Asia/Shanghai",
        "dailyMetrics": [
            {
                "date": today_iso,
                "mode": "offline",
                "callCount": 4,
                "connectedCount": 2,
                "notConnectedCount": 1,
                "unknownCount": 1,
                "totalDurationSeconds": 180,
            }
        ],
        "locations": [
            {
                "date": today_iso,
                "latitudeE7": 312_304_160,
                "longitudeE7": 1_214_737_010,
                "accuracyMeters": 32.5,
                "capturedAt": now_utc.isoformat().replace("+00:00", "Z"),
            }
        ],
    }


class TelemetryServerTest(unittest.TestCase):
    def test_announcement_validation_and_storage(self) -> None:
        self.assertEqual(("系统 维护", "第一行\n第二行"), validate_announcement(
            "  系统   维护  ",
            "第一行\r\n第二行\n",
        ))
        with self.assertRaisesRegex(ValueError, "不能为空"):
            validate_announcement("", "正文")
        with self.assertRaisesRegex(ValueError, "不能超过"):
            validate_announcement("标题", "内容" * 1_001)

        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "telemetry.sqlite3"
            database = TelemetryDatabase(
                path,
                b"identifier-secret",
                30,
                encode_password("initial administrator password"),
            )
            self.assertIsNone(database.latest_announcement())
            first = database.publish_announcement("第一则公告", "请阅读第一则公告。")
            second = database.publish_announcement("第二则公告", "请阅读第二则公告。")
            self.assertEqual(1, first["id"])
            self.assertEqual(1, first["revision"])
            self.assertTrue(first["active"])
            self.assertEqual(second, database.latest_announcement())
            stored = database.announcements()
            self.assertEqual([second["id"], first["id"]], [item["id"] for item in stored])
            self.assertTrue(stored[0]["active"])
            self.assertFalse(stored[1]["active"])

            updated = database.update_announcement(second["id"], "第二则公告（修订）", "修订后的正文。")
            self.assertIsNotNone(updated)
            self.assertEqual(2, updated["revision"])
            self.assertTrue(updated["active"])
            self.assertEqual(updated, database.latest_announcement())
            self.assertIsNone(database.update_announcement(999, "不存在", "不会保存"))
            self.assertFalse(database.delete_announcement(999))
            self.assertTrue(database.delete_announcement(second["id"]))
            self.assertIsNone(database.latest_announcement())
            self.assertFalse(database.announcements()[0]["active"])

    def test_legacy_announcement_table_is_migrated_without_losing_data(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "telemetry.sqlite3"
            with sqlite3.connect(path) as database:
                database.executescript(
                    """
                    CREATE TABLE announcements (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        title TEXT NOT NULL,
                        content TEXT NOT NULL,
                        published_at TEXT NOT NULL
                    );
                    INSERT INTO announcements (title, content, published_at)
                    VALUES ('旧公告一', '正文一', '2026-09-01T01:00:00Z');
                    INSERT INTO announcements (title, content, published_at)
                    VALUES ('旧公告二', '正文二', '2026-09-02T01:00:00Z');
                    """
                )

            migrated = TelemetryDatabase(
                path,
                b"identifier-secret",
                30,
                encode_password("initial administrator password"),
            )
            items = migrated.announcements()
            self.assertEqual([2, 1], [item["id"] for item in items])
            self.assertEqual([True, False], [item["active"] for item in items])
            self.assertEqual([1, 1], [item["revision"] for item in items])
            self.assertEqual(items[0]["publishedAt"], items[0]["updatedAt"])

            self.assertTrue(migrated.delete_announcement(2))
            reopened = TelemetryDatabase(
                path,
                b"identifier-secret",
                30,
                encode_password("initial administrator password"),
            )
            self.assertIsNone(reopened.latest_announcement())

    def test_password_hash_round_trip(self) -> None:
        encoded = encode_password("correct horse battery staple")
        self.assertTrue(verify_password("correct horse battery staple", encoded))
        self.assertFalse(verify_password("incorrect password", encoded))

    def test_ip_masking(self) -> None:
        self.assertEqual("203.0.113.*", masked_ip("203.0.113.89"))
        self.assertEqual("2001:db8:abcd::/48", masked_ip("2001:db8:abcd:12::5"))
        self.assertEqual("unknown", masked_ip("not-an-ip"))

    def test_business_timezone_follows_os_or_override(self) -> None:
        self.assertIsNotNone(resolve_business_timezone(""))
        self.assertEqual(ZoneInfo("America/New_York"), resolve_business_timezone("America/New_York"))
        self.assertEqual(ZoneInfo("Asia/Shanghai"), resolve_business_timezone("Asia/Shanghai"))
        with self.assertRaisesRegex(ValueError, "TELEMETRY_TIMEZONE"):
            resolve_business_timezone("Invalid/Timezone")

        east_tz = ZoneInfo("Pacific/Kiritimati")  # UTC+14
        west_tz = ZoneInfo("Pacific/Pago_Pago")   # UTC-11 (25 hours behind Kiritimati)
        east_today = business_today(east_tz)
        west_today = business_today(west_tz)
        self.assertNotEqual(east_today, west_today)

        with tempfile.TemporaryDirectory() as directory:
            east_db = TelemetryDatabase(
                Path(directory) / "east.sqlite3",
                b"secret",
                30,
                encode_password("initial administrator password"),
                business_timezone=east_tz,
            )
            west_db = TelemetryDatabase(
                Path(directory) / "west.sqlite3",
                b"secret",
                30,
                encode_password("initial administrator password"),
                business_timezone=west_tz,
            )
            self.assertEqual(east_today.isoformat(), east_db.dashboard(7)["serverDate"])
            self.assertEqual(west_today.isoformat(), west_db.dashboard(7)["serverDate"])

            # Cross-timezone client (UTC+14) reporting into a UTC-11 server is accepted cleanly
            now_utc = dt.datetime.now(dt.timezone.utc).replace(microsecond=0)
            cross_tz_payload = {
                **payload(),
                "date": east_today.isoformat(),
                "timezone": "Pacific/Kiritimati",
                "dailyMetrics": [
                    {
                        "date": east_today.isoformat(),
                        "mode": "offline",
                        "callCount": 2,
                        "connectedCount": 1,
                        "notConnectedCount": 1,
                        "unknownCount": 0,
                        "totalDurationSeconds": 30,
                    }
                ],
                "locations": [
                    {
                        "date": east_today.isoformat(),
                        "latitudeE7": 19_000_000,
                        "longitudeE7": -1_574_000_000,
                        "accuracyMeters": 20.0,
                        "capturedAt": now_utc.isoformat().replace("+00:00", "Z"),
                    }
                ],
            }
            validated = validate_payload(cross_tz_payload, today=west_db.today())
            self.assertEqual(east_today.isoformat(), validated["date"])

    def test_payload_accepts_legacy_release_and_rejects_invalid_fields(self) -> None:
        valid = payload()
        self.assertEqual(4, validate_payload(valid)["dailyMetrics"][0]["callCount"])
        legacy = {
            "a": valid["anonymousId"],
            "b": valid["date"],
            "c": valid["androidApi"],
            "d": valid["mode"],
            "e": valid["locale"],
            "f": valid["timezone"],
            "g": [
                {
                    "a": valid["dailyMetrics"][0]["date"],
                    "b": valid["dailyMetrics"][0]["mode"],
                    "c": valid["dailyMetrics"][0]["callCount"],
                    "d": valid["dailyMetrics"][0]["connectedCount"],
                    "e": valid["dailyMetrics"][0]["notConnectedCount"],
                    "f": valid["dailyMetrics"][0]["unknownCount"],
                    "g": valid["dailyMetrics"][0]["totalDurationSeconds"],
                }
            ],
        }
        normalized_legacy = validate_payload(legacy)
        self.assertEqual("legacy", normalized_legacy["appVersion"])
        self.assertEqual(4, normalized_legacy["dailyMetrics"][0]["callCount"])
        legacy["h"] = [dict(zip("abcde", valid["locations"][0].values()))]
        normalized_v074 = validate_payload(legacy)
        self.assertEqual("0.7.4", normalized_v074["appVersion"])
        self.assertEqual(valid["locations"], normalized_v074["locations"])
        with tempfile.TemporaryDirectory() as directory:
            database = TelemetryDatabase(Path(directory) / "test.sqlite3", b"secret", 30, encode_password("test-password"))
            database.ingest(normalized_v074, "127.0.0.1", "CN")
            database.ingest(normalized_v074, "127.0.0.1", "CN")
            with sqlite3.connect(Path(directory) / "test.sqlite3") as db:
                self.assertEqual(1, db.execute("SELECT COUNT(*) FROM installation_locations").fetchone()[0])
        legacy["h"][0]["b"] = 900_000_001
        with self.assertRaisesRegex(ValueError, "out of range"):
            validate_payload(legacy)
        legacy["h"][0]["extra"] = True
        with self.assertRaisesRegex(ValueError, "invalid"):
            validate_payload(legacy)
        api_26 = payload()
        api_26["androidApi"] = 26
        self.assertEqual(26, validate_payload(api_26)["androidApi"])
        valid["phone"] = "13800138000"
        with self.assertRaisesRegex(ValueError, "unsupported fields"):
            validate_payload(valid)
        invalid = payload()
        invalid["dailyMetrics"][0]["connectedCount"] = 4
        with self.assertRaisesRegex(ValueError, "must equal"):
            validate_payload(invalid)

    def test_payload_validates_location_bounds_accuracy_and_timestamp(self) -> None:
        valid = validate_payload(payload())
        self.assertEqual(312_304_160, valid["locations"][0]["latitudeE7"])
        self.assertEqual(32.5, valid["locations"][0]["accuracyMeters"])

        for field, value in (
            ("latitudeE7", 900_000_001),
            ("longitudeE7", -1_800_000_001),
            ("accuracyMeters", float("inf")),
            ("accuracyMeters", -1),
        ):
            invalid = payload()
            invalid["locations"][0][field] = value
            with self.assertRaisesRegex(ValueError, "out of range"):
                validate_payload(invalid)
        invalid = payload()
        invalid["locations"][0]["capturedAt"] = "2026-09-18 12:00:00"
        with self.assertRaisesRegex(ValueError, "timezone"):
            validate_payload(invalid)

    def test_ingest_is_idempotent_and_dashboard_is_aggregated(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            database = TelemetryDatabase(
                Path(directory) / "telemetry.sqlite3",
                b"identifier-secret",
                30,
                encode_password("initial administrator password"),
            )
            report = validate_payload(payload())
            database.ingest(report, "203.0.113.89", "CN")
            database.ingest(report, "203.0.113.89", "CN")
            dashboard = database.dashboard(30)
            self.assertEqual(1, dashboard["metrics"]["activeToday"])
            self.assertEqual(1, dashboard["metrics"]["observedInstallations"])
            self.assertEqual(4, dashboard["metrics"]["callCount"])
            self.assertEqual(4, dashboard["metrics"]["callsToday"])
            self.assertEqual(2, dashboard["metrics"]["connectedToday"])
            self.assertEqual(1, dashboard["metrics"]["locatedDevices"])
            self.assertEqual("0.6.6", dashboard["metrics"]["latestVersion"])
            self.assertEqual(1, dashboard["metrics"]["latestVersionDevices"])
            self.assertAlmostEqual(1.0, dashboard["metrics"]["latestVersionRate"])
            self.assertIn("not_connected", dashboard["trend"][-1])
            self.assertEqual(1, dashboard["trend"][-1]["not_connected"])
            self.assertEqual("203.0.113.*", dashboard["recent"][0]["ip_masked"])
            self.assertEqual("203.0.113.89", dashboard["recent"][0]["ip_address"])
            self.assertEqual("未知", dashboard["recent"][0]["ip_region"])
            self.assertEqual("未知", dashboard["recent"][0]["ip_isp"])
            self.assertEqual(4, dashboard["recent"][0]["call_count"])
            self.assertTrue(dashboard["recent"][0]["has_location"])
            self.assertEqual(1, dashboard["recent"][0]["active_days"])
            self.assertNotIn(report["anonymousId"], str(dashboard))

            # Same device reporting on a previous day is deduplicated to 1 recent row with active_days=2
            yesterday = (business_today() - dt.timedelta(days=1)).isoformat()
            prev_report = payload()
            prev_report["date"] = yesterday
            prev_report["dailyMetrics"] = [{
                "date": yesterday,
                "mode": "offline",
                "callCount": 3,
                "connectedCount": 1,
                "notConnectedCount": 2,
                "unknownCount": 0,
                "totalDurationSeconds": 45,
            }]
            prev_report["locations"] = []
            database.ingest(validate_payload(prev_report), "203.0.113.89", "CN")
            dedup_dashboard = database.dashboard(30)
            self.assertEqual(1, len(dedup_dashboard["recent"]))
            self.assertEqual(2, dedup_dashboard["recent"][0]["active_days"])
            self.assertEqual(7, dedup_dashboard["recent"][0]["call_count"])
            self.assertEqual(3, dedup_dashboard["metrics"]["callsYesterday"])
            self.assertEqual(1, dedup_dashboard["metrics"]["connectedYesterday"])
            self.assertEqual(1, dedup_dashboard["metrics"]["activeYesterday"])
            map_devices = database.map_data(30, 14, (120, 30, 123, 33))
            self.assertEqual("devices", map_devices["mode"])
            self.assertEqual(1, len(map_devices["items"]))
            self.assertEqual(7, map_devices["items"][0]["calls"])
            self.assertEqual(1, map_devices["items"][0]["devices"])

            second = payload("5f3094e4-439a-49f7-a3a6-8af0f86c5c22")
            second["locations"][0]["latitudeE7"] += 100
            second["locations"][0]["longitudeE7"] += 100
            database.ingest(validate_payload(second), "203.0.113.90", "CN")
            clusters = database.map_data(30, 8, (120, 30, 123, 33))
            self.assertEqual("clusters", clusters["mode"])
            self.assertEqual(1, len(clusters["items"]))
            self.assertEqual(2, clusters["items"][0]["devices"])
            self.assertEqual(11, clusters["items"][0]["calls"])

            with database.connection() as stored:
                location_count = stored.execute(
                    "SELECT COUNT(*) AS value FROM installation_locations"
                ).fetchone()["value"]
            self.assertEqual(2, location_count)

    def test_device_search_and_track_include_profile_and_history_metadata(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            database = TelemetryDatabase(
                Path(directory) / "telemetry.sqlite3",
                b"identifier-secret",
                30,
                encode_password("initial administrator password"),
            )
            today = business_today()
            older_date = (today - dt.timedelta(days=10)).isoformat()
            recent_date = today.isoformat()

            located_payload = payload("11111111-1111-4111-8111-111111111111")
            located_payload.update({
                "date": recent_date,
                "appVersion": "0.7.7",
                "mode": "offline",
                "dailyMetrics": [{
                    "date": older_date,
                    "mode": "offline",
                    "callCount": 6,
                    "connectedCount": 3,
                    "notConnectedCount": 3,
                    "unknownCount": 0,
                    "totalDurationSeconds": 180,
                }],
                "locations": [{
                    "date": older_date,
                    "latitudeE7": 312_304_160,
                    "longitudeE7": 1_214_737_010,
                    "accuracyMeters": 14.5,
                    "capturedAt": f"{older_date}T09:00:00Z",
                }],
            })
            unlocated_payload = payload("22222222-2222-4222-8222-222222222222")
            unlocated_payload.update({
                "date": recent_date,
                "appVersion": "0.7.6",
                "mode": "online",
                "locations": [],
            })
            database.ingest(validate_payload(located_payload), "203.0.113.10", "CN")
            database.ingest(validate_payload(unlocated_payload), "203.0.113.11", "CN")

            dashboard = database.dashboard(30)
            recent_by_version = {row["app_version"]: row for row in dashboard["recent"]}
            located_key = recent_by_version["0.7.7"]["device_key"]
            unlocated_key = recent_by_version["0.7.6"]["device_key"]
            self.assertEqual(64, len(located_key))
            self.assertEqual(located_key[:10], recent_by_version["0.7.7"]["installation"])

            # Search by uppercase 6-char prefix
            search_res = database.search_devices(located_key[:6].upper(), limit=10)
            self.assertFalse(search_res["truncated"])
            self.assertEqual(1, len(search_res["matches"]))
            match = search_res["matches"][0]
            self.assertEqual(located_key, match["deviceKey"])
            self.assertEqual(located_key[:10], match["installation"])
            self.assertEqual("0.7.7", match["appVersion"])
            self.assertEqual("offline", match["mode"])
            self.assertEqual(1, match["locationCount"])
            self.assertEqual(older_date, match["latestLocationDate"])
            self.assertAlmostEqual(31.230416, match["latestLatitude"], places=5)

            # Search device without location
            unlocated_res = database.search_devices(unlocated_key[:10], limit=10)
            self.assertEqual(1, len(unlocated_res["matches"]))
            self.assertEqual(0, unlocated_res["matches"][0]["locationCount"])
            self.assertIsNone(unlocated_res["matches"][0]["latestLocationDate"])

            # Track for narrow range (today only) still exposes historical latestLocationDate
            empty_window_track = database.device_track(located_key, recent_date, recent_date)
            self.assertEqual(0, empty_window_track["totalPoints"])
            self.assertTrue(empty_window_track["device"]["exists"])
            self.assertEqual(older_date, empty_window_track["device"]["latestLocationDate"])
            self.assertEqual(1, empty_window_track["device"]["locationCount"])

            # Track for historical range returns the location and daily metrics
            full_track = database.device_track(located_key, older_date, recent_date)
            self.assertEqual(1, full_track["totalPoints"])
            self.assertEqual(6, full_track["metrics"]["calls"])
            self.assertEqual(older_date, full_track["points"][0]["date"])

            # Track for non-existent device clearly marks exists = False
            missing_track = database.device_track("0000000000", older_date, recent_date)
            self.assertEqual(0, missing_track["totalPoints"])
            self.assertFalse(missing_track["device"]["exists"])

    def test_location_retention_cleanup_runs_during_ingest(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            database = TelemetryDatabase(
                Path(directory) / "telemetry.sqlite3",
                b"identifier-secret",
                30,
                encode_password("initial administrator password"),
            )
            with database.connection() as stored:
                stored.execute(
                    """
                    INSERT INTO installation_locations (
                        install_hash, location_date, latitude_e7, longitude_e7,
                        accuracy_meters, captured_at, updated_at
                    ) VALUES ('old-install', '2020-01-01', 0, 0, 1, '2020-01-01T00:00:00Z', '2020-01-01T00:00:00Z')
                    """
                )
            database.ingest(validate_payload(payload()), "203.0.113.89", "CN")
            with database.connection() as stored:
                old_count = stored.execute(
                    "SELECT COUNT(*) AS value FROM installation_locations WHERE install_hash = 'old-install'"
                ).fetchone()["value"]
            self.assertEqual(0, old_count)

    def test_changed_admin_password_persists_and_increments_session_version(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "telemetry.sqlite3"
            initial_hash = encode_password("initial administrator password")
            database = TelemetryDatabase(path, b"identifier-secret", 30, initial_hash)

            stored_hash, session_version = database.admin_auth_state()
            self.assertTrue(verify_password("initial administrator password", stored_hash))
            self.assertEqual(1, session_version)
            self.assertIsNone(database.change_admin_password("incorrect password", "replacement password value"))
            self.assertEqual(2, database.change_admin_password(
                "initial administrator password",
                "replacement password value",
            ))

            reopened = TelemetryDatabase(
                path,
                b"identifier-secret",
                30,
                encode_password("different environment seed"),
            )
            replacement_hash, session_version = reopened.admin_auth_state()
            self.assertTrue(verify_password("replacement password value", replacement_hash))
            self.assertFalse(verify_password("different environment seed", replacement_hash))
            self.assertEqual(2, session_version)

    def test_password_change_replaces_session_and_invalidates_old_credentials(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            config = Config(
                bind_host="127.0.0.1",
                bind_port=0,
                database_path=Path(directory) / "telemetry.sqlite3",
                admin_username="admin",
                admin_password_hash=encode_password("initial administrator password"),
                session_secret=b"session-secret-for-tests",
                identifier_secret=b"identifier-secret-for-tests",
                retention_days=30,
                static_dir=Path(__file__).with_name("static"),
                secure_cookie=False,
            )
            server = TelemetryServer(config)
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            connection = http.client.HTTPConnection(*server.server_address, timeout=5)

            def request(
                method: str,
                path: str,
                values: dict[str, str] | None = None,
                cookie: str | None = None,
            ) -> tuple[int, dict[str, str], bytes]:
                body = urllib.parse.urlencode(values).encode() if values is not None else None
                headers = {"Content-Type": "application/x-www-form-urlencoded"}
                if cookie is not None:
                    headers["Cookie"] = cookie
                connection.request(method, path, body=body, headers=headers)
                response = connection.getresponse()
                response_headers = {name.lower(): value for name, value in response.getheaders()}
                return response.status, response_headers, response.read()

            try:
                status, headers, body = request("GET", "/assets/qrcode.js")
                self.assertEqual(200, status)
                self.assertEqual("text/javascript; charset=utf-8", headers["content-type"])
                self.assertIn(b"var qrcode=", body)
                status, headers, _ = request("GET", "/assets/leaflet.js")
                self.assertEqual(200, status)
                self.assertEqual("text/javascript; charset=utf-8", headers["content-type"])
                status, headers, _ = request("GET", "/assets/leaflet.css")
                self.assertEqual(200, status)
                self.assertEqual("text/css; charset=utf-8", headers["content-type"])
                self.assertEqual(204, request("GET", "/api/app/v1/announcement/latest")[0])
                self.assertEqual(401, request("GET", "/admin/api/announcements")[0])
                self.assertEqual(401, request(
                    "GET", "/admin/api/map?days=30&zoom=8&bbox=120,30,123,33"
                )[0])
                self.assertEqual(401, request("GET", "/admin/api/device/search?q=a1b2")[0])

                status, headers, _ = request(
                    "POST",
                    "/login",
                    {"username": "admin", "password": "initial administrator password"},
                )
                self.assertEqual(303, status)
                old_cookie = headers["set-cookie"].split(";", 1)[0]

                status, _, dashboard = request("GET", "/admin", cookie=old_cookie)
                self.assertEqual(200, status)
                self.assertIn(b"webrd02.is.autonavi.com", dashboard)
                self.assertIn("高德地图".encode(), dashboard)
                js_ver_match = re.search(rb'/assets/dashboard\.js\?v=([a-f0-9]{8})', dashboard)
                self.assertIsNotNone(js_ver_match)
                js_ver = js_ver_match.group(1).decode()
                status, ver_headers, _ = request("GET", f"/assets/dashboard.js?v={js_ver}")
                self.assertEqual(200, status)
                self.assertIn("immutable", ver_headers["cache-control"])
                csrf_match = re.search(rb'name="csrf" value="([a-f0-9]+)"', dashboard)
                self.assertIsNotNone(csrf_match)
                csrf = csrf_match.group(1).decode()

                status, _, body = request(
                    "GET",
                    "/admin/api/map?days=30&zoom=8&bbox=120,30,123,33",
                    cookie=old_cookie,
                )
                self.assertEqual(200, status)
                self.assertEqual("clusters", json.loads(body)["mode"])
                self.assertEqual(400, request(
                    "GET", "/admin/api/map?days=30&zoom=99&bbox=120,30,123,33", cookie=old_cookie
                )[0])

                # Map with custom date range
                status, _, body = request(
                    "GET",
                    "/admin/api/map?start_date=2026-08-01&end_date=2026-08-20&zoom=8&bbox=120,30,123,33",
                    cookie=old_cookie,
                )
                self.assertEqual(200, status)
                self.assertEqual("2026-08-01", json.loads(body)["startDate"])
                self.assertEqual("2026-08-20", json.loads(body)["endDate"])

                # Invalid date range (start > end)
                self.assertEqual(400, request(
                    "GET",
                    "/admin/api/map?start_date=2026-08-25&end_date=2026-08-20&zoom=8&bbox=120,30,123,33",
                    cookie=old_cookie,
                )[0])

                # Device search endpoint
                status, _, body = request(
                    "GET",
                    "/admin/api/device/search?q=a1b2&limit=5",
                    cookie=old_cookie,
                )
                self.assertEqual(200, status)
                search_resp = json.loads(body)
                self.assertEqual("a1b2", search_resp["query"])
                self.assertEqual([], search_resp["matches"])
                self.assertFalse(search_resp["truncated"])
                self.assertEqual(400, request(
                    "GET", "/admin/api/device/search?q=abc", cookie=old_cookie
                )[0])
                self.assertEqual(400, request(
                    "GET", "/admin/api/device/search?q=zzzz", cookie=old_cookie
                )[0])
                self.assertEqual(400, request(
                    "GET", "/admin/api/device/search?q=a1b2&limit=99", cookie=old_cookie
                )[0])

                # Device track endpoint
                status, _, body = request(
                    "GET",
                    "/admin/api/device/track?installation=a1b2c3d4e5&start_date=2026-08-01&end_date=2026-08-20",
                    cookie=old_cookie,
                )
                self.assertEqual(200, status)
                track_resp = json.loads(body)
                self.assertEqual("a1b2c3d4e5", track_resp["installation"])
                self.assertEqual(0, track_resp["totalPoints"])
                self.assertEqual(list, type(track_resp["points"]))
                self.assertFalse(track_resp["device"]["exists"])

                # Invalid device track installation
                self.assertEqual(400, request(
                    "GET",
                    "/admin/api/device/track?installation=invalid-not-hex!&days=7",
                    cookie=old_cookie,
                )[0])

                status, _, body = request(
                    "POST",
                    "/admin/api/announcements",
                    {"csrf": csrf, "title": "", "content": "公告正文"},
                    old_cookie,
                )
                self.assertEqual(400, status)
                self.assertIn("不能为空", json.loads(body)["message"])

                status, _, body = request(
                    "POST",
                    "/admin/api/announcements",
                    {"csrf": csrf, "title": "服务通知", "content": "请所有坐席阅读。"},
                    old_cookie,
                )
                self.assertEqual(201, status)
                published = json.loads(body)
                self.assertEqual("服务通知", published["title"])

                status, _, body = request("GET", "/api/app/v1/announcement/latest")
                self.assertEqual(200, status)
                self.assertEqual(published, json.loads(body))
                status, _, body = request("GET", "/admin/api/announcements", cookie=old_cookie)
                self.assertEqual(200, status)
                self.assertEqual([published], json.loads(body)["items"])

                self.assertEqual(401, request(
                    "PUT",
                    f"/admin/api/announcements/{published['id']}",
                    {"csrf": csrf, "title": "未授权", "content": "不能修改"},
                )[0])
                self.assertEqual(403, request(
                    "DELETE",
                    f"/admin/api/announcements/{published['id']}",
                    {"csrf": "wrong"},
                    old_cookie,
                )[0])

                status, _, body = request(
                    "PUT",
                    f"/admin/api/announcements/{published['id']}",
                    {"csrf": csrf, "title": "服务通知（修订）", "content": "请重新阅读。"},
                    old_cookie,
                )
                self.assertEqual(200, status)
                updated_announcement = json.loads(body)
                self.assertEqual(2, updated_announcement["revision"])
                self.assertTrue(updated_announcement["active"])
                self.assertEqual("服务通知（修订）", updated_announcement["title"])
                self.assertEqual(updated_announcement, json.loads(request(
                    "GET", "/api/app/v1/announcement/latest"
                )[2]))

                self.assertEqual(404, request(
                    "PUT",
                    "/admin/api/announcements/999",
                    {"csrf": csrf, "title": "不存在", "content": "不会修改"},
                    old_cookie,
                )[0])
                self.assertEqual(404, request(
                    "DELETE",
                    "/admin/api/announcements/999",
                    {"csrf": csrf},
                    old_cookie,
                )[0])

                status, _, body = request(
                    "POST",
                    "/admin/api/announcements",
                    {"csrf": csrf, "title": "临时公告", "content": "删除后不恢复旧公告。"},
                    old_cookie,
                )
                self.assertEqual(201, status)
                latest = json.loads(body)
                self.assertEqual(1, latest["revision"])
                self.assertEqual(200, request(
                    "DELETE",
                    f"/admin/api/announcements/{latest['id']}",
                    {"csrf": csrf},
                    old_cookie,
                )[0])
                self.assertEqual(204, request("GET", "/api/app/v1/announcement/latest")[0])

                status, headers, body = request(
                    "POST",
                    "/admin/api/password",
                    {
                        "csrf": csrf,
                        "currentPassword": "initial administrator password",
                        "newPassword": "replacement password value",
                    },
                    old_cookie,
                )
                self.assertEqual(200, status)
                self.assertEqual(b'{"changed":true}', body)
                new_cookie = headers["set-cookie"].split(";", 1)[0]
                self.assertNotEqual(old_cookie, new_cookie)

                self.assertEqual(303, request("GET", "/admin", cookie=old_cookie)[0])
                self.assertEqual(200, request("GET", "/admin", cookie=new_cookie)[0])
                self.assertEqual(303, request(
                    "POST",
                    "/login",
                    {"username": "admin", "password": "initial administrator password"},
                )[0])
                status, headers, _ = request(
                    "POST",
                    "/login",
                    {"username": "admin", "password": "replacement password value"},
                )
                self.assertEqual(303, status)
                self.assertEqual("/admin", headers["location"])
            finally:
                connection.close()
                server.shutdown()
                server.server_close()
                thread.join(timeout=5)

    def test_parse_ip2region_text_formats(self) -> None:
        self.assertEqual(("江苏省 宿迁市", "中国电信"), parse_ip2region_text("中国|江苏省|宿迁市|中国电信|CN"))
        self.assertEqual(("上海市", "中国联通"), parse_ip2region_text("中国|上海市|上海市|中国联通|CN"))
        self.assertEqual(("北京市", "中国移动"), parse_ip2region_text("中国|北京|北京市|中国移动|CN"))
        self.assertEqual(("吉林省 吉林市", "中国电信"), parse_ip2region_text("中国|吉林省|吉林市|中国电信|CN"))
        self.assertEqual(("Australia Victoria Melbourne", "未知"), parse_ip2region_text("Australia|Victoria|Melbourne|0|AU"))
        self.assertEqual(("内网/保留", "未知"), parse_ip2region_text("Reserved|Reserved|Reserved|0|0"))
        self.assertEqual(("内网/保留", "内网"), parse_ip2region_text("0|0|0|内网IP|内网IP"))
        self.assertEqual(("福建省 福州市", "电信"), parse_ip2region_text("中国|0|福建省|福州市|电信"))
        self.assertEqual(("未知", "未知"), parse_ip2region_text(""))

    def test_xdb_searcher_and_resolver_v4_v6_and_fallback(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            v4_db = Path(directory) / "v4.xdb"
            v6_db = Path(directory) / "v6.xdb"
            build_synthetic_xdb(
                v4_db,
                4,
                [
                    ("203.0.113.0/24", "中国|江苏省|宿迁市|中国电信|CN"),
                    ("198.51.100.0/24", "中国|广东省|深圳市|中国移动|CN"),
                ],
            )
            build_synthetic_xdb(
                v6_db,
                6,
                [
                    ("240e:3a4:3585::/48", "中国|江苏省|宿迁市|中国电信|CN"),
                    ("2409:8925:3469::/48", "中国|安徽省|合肥市|中国移动|CN"),
                ],
            )

            with XdbSearcher(v4_db, 4) as searcher:
                self.assertEqual("中国|江苏省|宿迁市|中国电信|CN", searcher.search(ipaddress.ip_address("203.0.113.89")))
            with XdbSearcher(v6_db, 6) as searcher:
                self.assertEqual("中国|安徽省|合肥市|中国移动|CN", searcher.search(ipaddress.ip_address("2409:8925:3469:d3::1")))

            resolver = IpGeoResolver(v4_db, v6_db)
            try:
                self.assertTrue(resolver.available)
                self.assertEqual(("江苏省 宿迁市", "中国电信"), resolver.lookup("203.0.113.89"))
                self.assertEqual(("广东省 深圳市", "中国移动"), resolver.lookup("198.51.100.*"))
                self.assertEqual(("江苏省 宿迁市", "中国电信"), resolver.lookup("240e:3a4:3585:7642::1"))
                self.assertEqual(("安徽省 合肥市", "中国移动"), resolver.lookup("2409:8925:3469::/48"))
                self.assertEqual(("内网/保留", "内网"), resolver.lookup("127.0.0.1"))
                self.assertEqual(("内网/保留", "内网"), resolver.lookup("10.3.0.8"))
                self.assertEqual(("未知", "未知"), resolver.lookup("not-an-ip"))
            finally:
                resolver.close()

            missing = IpGeoResolver(Path(directory) / "missing_v4.xdb", Path(directory) / "missing_v6.xdb")
            self.assertFalse(missing.available)
            self.assertEqual(("未知", "未知"), missing.lookup("203.0.113.89"))
            self.assertEqual(("内网/保留", "内网"), missing.lookup("192.168.1.1"))

    def test_select_preferred_ip_prefers_public_ipv4_and_unwraps_mapped(self) -> None:
        self.assertEqual("203.0.113.89", select_preferred_ip(["::ffff:203.0.113.89"]))
        self.assertEqual(
            "203.0.113.89",
            select_preferred_ip(["240e:3a4:3585::1, 10.0.0.5, 203.0.113.89"]),
        )
        self.assertEqual(
            "240e:3a4:3585::1",
            select_preferred_ip(["240.0.0.1", "240e:3a4:3585::1"]),
        )
        self.assertEqual("203.0.113.10", select_preferred_ip(["invalid"], fallback="203.0.113.10"))
        self.assertEqual("unknown", select_preferred_ip(["invalid"], fallback="bad"))

    def test_same_day_ipv4_priority_and_migration_backfill(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            db_path = Path(directory) / "legacy.sqlite3"
            v4_db = Path(directory) / "v4.xdb"
            v6_db = Path(directory) / "v6.xdb"
            build_synthetic_xdb(
                v4_db,
                4,
                [
                    ("203.0.113.0/24", "中国|江苏省|宿迁市|中国电信|CN"),
                    ("198.51.100.0/24", "中国|广东省|深圳市|中国移动|CN"),
                ],
            )
            build_synthetic_xdb(
                v6_db,
                6,
                [
                    ("240e:3a4:3585::/48", "中国|江苏省|徐州市|中国电信|CN"),
                    ("2409:8925:3469::/48", "中国|安徽省|合肥市|中国移动|CN"),
                ],
            )

            yesterday = (business_today() - dt.timedelta(days=1)).isoformat()
            with sqlite3.connect(db_path) as legacy:
                legacy.executescript(
                    """
                    CREATE TABLE installation_days (
                        install_hash TEXT NOT NULL,
                        active_date TEXT NOT NULL,
                        first_seen_at TEXT NOT NULL,
                        last_seen_at TEXT NOT NULL,
                        app_version TEXT NOT NULL,
                        android_api INTEGER NOT NULL,
                        mode TEXT NOT NULL,
                        locale TEXT NOT NULL,
                        timezone TEXT NOT NULL,
                        country_code TEXT NOT NULL,
                        ip_hash TEXT NOT NULL,
                        ip_masked TEXT NOT NULL,
                        PRIMARY KEY (install_hash, active_date)
                    );
                    """
                )
                legacy.execute(
                    """
                    INSERT INTO installation_days (
                        install_hash, active_date, first_seen_at, last_seen_at, app_version,
                        android_api, mode, locale, timezone, country_code, ip_hash, ip_masked
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        "legacyhash012345",
                        yesterday,
                        f"{yesterday}T08:00:00Z",
                        f"{yesterday}T08:00:00Z",
                        "0.7.5",
                        35,
                        "offline",
                        "zh-CN",
                        "Asia/Shanghai",
                        "CN",
                        "hash-old",
                        "198.51.100.*",
                    ),
                )

            resolver = IpGeoResolver(v4_db, v6_db)
            try:
                database = TelemetryDatabase(
                    db_path,
                    b"identifier-secret",
                    30,
                    encode_password("initial administrator password"),
                    ip_geo=resolver,
                )

                # Device A: IPv4 first, then IPv6 later same day -> IPv4 must be retained
                dev_a = validate_payload(payload("8d21d0ef-23ae-4df0-a090-6b7d44d4a111"))
                database.ingest(dev_a, "203.0.113.89", "CN")
                database.ingest(dev_a, "2409:8925:3469:d3::1", "CN")

                # Device B: IPv6 first, then IPv4 later same day -> upgrades to IPv4
                dev_b = validate_payload(payload("5f3094e4-439a-49f7-a3a6-8af0f86c5c22"))
                database.ingest(dev_b, "2409:8925:3469:d3::1", "CN")
                database.ingest(dev_b, "203.0.113.90", "CN")

                # Device C: IPv6 only -> retains IPv6
                dev_c = validate_payload(payload("a1b2c3d4-439a-49f7-a3a6-8af0f86c5c33"))
                database.ingest(dev_c, "240e:3a4:3585:7642::1", "CN")

                dashboard = database.dashboard(30)
                recent_by_ip = {row["ip_address"]: row for row in dashboard["recent"]}
                self.assertIn("198.51.100.*", recent_by_ip)
                self.assertEqual("广东省 深圳市", recent_by_ip["198.51.100.*"]["ip_region"])
                self.assertEqual("中国移动", recent_by_ip["198.51.100.*"]["ip_isp"])

                self.assertIn("203.0.113.89", recent_by_ip)
                self.assertEqual("江苏省 宿迁市", recent_by_ip["203.0.113.89"]["ip_region"])
                self.assertEqual("中国电信", recent_by_ip["203.0.113.89"]["ip_isp"])

                self.assertIn("203.0.113.90", recent_by_ip)
                self.assertEqual("江苏省 宿迁市", recent_by_ip["203.0.113.90"]["ip_region"])

                self.assertIn("240e:3a4:3585:7642::1", recent_by_ip)
                self.assertEqual("江苏省 徐州市", recent_by_ip["240e:3a4:3585:7642::1"]["ip_region"])
                self.assertNotIn("2409:8925:3469:d3::1", recent_by_ip)

                regions = {item["label"]: item["value"] for item in dashboard["dimensions"]["ipRegions"]}
                isps = {item["label"]: item["value"] for item in dashboard["dimensions"]["ipIsps"]}
                self.assertEqual(2, regions["江苏省 宿迁市"])
                self.assertEqual(1, regions["广东省 深圳市"])
                self.assertEqual(1, regions["江苏省 徐州市"])
                self.assertEqual(3, isps["中国电信"])
                self.assertEqual(1, isps["中国移动"])
            finally:
                resolver.close()

    def test_city_geo_resolver_and_helpers(self) -> None:
        self.assertEqual("北京市", format_china_city_region("110000", "北京市"))
        self.assertEqual("内蒙古 包头市", format_china_city_region("150200", "包头市"))
        self.assertEqual("江苏省 徐州市", format_china_city_region("320300", "徐州市"))
        self.assertEqual("240e:3a4:3585::/48", ipv6_prefix("240e:3a4:3585:7642::1", 48))
        self.assertEqual("240e:3a4:3500::/40", ipv6_prefix("240e:3a4:3585::/48", 40))
        self.assertIsNone(ipv6_prefix("203.0.113.89", 48))
        self.assertTrue(regions_match("江苏省 徐州市", "江苏省 徐州市"))
        self.assertTrue(regions_match("甘肃省", "甘肃省 兰州市"))
        self.assertFalse(regions_match("江苏省 宿迁市", "江苏省 徐州市"))
        self.assertTrue(regions_match("未知", "江苏省 徐州市"))

        with tempfile.TemporaryDirectory() as directory:
            geo_path = Path(directory) / "prefectures.json"
            build_synthetic_prefectures(geo_path)
            city_geo = CityGeoResolver(geo_path)
            self.assertTrue(city_geo.available)
            self.assertEqual("江苏省 徐州市", city_geo.lookup(34.68, 116.62))
            self.assertEqual("江苏省 南京市", city_geo.lookup(32.06, 118.80))
            self.assertEqual("上海市", city_geo.lookup(31.23, 121.47))
            self.assertEqual("内蒙古 包头市", city_geo.lookup(40.66, 109.84))
            # Point inside Xuzhou exterior hole -> excluded
            self.assertEqual("", city_geo.lookup(34.45, 117.00))
            # Point slightly outside Shanghai boundary within 0.05 deg tolerance -> coastal fallback
            self.assertEqual("上海市", city_geo.lookup(31.23, 122.02))
            # Outside China / far away
            self.assertEqual("", city_geo.lookup(0.0, 0.0))

            missing_city = CityGeoResolver(Path(directory) / "missing.json")
            self.assertFalse(missing_city.available)
            self.assertEqual("", missing_city.lookup(34.68, 116.62))

    def test_ipv6_three_tier_fusion_subnet_learning_and_ipv4_mismatch(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            db_path = Path(directory) / "fusion.sqlite3"
            v4_db = Path(directory) / "v4.xdb"
            v6_db = Path(directory) / "v6.xdb"
            geo_path = Path(directory) / "prefectures.json"
            build_synthetic_prefectures(geo_path)
            build_synthetic_xdb(
                v4_db,
                4,
                [
                    ("203.0.113.0/24", "中国|江苏省|徐州市|中国电信|CN"),
                    ("198.51.100.0/24", "中国|江苏省|南京市|中国电信|CN"),
                    ("192.0.2.0/24", "中国|江苏省|0|中国电信|CN"),
                ],
            )
            build_synthetic_xdb(
                v6_db,
                6,
                [
                    ("240e:3a4::/24", "中国|北京市|北京市|电信|CN"),
                    ("2409:8925::/24", "中国|北京市|北京市|移动|CN"),
                ],
            )

            ip_geo = IpGeoResolver(v4_db, v6_db)
            city_geo = CityGeoResolver(geo_path)
            try:
                database = TelemetryDatabase(
                    db_path,
                    b"identifier-secret",
                    30,
                    encode_password("initial administrator password"),
                    ip_geo=ip_geo,
                    city_geo=city_geo,
                )

                # 1) IPv6 device with valid Xuzhou GPS -> source=gps, teaches /48 and /40
                p1 = payload("11111111-1111-4111-8111-111111111111")
                p1["locations"][0]["latitudeE7"] = 346_800_000
                p1["locations"][0]["longitudeE7"] = 1_166_200_000
                p1["locations"][0]["accuracyMeters"] = 30.0
                database.ingest(validate_payload(p1), "240e:3a4:3511::10", "CN")

                # 2) Same /48, NO GPS -> immediately learns subnet_48 (min 1 device)
                p2 = payload("22222222-2222-4222-8222-222222222222")
                p2["locations"] = []
                database.ingest(validate_payload(p2), "240e:3a4:3511::20", "CN")

                # 3) Different /48 in SAME /40 (240e:3a4:3500::/40), NO GPS -> only 1 device on /40 so stays 'ip' for now
                p3 = payload("33333333-3333-4333-8333-333333333333")
                p3["locations"] = []
                database.ingest(validate_payload(p3), "240e:3a4:3522::30", "CN")

                dash_before = database.dashboard(30)
                by_ip_before = {row["ip_address"]: row for row in dash_before["recent"]}
                self.assertEqual("江苏省 徐州市", by_ip_before["240e:3a4:3511::10"]["resolved_region"])
                self.assertEqual("gps", by_ip_before["240e:3a4:3511::10"]["region_source"])
                self.assertEqual("江苏省 徐州市", by_ip_before["240e:3a4:3511::20"]["resolved_region"])
                self.assertEqual("subnet_48", by_ip_before["240e:3a4:3511::20"]["region_source"])
                self.assertEqual("北京市", by_ip_before["240e:3a4:3522::30"]["resolved_region"])
                self.assertEqual("ip", by_ip_before["240e:3a4:3522::30"]["region_source"])

                # 4) Second distinct device in same /40 (different /48) reports Xuzhou GPS -> /40 reaches 2 devices & refreshes p3!
                p4 = payload("44444444-4444-4444-8444-444444444444")
                p4["locations"][0]["latitudeE7"] = 342_600_000
                p4["locations"][0]["longitudeE7"] = 1_172_400_000
                p4["locations"][0]["accuracyMeters"] = 25.0
                database.ingest(validate_payload(p4), "240e:3a4:3533::40", "CN")

                dash_mid = database.dashboard(30)
                by_ip_mid = {row["ip_address"]: row for row in dash_mid["recent"]}
                self.assertEqual("江苏省 徐州市", by_ip_mid["240e:3a4:3522::30"]["resolved_region"])
                self.assertEqual("subnet_40", by_ip_mid["240e:3a4:3522::30"]["region_source"])

                # 5) Conflicting /40 prefix (1 device Nanjing, 1 device Shanghai -> 50% < 80% circuit-breaker)
                p5a = payload("55555555-5555-4555-8555-555555555551")
                p5a["locations"][0]["latitudeE7"] = 320_600_000
                p5a["locations"][0]["longitudeE7"] = 1_188_000_000
                database.ingest(validate_payload(p5a), "2409:8925:4411::1", "CN")

                p5b = payload("55555555-5555-4555-8555-555555555552")
                p5b["locations"][0]["latitudeE7"] = 312_300_000
                p5b["locations"][0]["longitudeE7"] = 1_214_700_000
                database.ingest(validate_payload(p5b), "2409:8925:4422::2", "CN")

                p5c = payload("55555555-5555-4555-8555-555555555553")
                p5c["locations"] = []
                database.ingest(validate_payload(p5c), "2409:8925:4433::3", "CN")

                # 6) Coarse accuracy (>5000m) must NOT resolve GPS or teach subnet
                p6 = payload("66666666-6666-4666-8666-666666666666")
                p6["locations"][0]["latitudeE7"] = 312_300_000
                p6["locations"][0]["longitudeE7"] = 1_214_700_000
                p6["locations"][0]["accuracyMeters"] = 12_000.0
                database.ingest(validate_payload(p6), "240e:3a4:9911::6", "CN")

                # 7) Recent GPS (within 7 days) when no same-day GPS and no subnet match
                today = business_today()
                yesterday_str = (today - dt.timedelta(days=1)).isoformat()
                p7 = payload("77777777-7777-4777-8777-777777777777")
                p7["date"] = yesterday_str
                p7["locations"][0]["date"] = yesterday_str
                p7["locations"][0]["capturedAt"] = f"{yesterday_str}T08:00:00Z"
                p7["locations"][0]["latitudeE7"] = 320_600_000
                p7["locations"][0]["longitudeE7"] = 1_188_000_000
                database.ingest(validate_payload(p7), "2409:8925:8811::7", "CN")

                p7_today = payload("77777777-7777-4777-8777-777777777777")
                p7_today["locations"] = []
                database.ingest(validate_payload(p7_today), "2409:8925:8822::7", "CN")

                # 8) Location enabled always prefers GPS (both IPv4 and IPv6); IPv4 different-city GPS flags proxy (location_mismatch=True)
                p8 = payload("88888888-8888-4888-8888-888888888888")
                p8["locations"][0]["latitudeE7"] = 346_800_000
                p8["locations"][0]["longitudeE7"] = 1_166_200_000
                database.ingest(validate_payload(p8), "203.0.113.50", "CN")

                p9 = payload("99999999-9999-4999-8999-999999999999")
                p9["locations"][0]["latitudeE7"] = 312_300_000
                p9["locations"][0]["longitudeE7"] = 1_214_700_000
                database.ingest(validate_payload(p9), "198.51.100.60", "CN")

                p10 = payload("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
                p10["locations"][0]["latitudeE7"] = 346_800_000
                p10["locations"][0]["longitudeE7"] = 1_166_200_000
                database.ingest(validate_payload(p10), "192.0.2.70", "CN")

                # 8b) IPv4 WITHOUT location falls back to IP region with no proxy warning
                p11 = payload("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb")
                p11["locations"] = []
                database.ingest(validate_payload(p11), "198.51.100.80", "CN")

                # 8c) IPv4 with recent 7-day GPS (no same-day GPS) + different-city IPv4 -> prefers gps_recent and flags proxy
                p12_yest = payload("cccccccc-cccc-4ccc-8ccc-cccccccccccc")
                p12_yest["date"] = yesterday_str
                p12_yest["locations"][0]["date"] = yesterday_str
                p12_yest["locations"][0]["capturedAt"] = f"{yesterday_str}T08:00:00Z"
                p12_yest["locations"][0]["latitudeE7"] = 346_800_000
                p12_yest["locations"][0]["longitudeE7"] = 1_166_200_000
                database.ingest(validate_payload(p12_yest), "203.0.113.90", "CN")

                p12_today = payload("cccccccc-cccc-4ccc-8ccc-cccccccccccc")
                p12_today["locations"] = []
                database.ingest(validate_payload(p12_today), "198.51.100.90", "CN")

                dash = database.dashboard(30)
                by_ip = {row["ip_address"]: row for row in dash["recent"]}

                self.assertEqual("北京市", by_ip["2409:8925:4433::3"]["resolved_region"])
                self.assertEqual("ip", by_ip["2409:8925:4433::3"]["region_source"])

                self.assertEqual("北京市", by_ip["240e:3a4:9911::6"]["resolved_region"])
                self.assertEqual("ip", by_ip["240e:3a4:9911::6"]["region_source"])

                self.assertEqual("江苏省 南京市", by_ip["2409:8925:8822::7"]["resolved_region"])
                self.assertEqual("gps_recent", by_ip["2409:8925:8822::7"]["region_source"])
                self.assertFalse(by_ip["2409:8925:8822::7"]["location_mismatch"])

                self.assertEqual("江苏省 徐州市", by_ip["203.0.113.50"]["resolved_region"])
                self.assertEqual("gps", by_ip["203.0.113.50"]["region_source"])
                self.assertFalse(by_ip["203.0.113.50"]["location_mismatch"])

                self.assertEqual("上海市", by_ip["198.51.100.60"]["resolved_region"])
                self.assertEqual("gps", by_ip["198.51.100.60"]["region_source"])
                self.assertEqual("江苏省 南京市", by_ip["198.51.100.60"]["ip_region"])
                self.assertEqual("上海市", by_ip["198.51.100.60"]["location_region"])
                self.assertTrue(by_ip["198.51.100.60"]["location_mismatch"])

                self.assertEqual("江苏省 徐州市", by_ip["192.0.2.70"]["resolved_region"])
                self.assertEqual("gps", by_ip["192.0.2.70"]["region_source"])
                self.assertFalse(by_ip["192.0.2.70"]["location_mismatch"])

                self.assertEqual("江苏省 南京市", by_ip["198.51.100.80"]["resolved_region"])
                self.assertEqual("ip", by_ip["198.51.100.80"]["region_source"])
                self.assertFalse(by_ip["198.51.100.80"]["location_mismatch"])

                self.assertEqual("江苏省 徐州市", by_ip["198.51.100.90"]["resolved_region"])
                self.assertEqual("gps_recent", by_ip["198.51.100.90"]["region_source"])
                self.assertTrue(by_ip["198.51.100.90"]["location_mismatch"])

                ip_regions = {item["label"]: item["value"] for item in dash["dimensions"]["ipRegions"]}
                self.assertEqual(7, ip_regions["江苏省 徐州市"])

                # 9) Reopen existing database without migration columns dropped -> verifies startup backfill preserves consistency
                reopened = TelemetryDatabase(
                    db_path,
                    b"identifier-secret",
                    30,
                    encode_password("initial administrator password"),
                    ip_geo=ip_geo,
                    city_geo=city_geo,
                )
                self.assertEqual(
                    "subnet_40",
                    {row["ip_address"]: row for row in reopened.dashboard(30)["recent"]}["240e:3a4:3522::30"]["region_source"],
                )
            finally:
                ip_geo.close()

    def test_dashboard_insights_quality_rhythm_and_retention(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            db_path = Path(directory) / "insights.sqlite3"
            v4_db = Path(directory) / "v4.xdb"
            geo_path = Path(directory) / "prefectures.json"
            build_synthetic_prefectures(geo_path)
            build_synthetic_xdb(
                v4_db,
                4,
                [
                    ("203.0.113.0/24", "中国|江苏省|徐州市|中国电信|CN"),
                    ("198.51.100.0/24", "中国|江苏省|南京市|中国电信|CN"),
                ],
            )
            ip_geo = IpGeoResolver(v4_db, None)
            city_geo = CityGeoResolver(geo_path)
            try:
                database = TelemetryDatabase(
                    db_path,
                    b"identifier-secret",
                    30,
                    encode_password("initial administrator password"),
                    ip_geo=ip_geo,
                    city_geo=city_geo,
                    business_timezone=ZoneInfo("Asia/Shanghai"),
                )
                today = business_today(ZoneInfo("Asia/Shanghai"))
                d_5 = (today - dt.timedelta(days=5)).isoformat()
                d_4 = (today - dt.timedelta(days=4)).isoformat()
                d_1 = (today - dt.timedelta(days=1)).isoformat()
                d_0 = today.isoformat()

                # Device A: active 5 days ago & 4 days ago (day-1 retained, now dormant >= 3 days), old version 0.7.5
                dev_a = "11111111-1111-4111-8111-111111111111"
                for d_str, calls in ((d_5, 10), (d_4, 12)):
                    pa = payload(dev_a)
                    pa["date"] = d_str
                    pa["appVersion"] = "0.7.5"
                    pa["dailyMetrics"] = [{
                        "date": d_str, "mode": "offline", "callCount": calls,
                        "connectedCount": 6, "notConnectedCount": 4, "unknownCount": calls - 10,
                        "totalDurationSeconds": 300,
                    }]
                    pa["locations"] = [{
                        "date": d_str, "latitudeE7": 346_800_000, "longitudeE7": 1_166_200_000,
                        "accuracyMeters": 25.0, "capturedAt": f"{d_str}T01:20:00Z",  # 09:20 CST
                    }]
                    database.ingest(
                        validate_payload(pa, today=dt.date.fromisoformat(d_str)),
                        "203.0.113.10",
                        "CN",
                    )

                # Device B: cross-city (Xuzhou yesterday -> Nanjing today), high unknown rate, proxy IPv4 today
                dev_b = "22222222-2222-4222-8222-222222222222"
                pb1 = payload(dev_b)
                pb1["date"] = d_1
                pb1["appVersion"] = "0.7.10"
                pb1["dailyMetrics"] = [{
                    "date": d_1, "mode": "offline", "callCount": 10,
                    "connectedCount": 5, "notConnectedCount": 3, "unknownCount": 2,
                    "totalDurationSeconds": 40,
                }]
                pb1["locations"] = [{
                    "date": d_1, "latitudeE7": 346_800_000, "longitudeE7": 1_166_200_000,
                    "accuracyMeters": 20.0, "capturedAt": f"{d_1}T01:40:00Z",  # 09:40 CST
                }]
                database.ingest(validate_payload(pb1, today=today), "203.0.113.20", "CN")

                pb2 = payload(dev_b)
                pb2["date"] = d_0
                pb2["appVersion"] = "0.7.10"
                pb2["dailyMetrics"] = [{
                    "date": d_0, "mode": "offline", "callCount": 10,
                    "connectedCount": 5, "notConnectedCount": 1, "unknownCount": 4,
                    "totalDurationSeconds": 35,
                }]
                pb2["locations"] = [{
                    "date": d_0, "latitudeE7": 320_600_000, "longitudeE7": 1_188_000_000,
                    "accuracyMeters": 20.0, "capturedAt": f"{d_0}T02:15:00Z",  # 10:15 CST
                }]
                database.ingest(validate_payload(pb2, today=today), "203.0.113.20", "CN")

                # Device C: new today with 0 calls
                dev_c = "33333333-3333-4333-8333-333333333333"
                pc = payload(dev_c)
                pc["date"] = d_0
                pc["appVersion"] = "0.7.10"
                pc["dailyMetrics"] = []
                pc["locations"] = []
                database.ingest(validate_payload(pc, today=today), "198.51.100.30", "CN")

                dash = database.dashboard(30)
                insights = dash["insights"]
                q = insights["quality"]
                self.assertEqual(1, q["proxyCount"])
                self.assertEqual(1, q["crossCityCount"])
                self.assertEqual(1, q["outdatedCount"])
                self.assertGreater(q["overallUnknownRate"], 0.1)
                self.assertTrue(any("近7天跨城" in a["tags"] and "疑似代理IP" in a["tags"] and "未知率偏高" in a["tags"] and "均通极短" in a["tags"] for a in q["anomalies"]))

                rhythm = insights["rhythm"]
                self.assertEqual(4, rhythm["firstCallSamples"])
                self.assertTrue(rhythm["medianFirstCallTime"].startswith(("09:", "10:")))
                self.assertEqual(7, len(rhythm["weekdays"]))
                self.assertTrue(bool(rhythm["peakCallsWeekday"]))

                ret = insights["retention"]
                self.assertEqual(1, ret["newToday"])
                self.assertEqual(3, ret["newRange"])
                self.assertEqual(2, ret["newWithCalls"])
                self.assertEqual(2, ret["day1Eligible"])
                self.assertEqual(2, ret["day1Retained"])
                self.assertAlmostEqual(1.0, ret["day1Rate"])
                self.assertEqual(1, ret["dormantCount"])
                self.assertEqual(1, ret["todayZeroCallCount"])
                self.assertEqual(14, len(ret["dailyCohort"]))
            finally:
                ip_geo.close()

    def test_legacy_db_migration_and_historical_subnet_learning(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            db_path = Path(directory) / "legacy_geo.sqlite3"
            v4_db = Path(directory) / "v4.xdb"
            v6_db = Path(directory) / "v6.xdb"
            geo_path = Path(directory) / "prefectures.json"
            build_synthetic_prefectures(geo_path)
            build_synthetic_xdb(v4_db, 4, [("203.0.113.0/24", "中国|江苏省|徐州市|电信|CN")])
            build_synthetic_xdb(v6_db, 6, [("240e:3a4::/24", "中国|北京市|北京市|电信|CN")])

            today_str = business_today().isoformat()
            with sqlite3.connect(db_path) as legacy:
                legacy.executescript(
                    """
                    CREATE TABLE installation_days (
                        install_hash TEXT NOT NULL,
                        active_date TEXT NOT NULL,
                        first_seen_at TEXT NOT NULL,
                        last_seen_at TEXT NOT NULL,
                        app_version TEXT NOT NULL,
                        android_api INTEGER NOT NULL,
                        mode TEXT NOT NULL,
                        locale TEXT NOT NULL,
                        timezone TEXT NOT NULL,
                        country_code TEXT NOT NULL,
                        ip_hash TEXT NOT NULL,
                        ip_masked TEXT NOT NULL,
                        ip_address TEXT NOT NULL DEFAULT '',
                        ip_region TEXT NOT NULL DEFAULT '',
                        ip_isp TEXT NOT NULL DEFAULT '',
                        PRIMARY KEY (install_hash, active_date)
                    );
                    CREATE TABLE installation_locations (
                        install_hash TEXT NOT NULL,
                        location_date TEXT NOT NULL,
                        latitude_e7 INTEGER NOT NULL,
                        longitude_e7 INTEGER NOT NULL,
                        accuracy_meters REAL NOT NULL,
                        captured_at TEXT NOT NULL,
                        updated_at TEXT NOT NULL,
                        PRIMARY KEY (install_hash, location_date)
                    );
                    """
                )
                legacy.execute(
                    """
                    INSERT INTO installation_days VALUES (
                        'histdev1', ?, ?, ?, '0.7.5', 35, 'offline', 'zh-CN', 'Asia/Shanghai',
                        'CN', 'h1', '240e:3a4:2910::/48', '240e:3a4:2910::1', '北京市', '电信'
                    )
                    """,
                    (today_str, f"{today_str}T01:00:00Z", f"{today_str}T01:00:00Z"),
                )
                legacy.execute(
                    """
                    INSERT INTO installation_locations VALUES (
                        'histdev1', ?, 346800000, 1166200000, 20.0, ?, ?
                    )
                    """,
                    (today_str, f"{today_str}T01:00:00Z", f"{today_str}T01:00:00Z"),
                )
                legacy.execute(
                    """
                    INSERT INTO installation_days VALUES (
                        'histdev2', ?, ?, ?, '0.7.5', 35, 'offline', 'zh-CN', 'Asia/Shanghai',
                        'CN', 'h2', '240e:3a4:2910::/48', '', '北京市', '电信'
                    )
                    """,
                    (today_str, f"{today_str}T02:00:00Z", f"{today_str}T02:00:00Z"),
                )

            ip_geo = IpGeoResolver(v4_db, v6_db)
            city_geo = CityGeoResolver(geo_path)
            try:
                migrated = TelemetryDatabase(
                    db_path,
                    b"identifier-secret",
                    30,
                    encode_password("initial administrator password"),
                    ip_geo=ip_geo,
                    city_geo=city_geo,
                )
                rows = {row["installation"]: row for row in migrated.dashboard(30)["recent"]}
                self.assertEqual("江苏省 徐州市", rows["histdev1"]["resolved_region"])
                self.assertEqual("gps", rows["histdev1"]["region_source"])
                self.assertEqual("江苏省 徐州市", rows["histdev2"]["resolved_region"])
                self.assertEqual("subnet_48", rows["histdev2"]["region_source"])
            finally:
                ip_geo.close()


if __name__ == "__main__":
    unittest.main()
