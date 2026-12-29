#!/usr/bin/env python3
"""Low-resource anonymous usage telemetry and administrator dashboard."""

from __future__ import annotations

import argparse
import base64
import datetime as dt
import hashlib
import hmac
import html
import ipaddress
import json
import math
import os
import re
import secrets
import sqlite3
import threading
import time
import urllib.parse
from collections import Counter
from dataclasses import dataclass
from http import HTTPStatus
from http.cookies import SimpleCookie
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

from city_geo import CityGeoResolver
from ip_geo import IpAddress, IpGeoResolver, _is_private_or_loopback


MAX_BODY_BYTES = 32 * 1024
SESSION_SECONDS = 12 * 60 * 60
ALLOWED_RANGE_DAYS = {7, 30, 90, 365}
ALLOWED_MAP_RANGE_DAYS = {1, 3, 7, 14, 30, 90, 180, 365}
TRACK_INSTALLATION_PATTERN = re.compile(r"^[0-9a-fA-F]{10,64}$")
DEVICE_SEARCH_PATTERN = re.compile(r"^[0-9a-fA-F]{4,64}$")
IDENTIFIER_PATTERN = re.compile(r"^[0-9a-fA-F-]{16,64}$")
VERSION_PATTERN = re.compile(r"^[0-9A-Za-z][0-9A-Za-z._+-]{0,31}$")
LOCALE_PATTERN = re.compile(r"^[A-Za-z]{2,3}(?:[-_][A-Za-z0-9]{2,8}){0,2}$")
TIMEZONE_PATTERN = re.compile(r"^[A-Za-z0-9_+./:-]{1,64}$")
COUNTRY_PATTERN = re.compile(r"^[A-Z]{2}$")
ANNOUNCEMENT_TITLE_MAX_LENGTH = 80
ANNOUNCEMENT_CONTENT_MAX_LENGTH = 2_000
ANNOUNCEMENT_ADMIN_PATH_PATTERN = re.compile(r"^/admin/api/announcements/([1-9][0-9]*)$")
MAP_RAW_ZOOM = 13
MAP_RAW_LIMIT = 2_000
MAP_CLUSTER_CELL_PIXELS = 72
MAP_TILE_URL_DEFAULT = (
    "https://webrd02.is.autonavi.com/appmaptile?"
    "lang=zh_cn&size=1&scale=1&style=8&x={x}&y={y}&z={z}"
)
MAP_ATTRIBUTION_DEFAULT = "高德地图"
LEGACY_PAYLOAD_KEYS = frozenset({"a", "b", "c", "d", "e", "f", "g"})
LEGACY_METRIC_KEYS = LEGACY_PAYLOAD_KEYS
MAX_GEO_LOCATION_ACCURACY_METERS = 5_000.0
RECENT_LOCATION_WINDOW_DAYS = 7
SUBNET_LEARN_MIN_DEVICES = {48: 1, 40: 2}
SUBNET_LEARN_MIN_RATIO_PERCENT = 80


def utc_now() -> dt.datetime:
    return dt.datetime.now(dt.timezone.utc)


def resolve_business_timezone(name: str | None = None) -> dt.tzinfo:
    """Resolve the calendar-day timezone for daily rollups.

    Uses TELEMETRY_TIMEZONE (an IANA timezone such as 'Asia/Shanghai' or
    'America/New_York') when set; otherwise follows the server's local timezone.
    """
    raw = (name if name is not None else os.environ.get("TELEMETRY_TIMEZONE", "")).strip()
    if not raw:
        return dt.datetime.now().astimezone().tzinfo or dt.timezone.utc
    try:
        return ZoneInfo(raw)
    except ZoneInfoNotFoundError as error:
        raise ValueError(f"TELEMETRY_TIMEZONE is invalid: {raw}") from error


def business_today(tz: dt.tzinfo | None = None) -> dt.date:
    if tz is None:
        return dt.datetime.now().astimezone().date()
    return dt.datetime.now(tz).date()


def iso_timestamp(value: dt.datetime | None = None) -> str:
    return (value or utc_now()).replace(microsecond=0).isoformat().replace("+00:00", "Z")


def _version_sort_key(version: str) -> tuple[tuple[int, int, str], ...]:
    parts = re.split(r"[._+-]+", version.strip())
    result: list[tuple[int, int, str]] = []
    for part in parts:
        if part.isdigit():
            result.append((1, int(part), ""))
        else:
            result.append((0, 0, part.lower()))
    return tuple(result)


def parse_date(value: Any, field: str) -> str:
    if not isinstance(value, str):
        raise ValueError(f"{field} must be an ISO date")
    try:
        return dt.date.fromisoformat(value).isoformat()
    except ValueError as error:
        raise ValueError(f"{field} must be an ISO date") from error


def bounded_int(value: Any, field: str, minimum: int, maximum: int) -> int:
    if isinstance(value, bool) or not isinstance(value, int) or not minimum <= value <= maximum:
        raise ValueError(f"{field} is out of range")
    return value


def bounded_float(value: Any, field: str, minimum: float, maximum: float) -> float:
    if (
        isinstance(value, bool)
        or not isinstance(value, (int, float))
        or not math.isfinite(value)
        or not minimum <= value <= maximum
    ):
        raise ValueError(f"{field} is out of range")
    return float(value)


def parse_timestamp(value: Any, field: str) -> str:
    if not isinstance(value, str):
        raise ValueError(f"{field} must be an ISO timestamp")
    try:
        parsed = dt.datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError as error:
        raise ValueError(f"{field} must be an ISO timestamp") from error
    if parsed.tzinfo is None:
        raise ValueError(f"{field} must include a timezone")
    return iso_timestamp(parsed.astimezone(dt.timezone.utc))


def optional_text(value: Any, field: str, pattern: re.Pattern[str], fallback: str) -> str:
    if value is None:
        return fallback
    if not isinstance(value, str) or not pattern.fullmatch(value):
        raise ValueError(f"{field} is invalid")
    return value


def normalize_legacy_payload(payload: dict[str, Any]) -> dict[str, Any]:
    """Translate known minified release payloads without accepting arbitrary keys.

    R8 removed the compile-time appVersion field and renamed the remaining Gson
    fields to a-g. The field order is stable in the release mapping, so this
    narrowly scoped translation preserves telemetry from already-installed APKs.
    The 0.7.4 mapping adds h (locations), with location fields a-e.
    """
    has_locations = set(payload) == LEGACY_PAYLOAD_KEYS | {"h"}
    if set(payload) != LEGACY_PAYLOAD_KEYS and not has_locations:
        return payload

    metrics = payload.get("g")
    if isinstance(metrics, list):
        normalized_metrics: list[Any] = []
        for item in metrics:
            if isinstance(item, dict) and set(item) == LEGACY_METRIC_KEYS:
                normalized_metrics.append(
                    {
                        "date": item.get("a"),
                        "mode": item.get("b"),
                        "callCount": item.get("c"),
                        "connectedCount": item.get("d"),
                        "notConnectedCount": item.get("e"),
                        "unknownCount": item.get("f"),
                        "totalDurationSeconds": item.get("g"),
                    }
                )
            else:
                normalized_metrics.append(item)
        metrics = normalized_metrics

    locations = payload.get("h", [])
    if isinstance(locations, list):
        locations = [
            {
                "date": item["a"],
                "latitudeE7": item["b"],
                "longitudeE7": item["c"],
                "accuracyMeters": item["d"],
                "capturedAt": item["e"],
            }
            if isinstance(item, dict) and set(item) == {"a", "b", "c", "d", "e"}
            else item
            for item in locations
        ]

    return {
        "anonymousId": payload.get("a"),
        "date": payload.get("b"),
        "appVersion": "0.7.4" if has_locations else "legacy",
        "androidApi": payload.get("c"),
        "mode": payload.get("d"),
        "locale": payload.get("e"),
        "timezone": payload.get("f"),
        "dailyMetrics": metrics,
        "locations": locations,
    }


def validate_payload(payload: Any, today: dt.date | None = None) -> dict[str, Any]:
    if not isinstance(payload, dict):
        raise ValueError("request body must be an object")
    payload = normalize_legacy_payload(payload)
    allowed = {
        "anonymousId",
        "date",
        "appVersion",
        "androidApi",
        "mode",
        "locale",
        "timezone",
        "dailyMetrics",
        "locations",
    }
    unsupported = sorted(set(payload) - allowed)
    if unsupported:
        raise ValueError(
            "request contains unsupported fields: " + ",".join(unsupported)
        )
    anonymous_id = payload.get("anonymousId")
    if not isinstance(anonymous_id, str) or not IDENTIFIER_PATTERN.fullmatch(anonymous_id):
        raise ValueError("anonymousId is invalid")
    mode = payload.get("mode")
    if mode not in {"online", "offline"}:
        raise ValueError("mode is invalid")
    app_version = payload.get("appVersion")
    if not isinstance(app_version, str) or not VERSION_PATTERN.fullmatch(app_version):
        raise ValueError("appVersion is invalid")
    metrics = payload.get("dailyMetrics", [])
    if not isinstance(metrics, list) or len(metrics) > 31:
        raise ValueError("dailyMetrics is invalid")
    today = today or business_today()
    active_date = parse_date(payload.get("date"), "date")
    if abs((dt.date.fromisoformat(active_date) - today).days) > 2:
        raise ValueError("date is outside the accepted clock-skew window")
    normalized_metrics: list[dict[str, Any]] = []
    for item in metrics:
        if not isinstance(item, dict) or set(item) != {
            "date",
            "mode",
            "callCount",
            "connectedCount",
            "notConnectedCount",
            "unknownCount",
            "totalDurationSeconds",
        }:
            raise ValueError("dailyMetrics item is invalid")
        metric_mode = item["mode"]
        if metric_mode not in {"online", "offline"}:
            raise ValueError("dailyMetrics mode is invalid")
        call_count = bounded_int(item["callCount"], "callCount", 0, 1_000_000)
        connected = bounded_int(item["connectedCount"], "connectedCount", 0, call_count)
        not_connected = bounded_int(item["notConnectedCount"], "notConnectedCount", 0, call_count)
        unknown = bounded_int(item["unknownCount"], "unknownCount", 0, call_count)
        if connected + not_connected + unknown != call_count:
            raise ValueError("dailyMetrics result counts must equal callCount")
        metric_date = parse_date(item["date"], "dailyMetrics.date")
        metric_date_value = dt.date.fromisoformat(metric_date)
        if metric_date_value < today - dt.timedelta(days=400) or metric_date_value > today + dt.timedelta(days=2):
            raise ValueError("dailyMetrics.date is outside the retention window")
        normalized_metrics.append(
            {
                "date": metric_date,
                "mode": metric_mode,
                "callCount": call_count,
                "connectedCount": connected,
                "notConnectedCount": not_connected,
                "unknownCount": unknown,
                "totalDurationSeconds": bounded_int(
                    item["totalDurationSeconds"], "totalDurationSeconds", 0, 100_000_000
                ),
            }
        )
    locations = payload.get("locations", [])
    if not isinstance(locations, list) or len(locations) > 31:
        raise ValueError("locations is invalid")
    normalized_locations: list[dict[str, Any]] = []
    for item in locations:
        if not isinstance(item, dict) or set(item) != {
            "date",
            "latitudeE7",
            "longitudeE7",
            "accuracyMeters",
            "capturedAt",
        }:
            raise ValueError("locations item is invalid")
        location_date = parse_date(item["date"], "locations.date")
        location_date_value = dt.date.fromisoformat(location_date)
        if location_date_value < today - dt.timedelta(days=400) or location_date_value > today + dt.timedelta(days=2):
            raise ValueError("locations.date is outside the retention window")
        captured_at = parse_timestamp(item["capturedAt"], "locations.capturedAt")
        captured_date = dt.datetime.fromisoformat(captured_at.replace("Z", "+00:00")).date()
        if captured_date < today - dt.timedelta(days=401) or captured_date > today + dt.timedelta(days=2):
            raise ValueError("locations.capturedAt is outside the retention window")
        if abs((captured_date - location_date_value).days) > 1:
            raise ValueError("locations date and capturedAt do not match")
        normalized_locations.append(
            {
                "date": location_date,
                "latitudeE7": bounded_int(
                    item["latitudeE7"], "locations.latitudeE7", -900_000_000, 900_000_000
                ),
                "longitudeE7": bounded_int(
                    item["longitudeE7"], "locations.longitudeE7", -1_800_000_000, 1_800_000_000
                ),
                "accuracyMeters": bounded_float(
                    item["accuracyMeters"], "locations.accuracyMeters", 0, 50_000
                ),
                "capturedAt": captured_at,
            }
        )
    return {
        "anonymousId": anonymous_id,
        "date": active_date,
        "appVersion": app_version,
        "androidApi": bounded_int(payload.get("androidApi"), "androidApi", 26, 100),
        "mode": mode,
        "locale": optional_text(payload.get("locale"), "locale", LOCALE_PATTERN, "unknown"),
        "timezone": optional_text(payload.get("timezone"), "timezone", TIMEZONE_PATTERN, "unknown"),
        "dailyMetrics": normalized_metrics,
        "locations": normalized_locations,
    }


DEFAULT_GEOIP_DIR = Path("/opt/project-call-center-telemetry/geoip")
_CLOUDFLARE_PSEUDO_V4 = ipaddress.IPv4Network("240.0.0.0/4")


def normalize_ip_address(value: str) -> IpAddress | None:
    text = value.strip()
    if not text:
        return None
    if text.startswith("[") and "]" in text:
        text = text[1:text.index("]")]
    elif text.count(":") == 1 and "." in text:
        text = text.split(":", 1)[0]
    try:
        address = ipaddress.ip_address(text)
    except ValueError:
        return None
    if isinstance(address, ipaddress.IPv6Address):
        if address.ipv4_mapped is not None:
            return address.ipv4_mapped
        if address.sixtofour is not None:
            return address.sixtofour
        if address.teredo is not None:
            return address.teredo[1]
    return address


def select_preferred_ip(candidates: list[str], fallback: str = "") -> str:
    """Select the best client IP, preferring public IPv4 over IPv6."""
    parsed: list[IpAddress] = []
    for raw in candidates:
        for part in raw.split(","):
            addr = normalize_ip_address(part)
            if addr is None:
                continue
            if isinstance(addr, ipaddress.IPv4Address) and addr in _CLOUDFLARE_PSEUDO_V4:
                continue
            parsed.append(addr)

    buckets: tuple[list[IpAddress], list[IpAddress], list[IpAddress], list[IpAddress]] = ([], [], [], [])
    for addr in parsed:
        is_public = not (_is_private_or_loopback(addr) or addr.is_unspecified or addr.is_multicast)
        if isinstance(addr, ipaddress.IPv4Address):
            buckets[0 if is_public else 1].append(addr)
        else:
            buckets[2 if is_public else 3].append(addr)

    for bucket in buckets:
        if bucket:
            return str(bucket[0])

    fb_addr = normalize_ip_address(fallback)
    if fb_addr is not None and not (
        isinstance(fb_addr, ipaddress.IPv4Address) and fb_addr in _CLOUDFLARE_PSEUDO_V4
    ):
        return str(fb_addr)
    return "unknown"


def is_ipv6_text(ip_text: str) -> bool:
    return ":" in ip_text


def ipv6_prefix(ip_text: str, prefix_len: int) -> str | None:
    text = ip_text.strip()
    if not text or ":" not in text:
        return None
    if "/" in text:
        try:
            network = ipaddress.ip_network(text, strict=False)
        except ValueError:
            return None
        if not isinstance(network, ipaddress.IPv6Network) or network.prefixlen < prefix_len:
            return None
        addr = network.network_address
    else:
        try:
            addr = ipaddress.ip_address(text)
        except ValueError:
            return None
        if not isinstance(addr, ipaddress.IPv6Address) or addr.ipv4_mapped is not None:
            return None
    return str(ipaddress.ip_network(f"{addr}/{prefix_len}", strict=False))


def regions_match(ip_region: str, location_region: str) -> bool:
    ip_reg = ip_region.strip()
    loc_reg = location_region.strip()
    if not ip_reg or not loc_reg or ip_reg in {"未知", "内网/保留", "中国"} or loc_reg in {"未知", "内网/保留", "中国"}:
        return True
    if ip_reg == loc_reg:
        return True
    if " " not in ip_reg and loc_reg.startswith(ip_reg + " "):
        return True
    return False


def masked_ip(value: str) -> str:
    try:
        address = ipaddress.ip_address(value)
    except ValueError:
        return "unknown"
    if isinstance(address, ipaddress.IPv4Address):
        parts = str(address).split(".")
        return f"{parts[0]}.{parts[1]}.{parts[2]}.*"
    network = ipaddress.ip_network(f"{address}/48", strict=False)
    return f"{network.network_address.compressed}/48"


def keyed_hash(secret: bytes, value: str) -> str:
    return hmac.new(secret, value.encode("utf-8"), hashlib.sha256).hexdigest()


def encode_password(password: str) -> str:
    if not 12 <= len(password) <= 128:
        raise ValueError("password must contain 12 to 128 characters")
    salt = secrets.token_bytes(16)
    iterations = 600_000
    digest = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, iterations, dklen=32)
    return "pbkdf2_sha256$%d$%s$%s" % (
        iterations,
        base64.urlsafe_b64encode(salt).decode().rstrip("="),
        base64.urlsafe_b64encode(digest).decode().rstrip("="),
    )


def verify_password(password: str, encoded: str) -> bool:
    try:
        algorithm, iterations_text, salt_text, digest_text = encoded.split("$")
        if algorithm != "pbkdf2_sha256":
            return False
        decode = lambda value: base64.urlsafe_b64decode(value + "=" * (-len(value) % 4))
        expected = decode(digest_text)
        actual = hashlib.pbkdf2_hmac(
            "sha256", password.encode(), decode(salt_text), int(iterations_text), dklen=len(expected)
        )
        return hmac.compare_digest(expected, actual)
    except (ValueError, TypeError):
        return False


def validate_announcement(title: Any, content: Any) -> tuple[str, str]:
    if not isinstance(title, str) or not isinstance(content, str):
        raise ValueError("公告标题和正文不能为空")
    normalized_title = " ".join(title.split())
    normalized_content = content.replace("\r\n", "\n").replace("\r", "\n").strip()
    if not normalized_title or not normalized_content:
        raise ValueError("公告标题和正文不能为空")
    if len(normalized_title) > ANNOUNCEMENT_TITLE_MAX_LENGTH:
        raise ValueError(f"公告标题不能超过 {ANNOUNCEMENT_TITLE_MAX_LENGTH} 个字符")
    if len(normalized_content) > ANNOUNCEMENT_CONTENT_MAX_LENGTH:
        raise ValueError(f"公告正文不能超过 {ANNOUNCEMENT_CONTENT_MAX_LENGTH} 个字符")
    if any(ord(character) < 32 and character not in {"\n", "\t"} for character in normalized_content):
        raise ValueError("公告正文包含不支持的控制字符")
    return normalized_title, normalized_content


def validate_map_tile_url(value: str) -> str:
    parsed = urllib.parse.urlsplit(value)
    if (
        parsed.scheme != "https"
        or not parsed.hostname
        or parsed.username is not None
        or parsed.password is not None
        or parsed.fragment
        or any(token not in value for token in ("{z}", "{x}", "{y}"))
    ):
        raise ValueError("TELEMETRY_MAP_TILE_URL must be an HTTPS tile template")
    return value


def validate_map_attribution(value: str) -> str:
    normalized = " ".join(value.split())
    if not normalized or len(normalized) > 160 or any(character in normalized for character in "<>"):
        raise ValueError("TELEMETRY_MAP_ATTRIBUTION must be plain text up to 160 characters")
    return normalized


def _resolve_geo_db_path(env_name: str, filename: str) -> Path | None:
    configured = os.environ.get(env_name, "").strip()
    if configured:
        return Path(configured)
    for candidate in (DEFAULT_GEOIP_DIR / filename, Path(__file__).with_name("data") / filename):
        if candidate.is_file():
            return candidate
    return None


@dataclass(frozen=True)
class Config:
    bind_host: str
    bind_port: int
    database_path: Path
    admin_username: str
    admin_password_hash: str
    session_secret: bytes
    identifier_secret: bytes
    retention_days: int
    static_dir: Path
    secure_cookie: bool
    map_tile_url: str = MAP_TILE_URL_DEFAULT
    map_attribution: str = MAP_ATTRIBUTION_DEFAULT
    ip2region_v4_path: Path | None = None
    ip2region_v6_path: Path | None = None
    china_cities_path: Path | None = None
    business_timezone: dt.tzinfo | None = None

    @classmethod
    def from_environment(cls) -> "Config":
        required = ["TELEMETRY_ADMIN_PASSWORD_HASH", "TELEMETRY_SESSION_SECRET", "TELEMETRY_IDENTIFIER_SECRET"]
        missing = [name for name in required if not os.environ.get(name)]
        if missing:
            raise RuntimeError(f"Missing environment variables: {', '.join(missing)}")
        return cls(
            bind_host=os.environ.get("TELEMETRY_BIND_HOST", "127.0.0.1"),
            bind_port=int(os.environ.get("TELEMETRY_BIND_PORT", "18820")),
            database_path=Path(os.environ.get("TELEMETRY_DATABASE_PATH", "./telemetry.sqlite3")),
            admin_username=os.environ.get("TELEMETRY_ADMIN_USERNAME", "admin"),
            admin_password_hash=os.environ["TELEMETRY_ADMIN_PASSWORD_HASH"],
            session_secret=os.environ["TELEMETRY_SESSION_SECRET"].encode(),
            identifier_secret=os.environ["TELEMETRY_IDENTIFIER_SECRET"].encode(),
            retention_days=max(7, min(365, int(os.environ.get("TELEMETRY_DETAIL_RETENTION_DAYS", "30")))),
            static_dir=Path(os.environ.get("TELEMETRY_STATIC_DIR", Path(__file__).with_name("static"))),
            secure_cookie=os.environ.get("TELEMETRY_SECURE_COOKIE", "true").lower() not in {"0", "false", "no"},
            map_tile_url=validate_map_tile_url(
                os.environ.get("TELEMETRY_MAP_TILE_URL", MAP_TILE_URL_DEFAULT).strip()
            ),
            map_attribution=validate_map_attribution(
                os.environ.get("TELEMETRY_MAP_ATTRIBUTION", MAP_ATTRIBUTION_DEFAULT)
            ),
            ip2region_v4_path=_resolve_geo_db_path("TELEMETRY_IP2REGION_V4_PATH", "ip2region_v4.xdb"),
            ip2region_v6_path=_resolve_geo_db_path("TELEMETRY_IP2REGION_V6_PATH", "ip2region_v6.xdb"),
            china_cities_path=_resolve_geo_db_path("TELEMETRY_CHINA_CITIES_PATH", "prefectures.json"),
            business_timezone=resolve_business_timezone(),
        )


class TelemetryDatabase:
    def __init__(
        self,
        path: Path,
        identifier_secret: bytes,
        retention_days: int,
        admin_password_hash: str,
        ip_geo: IpGeoResolver | None = None,
        city_geo: CityGeoResolver | None = None,
        business_timezone: dt.tzinfo | None = None,
    ) -> None:
        self.path = path
        self.identifier_secret = identifier_secret
        self.retention_days = retention_days
        self.admin_password_hash = admin_password_hash
        self.ip_geo = ip_geo if ip_geo is not None else IpGeoResolver()
        self.city_geo = city_geo if city_geo is not None else CityGeoResolver()
        self.business_timezone = business_timezone
        self.path.parent.mkdir(parents=True, exist_ok=True)
        self.initialize()

    def today(self) -> dt.date:
        return business_today(self.business_timezone)

    def connection(self) -> sqlite3.Connection:
        connection = sqlite3.connect(self.path, timeout=5)
        connection.row_factory = sqlite3.Row
        connection.execute("PRAGMA foreign_keys=ON")
        connection.execute("PRAGMA busy_timeout=5000")
        return connection

    def initialize(self) -> None:
        with self.connection() as db:
            db.execute("PRAGMA journal_mode=WAL")
            db.execute("PRAGMA synchronous=NORMAL")
            db.executescript(
                """
                CREATE TABLE IF NOT EXISTS installation_days (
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
                    location_region TEXT NOT NULL DEFAULT '',
                    resolved_region TEXT NOT NULL DEFAULT '',
                    region_source TEXT NOT NULL DEFAULT '',
                    PRIMARY KEY (install_hash, active_date)
                );
                CREATE INDEX IF NOT EXISTS installation_days_date ON installation_days(active_date);
                CREATE INDEX IF NOT EXISTS installation_days_last_seen ON installation_days(last_seen_at);

                CREATE TABLE IF NOT EXISTS ip_prefix_observations (
                    prefix TEXT NOT NULL,
                    prefix_len INTEGER NOT NULL CHECK (prefix_len IN (40, 48)),
                    install_hash TEXT NOT NULL,
                    region TEXT NOT NULL,
                    observed_at TEXT NOT NULL,
                    PRIMARY KEY (prefix, prefix_len, install_hash)
                );
                CREATE INDEX IF NOT EXISTS ip_prefix_obs_lookup ON ip_prefix_observations(prefix, prefix_len);
                CREATE INDEX IF NOT EXISTS ip_prefix_obs_observed ON ip_prefix_observations(observed_at);

                CREATE TABLE IF NOT EXISTS installations (
                    install_hash TEXT PRIMARY KEY,
                    first_seen_at TEXT NOT NULL,
                    last_seen_at TEXT NOT NULL
                );

                CREATE TABLE IF NOT EXISTS daily_call_metrics (
                    install_hash TEXT NOT NULL,
                    metric_date TEXT NOT NULL,
                    mode TEXT NOT NULL,
                    call_count INTEGER NOT NULL,
                    connected_count INTEGER NOT NULL,
                    not_connected_count INTEGER NOT NULL,
                    unknown_count INTEGER NOT NULL,
                    total_duration_seconds INTEGER NOT NULL,
                    updated_at TEXT NOT NULL,
                    PRIMARY KEY (install_hash, metric_date, mode)
                );
                CREATE INDEX IF NOT EXISTS daily_call_metrics_date ON daily_call_metrics(metric_date);

                CREATE TABLE IF NOT EXISTS installation_locations (
                    install_hash TEXT NOT NULL,
                    location_date TEXT NOT NULL,
                    latitude_e7 INTEGER NOT NULL,
                    longitude_e7 INTEGER NOT NULL,
                    accuracy_meters REAL NOT NULL,
                    captured_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL,
                    PRIMARY KEY (install_hash, location_date)
                );
                CREATE INDEX IF NOT EXISTS installation_locations_date
                    ON installation_locations(location_date);

                CREATE TABLE IF NOT EXISTS admin_security (
                    singleton INTEGER PRIMARY KEY CHECK (singleton = 1),
                    password_hash TEXT NOT NULL,
                    session_version INTEGER NOT NULL,
                    updated_at TEXT NOT NULL
                );

                CREATE TABLE IF NOT EXISTS announcements (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    title TEXT NOT NULL,
                    content TEXT NOT NULL,
                    published_at TEXT NOT NULL,
                    revision INTEGER NOT NULL DEFAULT 1,
                    updated_at TEXT NOT NULL,
                    active INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0, 1))
                );
                CREATE INDEX IF NOT EXISTS announcements_published_at ON announcements(published_at DESC);
                """
            )
            installation_day_columns = {
                row["name"] for row in db.execute("PRAGMA table_info(installation_days)").fetchall()
            }
            for column in (
                "ip_address",
                "ip_region",
                "ip_isp",
                "location_region",
                "resolved_region",
                "region_source",
            ):
                if column not in installation_day_columns:
                    db.execute(f"ALTER TABLE installation_days ADD COLUMN {column} TEXT NOT NULL DEFAULT ''")
            if self.ip_geo.available:
                pending_geo_rows = db.execute(
                    """
                    SELECT install_hash, active_date, ip_address, ip_masked
                    FROM installation_days
                    WHERE ip_region = '' OR ip_isp = ''
                    """
                ).fetchall()
                if pending_geo_rows:
                    updates = []
                    for row in pending_geo_rows:
                        lookup_target = row["ip_address"] or row["ip_masked"]
                        region, isp = self.ip_geo.lookup(lookup_target)
                        updates.append((region, isp, row["install_hash"], row["active_date"]))
                    db.executemany(
                        """
                        UPDATE installation_days
                        SET ip_region = ?, ip_isp = ?
                        WHERE install_hash = ? AND active_date = ?
                        """,
                        updates,
                    )
            if self.city_geo.available:
                pending_loc_rows = db.execute(
                    """
                    SELECT d.install_hash, d.active_date, l.latitude_e7, l.longitude_e7
                    FROM installation_days d
                    JOIN installation_locations l
                      ON l.install_hash = d.install_hash AND l.location_date = d.active_date
                    WHERE d.location_region = '' AND l.accuracy_meters <= ?
                    """,
                    (MAX_GEO_LOCATION_ACCURACY_METERS,),
                ).fetchall()
                if pending_loc_rows:
                    loc_updates = []
                    for row in pending_loc_rows:
                        loc_reg = self.city_geo.lookup(
                            row["latitude_e7"] / 10_000_000,
                            row["longitude_e7"] / 10_000_000,
                        )
                        if loc_reg:
                            loc_updates.append((loc_reg, row["install_hash"], row["active_date"]))
                    if loc_updates:
                        db.executemany(
                            """
                            UPDATE installation_days
                            SET location_region = ?
                            WHERE install_hash = ? AND active_date = ?
                            """,
                            loc_updates,
                        )
            obs_seed_rows = db.execute(
                """
                SELECT install_hash, ip_address, ip_masked, location_region, last_seen_at
                FROM installation_days
                WHERE location_region != ''
                """
            ).fetchall()
            if obs_seed_rows:
                obs_updates = []
                for row in obs_seed_rows:
                    ip_val = row["ip_address"] or row["ip_masked"]
                    if not is_ipv6_text(ip_val):
                        continue
                    for plen in (48, 40):
                        pref = ipv6_prefix(ip_val, plen)
                        if pref:
                            obs_updates.append(
                                (pref, plen, row["install_hash"], row["location_region"], row["last_seen_at"])
                            )
                if obs_updates:
                    db.executemany(
                        """
                        INSERT INTO ip_prefix_observations (
                            prefix, prefix_len, install_hash, region, observed_at
                        ) VALUES (?, ?, ?, ?, ?)
                        ON CONFLICT(prefix, prefix_len, install_hash) DO UPDATE SET
                            region=excluded.region,
                            observed_at=excluded.observed_at
                        WHERE excluded.observed_at >= ip_prefix_observations.observed_at
                        """,
                        obs_updates,
                    )
            self._refresh_all_resolved_regions(db)

            announcement_columns = {
                row["name"] for row in db.execute("PRAGMA table_info(announcements)").fetchall()
            }
            if "revision" not in announcement_columns:
                db.execute("ALTER TABLE announcements ADD COLUMN revision INTEGER NOT NULL DEFAULT 1")
            if "updated_at" not in announcement_columns:
                db.execute("ALTER TABLE announcements ADD COLUMN updated_at TEXT NOT NULL DEFAULT ''")
                db.execute("UPDATE announcements SET updated_at = published_at WHERE updated_at = ''")
            if "active" not in announcement_columns:
                db.execute("ALTER TABLE announcements ADD COLUMN active INTEGER NOT NULL DEFAULT 0")
                db.execute(
                    "UPDATE announcements SET active = 1 WHERE id = (SELECT MAX(id) FROM announcements)"
                )
            db.execute(
                "CREATE UNIQUE INDEX IF NOT EXISTS announcements_one_active "
                "ON announcements(active) WHERE active = 1"
            )
            db.execute(
                """
                INSERT OR IGNORE INTO admin_security (
                    singleton, password_hash, session_version, updated_at
                ) VALUES (1, ?, 1, ?)
                """,
                (self.admin_password_hash, iso_timestamp()),
            )

    def admin_auth_state(self) -> tuple[str, int]:
        with self.connection() as db:
            row = db.execute(
                "SELECT password_hash, session_version FROM admin_security WHERE singleton = 1"
            ).fetchone()
        if row is None:
            raise RuntimeError("administrator security state is missing")
        return row["password_hash"], row["session_version"]

    def change_admin_password(self, current_password: str, new_password: str) -> int | None:
        password_hash, session_version = self.admin_auth_state()
        if not verify_password(current_password, password_hash):
            return None
        replacement_hash = encode_password(new_password)
        with self.connection() as db:
            cursor = db.execute(
                """
                UPDATE admin_security
                SET password_hash = ?, session_version = session_version + 1, updated_at = ?
                WHERE singleton = 1 AND password_hash = ? AND session_version = ?
                """,
                (replacement_hash, iso_timestamp(), password_hash, session_version),
            )
            if cursor.rowcount != 1:
                return None
        return session_version + 1

    @staticmethod
    def announcement_payload(row: sqlite3.Row) -> dict[str, Any]:
        return {
            "id": row["id"],
            "title": row["title"],
            "content": row["content"],
            "publishedAt": row["published_at"],
            "revision": row["revision"],
            "updatedAt": row["updated_at"],
            "active": bool(row["active"]),
        }

    def publish_announcement(self, title: Any, content: Any) -> dict[str, Any]:
        normalized_title, normalized_content = validate_announcement(title, content)
        published_at = iso_timestamp()
        with self.connection() as db:
            db.execute("UPDATE announcements SET active = 0 WHERE active = 1")
            cursor = db.execute(
                """
                INSERT INTO announcements (
                    title, content, published_at, revision, updated_at, active
                ) VALUES (?, ?, ?, 1, ?, 1)
                """,
                (normalized_title, normalized_content, published_at, published_at),
            )
            row = db.execute(
                "SELECT * FROM announcements WHERE id = ?",
                (cursor.lastrowid,),
            ).fetchone()
        if row is None:
            raise RuntimeError("published announcement could not be loaded")
        return self.announcement_payload(row)

    def latest_announcement(self) -> dict[str, Any] | None:
        with self.connection() as db:
            row = db.execute(
                "SELECT * FROM announcements WHERE active = 1 LIMIT 1"
            ).fetchone()
        return self.announcement_payload(row) if row is not None else None

    def announcements(self, limit: int = 20) -> list[dict[str, Any]]:
        with self.connection() as db:
            rows = db.execute(
                "SELECT * FROM announcements ORDER BY id DESC LIMIT ?",
                (max(1, min(100, limit)),),
            ).fetchall()
        return [self.announcement_payload(row) for row in rows]

    def update_announcement(self, announcement_id: int, title: Any, content: Any) -> dict[str, Any] | None:
        normalized_title, normalized_content = validate_announcement(title, content)
        with self.connection() as db:
            cursor = db.execute(
                """
                UPDATE announcements
                SET title = ?, content = ?, revision = revision + 1, updated_at = ?
                WHERE id = ?
                """,
                (normalized_title, normalized_content, iso_timestamp(), announcement_id),
            )
            if cursor.rowcount != 1:
                return None
            row = db.execute("SELECT * FROM announcements WHERE id = ?", (announcement_id,)).fetchone()
        return self.announcement_payload(row) if row is not None else None

    def delete_announcement(self, announcement_id: int) -> bool:
        with self.connection() as db:
            cursor = db.execute("DELETE FROM announcements WHERE id = ?", (announcement_id,))
        return cursor.rowcount == 1

    @staticmethod
    def _prefix_consensus_map(
        db: sqlite3.Connection,
        targets: set[tuple[int, str]] | None = None,
    ) -> dict[tuple[int, str], str]:
        if targets is not None and not targets:
            return {}
        if targets is None:
            rows = db.execute(
                "SELECT prefix_len, prefix, region FROM ip_prefix_observations"
            ).fetchall()
        else:
            rows = []
            for plen, pref in targets:
                rows.extend(
                    db.execute(
                        "SELECT prefix_len, prefix, region FROM ip_prefix_observations WHERE prefix_len = ? AND prefix = ?",
                        (plen, pref),
                    ).fetchall()
                )
        buckets: dict[tuple[int, str], Counter[str]] = {}
        for row in rows:
            key = (int(row["prefix_len"]), row["prefix"])
            counter = buckets.get(key)
            if counter is None:
                counter = Counter()
                buckets[key] = counter
            counter[row["region"]] += 1

        consensus: dict[tuple[int, str], str] = {}
        for (plen, pref), counter in buckets.items():
            total = sum(counter.values())
            if total < SUBNET_LEARN_MIN_DEVICES.get(plen, 2):
                continue
            top_region, top_count = counter.most_common(1)[0]
            if top_count * 100 >= total * SUBNET_LEARN_MIN_RATIO_PERCENT:
                consensus[(plen, pref)] = top_region
        return consensus

    @staticmethod
    def _compute_resolved_region(
        ip_text: str,
        ip_region: str,
        same_day_loc: str,
        recent_loc: str,
        consensus_48: str,
        consensus_40: str,
    ) -> tuple[str, str]:
        if same_day_loc:
            return (same_day_loc, "gps")
        if recent_loc:
            return (recent_loc, "gps_recent")
        if is_ipv6_text(ip_text):
            if consensus_48:
                return (consensus_48, "subnet_48")
            if consensus_40:
                return (consensus_40, "subnet_40")
        return (ip_region or "未知", "ip")

    def _lookup_recent_location_region(
        self,
        db: sqlite3.Connection,
        install_hash: str,
        reference_date: str,
    ) -> str:
        if not self.city_geo.available:
            return ""
        try:
            ref_date = dt.date.fromisoformat(reference_date)
        except ValueError:
            return ""
        min_date = (ref_date - dt.timedelta(days=RECENT_LOCATION_WINDOW_DAYS)).isoformat()
        row = db.execute(
            """
            SELECT latitude_e7, longitude_e7
            FROM installation_locations
            WHERE install_hash = ?
              AND location_date BETWEEN ? AND ?
              AND accuracy_meters <= ?
            ORDER BY location_date DESC, captured_at DESC
            LIMIT 1
            """,
            (install_hash, min_date, reference_date, MAX_GEO_LOCATION_ACCURACY_METERS),
        ).fetchone()
        if row is None:
            return ""
        return self.city_geo.lookup(row["latitude_e7"] / 10_000_000, row["longitude_e7"] / 10_000_000)

    def _refresh_all_resolved_regions(self, db: sqlite3.Connection) -> None:
        consensus = self._prefix_consensus_map(db)
        locations_by_install: dict[str, list[tuple[str, int, int]]] = {}
        if self.city_geo.available:
            loc_rows = db.execute(
                """
                SELECT install_hash, location_date, latitude_e7, longitude_e7
                FROM installation_locations
                WHERE accuracy_meters <= ?
                ORDER BY location_date DESC, captured_at DESC
                """,
                (MAX_GEO_LOCATION_ACCURACY_METERS,),
            ).fetchall()
            for loc_row in loc_rows:
                locations_by_install.setdefault(loc_row["install_hash"], []).append(
                    (loc_row["location_date"], loc_row["latitude_e7"], loc_row["longitude_e7"])
                )

        day_rows = db.execute(
            """
            SELECT install_hash, active_date, ip_address, ip_masked, ip_region,
                   location_region, resolved_region, region_source
            FROM installation_days
            """
        ).fetchall()
        updates = []
        for row in day_rows:
            ip_val = row["ip_address"] or row["ip_masked"]
            same_day_loc = row["location_region"]
            c48 = ""
            c40 = ""
            recent_loc = ""
            if not same_day_loc and self.city_geo.available:
                candidates = locations_by_install.get(row["install_hash"], ())
                if candidates:
                    try:
                        ref_date = dt.date.fromisoformat(row["active_date"])
                        min_date = (ref_date - dt.timedelta(days=RECENT_LOCATION_WINDOW_DAYS)).isoformat()
                        for loc_date, lat_e7, lon_e7 in candidates:
                            if min_date <= loc_date <= row["active_date"]:
                                recent_loc = self.city_geo.lookup(lat_e7 / 10_000_000, lon_e7 / 10_000_000)
                                if recent_loc:
                                    break
                    except ValueError:
                        pass
            if is_ipv6_text(ip_val) and not same_day_loc and not recent_loc:
                p48 = ipv6_prefix(ip_val, 48)
                p40 = ipv6_prefix(ip_val, 40)
                c48 = consensus.get((48, p48), "") if p48 else ""
                c40 = consensus.get((40, p40), "") if p40 else ""
            new_resolved, new_source = self._compute_resolved_region(
                ip_val,
                row["ip_region"],
                same_day_loc,
                recent_loc,
                c48,
                c40,
            )
            if new_resolved != row["resolved_region"] or new_source != row["region_source"]:
                updates.append((new_resolved, new_source, row["install_hash"], row["active_date"]))
        if updates:
            db.executemany(
                """
                UPDATE installation_days
                SET resolved_region = ?, region_source = ?
                WHERE install_hash = ? AND active_date = ?
                """,
                updates,
            )

    def ingest(self, payload: dict[str, Any], client_ip: str, country_code: str) -> None:
        now = iso_timestamp()
        install_hash = keyed_hash(self.identifier_secret, payload["anonymousId"])
        resolved_ip = select_preferred_ip([client_ip], fallback="unknown")
        ip_hash = keyed_hash(self.identifier_secret, resolved_ip)
        ip_region, ip_isp = self.ip_geo.lookup(resolved_ip)
        country = country_code if COUNTRY_PATTERN.fullmatch(country_code) else "ZZ"
        should_update_ip_sql = (
            "(excluded.ip_address LIKE '%.%' AND excluded.ip_address != 'unknown') "
            "OR (installation_days.ip_address NOT LIKE '%.%' "
            "AND excluded.ip_address != '' AND excluded.ip_address != 'unknown')"
        )
        with self.connection() as db:
            db.execute("BEGIN IMMEDIATE")
            db.execute(
                """
                INSERT INTO installations (install_hash, first_seen_at, last_seen_at) VALUES (?, ?, ?)
                ON CONFLICT(install_hash) DO UPDATE SET last_seen_at=excluded.last_seen_at
                """,
                (install_hash, now, now),
            )
            db.execute(
                f"""
                INSERT INTO installation_days (
                    install_hash, active_date, first_seen_at, last_seen_at, app_version,
                    android_api, mode, locale, timezone, country_code, ip_hash, ip_masked,
                    ip_address, ip_region, ip_isp
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(install_hash, active_date) DO UPDATE SET
                    last_seen_at=excluded.last_seen_at,
                    app_version=excluded.app_version,
                    android_api=excluded.android_api,
                    mode=excluded.mode,
                    locale=excluded.locale,
                    timezone=excluded.timezone,
                    country_code=excluded.country_code,
                    ip_hash=CASE WHEN {should_update_ip_sql} THEN excluded.ip_hash ELSE installation_days.ip_hash END,
                    ip_masked=CASE WHEN {should_update_ip_sql} THEN excluded.ip_masked ELSE installation_days.ip_masked END,
                    ip_region=CASE WHEN {should_update_ip_sql} THEN excluded.ip_region ELSE installation_days.ip_region END,
                    ip_isp=CASE WHEN {should_update_ip_sql} THEN excluded.ip_isp ELSE installation_days.ip_isp END,
                    ip_address=CASE WHEN {should_update_ip_sql} THEN excluded.ip_address ELSE installation_days.ip_address END
                """,
                (
                    install_hash,
                    payload["date"],
                    now,
                    now,
                    payload["appVersion"],
                    payload["androidApi"],
                    payload["mode"],
                    payload["locale"],
                    payload["timezone"],
                    country,
                    ip_hash,
                    masked_ip(resolved_ip),
                    resolved_ip,
                    ip_region,
                    ip_isp,
                ),
            )
            for metric in payload["dailyMetrics"]:
                db.execute(
                    """
                    INSERT INTO daily_call_metrics (
                        install_hash, metric_date, mode, call_count, connected_count,
                        not_connected_count, unknown_count, total_duration_seconds, updated_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(install_hash, metric_date, mode) DO UPDATE SET
                        call_count=MAX(call_count, excluded.call_count),
                        connected_count=MAX(connected_count, excluded.connected_count),
                        not_connected_count=MAX(not_connected_count, excluded.not_connected_count),
                        unknown_count=MAX(unknown_count, excluded.unknown_count),
                        total_duration_seconds=MAX(total_duration_seconds, excluded.total_duration_seconds),
                        updated_at=excluded.updated_at
                    """,
                    (
                        install_hash,
                        metric["date"],
                        metric["mode"],
                        metric["callCount"],
                        metric["connectedCount"],
                        metric["notConnectedCount"],
                        metric["unknownCount"],
                        metric["totalDurationSeconds"],
                        now,
                    ),
                )
            for location in payload["locations"]:
                db.execute(
                    """
                    INSERT INTO installation_locations (
                        install_hash, location_date, latitude_e7, longitude_e7,
                        accuracy_meters, captured_at, updated_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(install_hash, location_date) DO UPDATE SET
                        latitude_e7=excluded.latitude_e7,
                        longitude_e7=excluded.longitude_e7,
                        accuracy_meters=excluded.accuracy_meters,
                        captured_at=excluded.captured_at,
                        updated_at=excluded.updated_at
                    WHERE excluded.captured_at >= installation_locations.captured_at
                    """,
                    (
                        install_hash,
                        location["date"],
                        location["latitudeE7"],
                        location["longitudeE7"],
                        location["accuracyMeters"],
                        location["capturedAt"],
                        now,
                    ),
                )

            affected_dates = {payload["date"]}
            loc_dates = {location["date"] for location in payload["locations"]}
            affected_dates.update(loc_dates)
            if self.city_geo.available and loc_dates:
                for loc_date in loc_dates:
                    loc_row = db.execute(
                        """
                        SELECT latitude_e7, longitude_e7, accuracy_meters
                        FROM installation_locations
                        WHERE install_hash = ? AND location_date = ?
                        """,
                        (install_hash, loc_date),
                    ).fetchone()
                    if loc_row is not None and loc_row["accuracy_meters"] <= MAX_GEO_LOCATION_ACCURACY_METERS:
                        loc_reg = self.city_geo.lookup(
                            loc_row["latitude_e7"] / 10_000_000,
                            loc_row["longitude_e7"] / 10_000_000,
                        )
                        if loc_reg:
                            db.execute(
                                """
                                UPDATE installation_days
                                SET location_region = ?
                                WHERE install_hash = ? AND active_date = ?
                                """,
                                (loc_reg, install_hash, loc_date),
                            )

            touched_prefixes: set[tuple[int, str]] = set()
            for target_date in sorted(affected_dates):
                day_row = db.execute(
                    """
                    SELECT ip_address, ip_masked, ip_region, location_region, last_seen_at, country_code
                    FROM installation_days
                    WHERE install_hash = ? AND active_date = ?
                    """,
                    (install_hash, target_date),
                ).fetchone()
                if day_row is None:
                    continue
                ip_val = day_row["ip_address"] or day_row["ip_masked"]
                same_day_loc = day_row["location_region"]
                if is_ipv6_text(ip_val) and same_day_loc and day_row["country_code"] in {"CN", "ZZ"}:
                    for plen in (48, 40):
                        pref = ipv6_prefix(ip_val, plen)
                        if pref:
                            db.execute(
                                """
                                INSERT INTO ip_prefix_observations (
                                    prefix, prefix_len, install_hash, region, observed_at
                                ) VALUES (?, ?, ?, ?, ?)
                                ON CONFLICT(prefix, prefix_len, install_hash) DO UPDATE SET
                                    region=excluded.region,
                                    observed_at=excluded.observed_at
                                WHERE excluded.observed_at >= ip_prefix_observations.observed_at
                                """,
                                (pref, plen, install_hash, same_day_loc, day_row["last_seen_at"]),
                            )
                            touched_prefixes.add((plen, pref))
                recent_loc = ""
                if not same_day_loc:
                    recent_loc = self._lookup_recent_location_region(db, install_hash, target_date)
                c48 = ""
                c40 = ""
                if is_ipv6_text(ip_val) and not same_day_loc and not recent_loc:
                    p48 = ipv6_prefix(ip_val, 48)
                    p40 = ipv6_prefix(ip_val, 40)
                    needed = set()
                    if p48:
                        needed.add((48, p48))
                    if p40:
                        needed.add((40, p40))
                    consensus = self._prefix_consensus_map(db, needed)
                    c48 = consensus.get((48, p48), "") if p48 else ""
                    c40 = consensus.get((40, p40), "") if p40 else ""
                new_resolved, new_source = self._compute_resolved_region(
                    ip_val,
                    day_row["ip_region"],
                    same_day_loc,
                    recent_loc,
                    c48,
                    c40,
                )
                db.execute(
                    """
                    UPDATE installation_days
                    SET resolved_region = ?, region_source = ?
                    WHERE install_hash = ? AND active_date = ?
                    """,
                    (new_resolved, new_source, install_hash, target_date),
                )

            if touched_prefixes:
                refreshed_consensus = self._prefix_consensus_map(db, touched_prefixes)
                peer_rows = db.execute(
                    """
                    SELECT install_hash, active_date, ip_address, ip_masked, ip_region,
                           resolved_region, region_source
                    FROM installation_days
                    WHERE location_region = ''
                      AND (ip_address LIKE '%:%' OR (ip_address = '' AND ip_masked LIKE '%:%'))
                    """
                ).fetchall()
                peer_updates = []
                for peer in peer_rows:
                    peer_ip = peer["ip_address"] or peer["ip_masked"]
                    p48 = ipv6_prefix(peer_ip, 48)
                    p40 = ipv6_prefix(peer_ip, 40)
                    if (48, p48) not in touched_prefixes and (40, p40) not in touched_prefixes:
                        continue
                    recent_loc = self._lookup_recent_location_region(
                        db, peer["install_hash"], peer["active_date"]
                    )
                    c48 = ""
                    c40 = ""
                    if not recent_loc:
                        c48 = refreshed_consensus.get((48, p48), "") if p48 else ""
                        c40 = refreshed_consensus.get((40, p40), "") if p40 else ""
                        if not c48 and not c40:
                            peer_consensus = self._prefix_consensus_map(
                                db,
                                {k for k in ((48, p48), (40, p40)) if k[1]},
                            )
                            c48 = peer_consensus.get((48, p48), "") if p48 else ""
                            c40 = peer_consensus.get((40, p40), "") if p40 else ""
                    new_resolved, new_source = self._compute_resolved_region(
                        peer_ip,
                        peer["ip_region"],
                        "",
                        recent_loc,
                        c48,
                        c40,
                    )
                    if new_resolved != peer["resolved_region"] or new_source != peer["region_source"]:
                        peer_updates.append(
                            (new_resolved, new_source, peer["install_hash"], peer["active_date"])
                        )
                if peer_updates:
                    db.executemany(
                        """
                        UPDATE installation_days
                        SET resolved_region = ?, region_source = ?
                        WHERE install_hash = ? AND active_date = ?
                        """,
                        peer_updates,
                    )

            cutoff = (self.today() - dt.timedelta(days=self.retention_days)).isoformat()
            cutoff_ts = f"{cutoff}T00:00:00Z"
            db.execute("DELETE FROM installation_days WHERE active_date < ?", (cutoff,))
            db.execute("DELETE FROM installation_locations WHERE location_date < ?", (cutoff,))
            db.execute("DELETE FROM ip_prefix_observations WHERE observed_at < ?", (cutoff_ts,))

    @staticmethod
    def _map_metrics(row: sqlite3.Row | dict[str, Any], devices: int = 1) -> dict[str, Any]:
        calls = int(row["calls"] or 0)
        connected = int(row["connected"] or 0)
        not_connected = int(row["not_connected"] or 0)
        unknown = int(row["unknown"] or 0)
        duration = int(row["duration"] or 0)
        denominator = connected + not_connected
        return {
            "devices": devices,
            "calls": calls,
            "connected": connected,
            "notConnected": not_connected,
            "unknown": unknown,
            "totalDurationSeconds": duration,
            "connectionRate": connected / denominator if denominator else 0,
            "averageDurationSeconds": duration / connected if connected else 0,
        }

    @staticmethod
    def _cluster_key(latitude: float, longitude: float, zoom: int) -> tuple[int, int]:
        scale = 256 * (2 ** zoom)
        sin_latitude = max(-0.9999, min(0.9999, math.sin(math.radians(latitude))))
        pixel_x = (longitude + 180.0) / 360.0 * scale
        pixel_y = (0.5 - math.log((1 + sin_latitude) / (1 - sin_latitude)) / (4 * math.pi)) * scale
        return (
            math.floor(pixel_x / MAP_CLUSTER_CELL_PIXELS),
            math.floor(pixel_y / MAP_CLUSTER_CELL_PIXELS),
        )

    def map_data(
        self,
        days_or_start: int | str,
        zoom: int,
        bounds: tuple[float, float, float, float],
        end_date: str | None = None,
    ) -> dict[str, Any]:
        today = self.today()
        if isinstance(days_or_start, int):
            days = days_or_start
            start = (today - dt.timedelta(days=days - 1)).isoformat()
            end = today.isoformat()
            range_days = days
        else:
            start = days_or_start
            end = end_date or days_or_start
            try:
                range_days = max(1, (dt.date.fromisoformat(end) - dt.date.fromisoformat(start)).days + 1)
            except ValueError:
                range_days = 1
        west, south, east, north = bounds
        longitude_filter = (
            "ranked.longitude_e7 BETWEEN ? AND ?"
            if west <= east
            else "(ranked.longitude_e7 >= ? OR ranked.longitude_e7 <= ?)"
        )
        with self.connection() as db:
            rows = db.execute(
                f"""
                WITH ranked AS (
                    SELECT install_hash, location_date, latitude_e7, longitude_e7,
                           accuracy_meters, captured_at,
                           ROW_NUMBER() OVER (
                               PARTITION BY install_hash
                               ORDER BY location_date DESC, captured_at DESC
                           ) AS position_rank
                    FROM installation_locations
                    WHERE location_date BETWEEN ? AND ?
                ), calls AS (
                    SELECT install_hash,
                           SUM(call_count) AS calls,
                           SUM(connected_count) AS connected,
                           SUM(not_connected_count) AS not_connected,
                           SUM(unknown_count) AS unknown,
                           SUM(total_duration_seconds) AS duration
                    FROM daily_call_metrics
                    WHERE metric_date BETWEEN ? AND ?
                    GROUP BY install_hash
                )
                SELECT substr(ranked.install_hash, 1, 10) AS installation,
                       ranked.install_hash AS install_hash,
                       ranked.location_date, ranked.latitude_e7, ranked.longitude_e7,
                       ranked.accuracy_meters, ranked.captured_at,
                       COALESCE(calls.calls, 0) AS calls,
                       COALESCE(calls.connected, 0) AS connected,
                       COALESCE(calls.not_connected, 0) AS not_connected,
                       COALESCE(calls.unknown, 0) AS unknown,
                       COALESCE(calls.duration, 0) AS duration
                FROM ranked
                LEFT JOIN calls ON calls.install_hash = ranked.install_hash
                WHERE ranked.position_rank = 1
                  AND ranked.latitude_e7 BETWEEN ? AND ?
                  AND {longitude_filter}
                ORDER BY ranked.captured_at DESC, ranked.install_hash
                """,
                (
                    start,
                    end,
                    start,
                    end,
                    round(south * 10_000_000),
                    round(north * 10_000_000),
                    round(west * 10_000_000),
                    round(east * 10_000_000),
                ),
            ).fetchall()

        if zoom >= MAP_RAW_ZOOM:
            truncated = len(rows) > MAP_RAW_LIMIT
            items = []
            for row in rows[:MAP_RAW_LIMIT]:
                item = {
                    "kind": "device",
                    "latitude": row["latitude_e7"] / 10_000_000,
                    "longitude": row["longitude_e7"] / 10_000_000,
                    "installation": row["installation"],
                    "deviceKey": row["install_hash"],
                    "locationDate": row["location_date"],
                    "capturedAt": row["captured_at"],
                    "accuracyMeters": round(row["accuracy_meters"], 1),
                }
                item.update(self._map_metrics(row))
                items.append(item)
            mode = "devices"
        else:
            groups: dict[tuple[int, int], dict[str, Any]] = {}
            for row in rows:
                latitude = row["latitude_e7"] / 10_000_000
                longitude = row["longitude_e7"] / 10_000_000
                group = groups.setdefault(
                    self._cluster_key(latitude, longitude, zoom),
                    {
                        "latitude_total": 0.0,
                        "longitude_total": 0.0,
                        "devices": 0,
                        "calls": 0,
                        "connected": 0,
                        "not_connected": 0,
                        "unknown": 0,
                        "duration": 0,
                    },
                )
                group["latitude_total"] += latitude
                group["longitude_total"] += longitude
                group["devices"] += 1
                for target, source in (
                    ("calls", "calls"),
                    ("connected", "connected"),
                    ("not_connected", "not_connected"),
                    ("unknown", "unknown"),
                    ("duration", "duration"),
                ):
                    group[target] += int(row[source] or 0)
            items = []
            for group in groups.values():
                item = {
                    "kind": "cluster",
                    "latitude": group["latitude_total"] / group["devices"],
                    "longitude": group["longitude_total"] / group["devices"],
                }
                item.update(self._map_metrics(group, group["devices"]))
                items.append(item)
            truncated = False
            mode = "clusters"
        return {
            "generatedAt": iso_timestamp(),
            "rangeDays": range_days,
            "startDate": start,
            "endDate": end,
            "zoom": zoom,
            "mode": mode,
            "truncated": truncated,
            "items": items,
        }

    @staticmethod
    def _hash_prefix_bounds(prefix: str) -> tuple[str, str]:
        return prefix, f"{prefix}~"

    def _device_profile(self, db: sqlite3.Connection, install_hash: str) -> dict[str, Any] | None:
        install_row = db.execute(
            """
            SELECT install_hash, first_seen_at, last_seen_at
            FROM installations
            WHERE install_hash = ?
            """,
            (install_hash,),
        ).fetchone()
        if install_row is None:
            return None
        latest_day = db.execute(
            """
            SELECT last_seen_at, app_version, android_api, mode, country_code, timezone,
                   ip_masked,
                   CASE WHEN ip_address != '' THEN ip_address ELSE ip_masked END AS ip_address,
                   CASE WHEN resolved_region != '' THEN resolved_region
                        WHEN ip_region != '' THEN ip_region
                        ELSE '' END AS resolved_region,
                   ip_isp
            FROM installation_days
            WHERE install_hash = ?
            ORDER BY active_date DESC, last_seen_at DESC
            LIMIT 1
            """,
            (install_hash,),
        ).fetchone()
        loc_stats = db.execute(
            """
            SELECT COUNT(*) AS location_count
            FROM installation_locations
            WHERE install_hash = ?
            """,
            (install_hash,),
        ).fetchone()
        latest_loc = db.execute(
            """
            SELECT location_date, latitude_e7, longitude_e7, accuracy_meters, captured_at
            FROM installation_locations
            WHERE install_hash = ?
            ORDER BY location_date DESC, captured_at DESC
            LIMIT 1
            """,
            (install_hash,),
        ).fetchone()
        return {
            "exists": True,
            "installation": install_hash[:10],
            "deviceKey": install_hash,
            "firstSeenAt": install_row["first_seen_at"],
            "lastSeenAt": latest_day["last_seen_at"] if latest_day is not None else install_row["last_seen_at"],
            "appVersion": latest_day["app_version"] if latest_day is not None else None,
            "androidApi": latest_day["android_api"] if latest_day is not None else None,
            "mode": latest_day["mode"] if latest_day is not None else None,
            "countryCode": latest_day["country_code"] if latest_day is not None else None,
            "timezone": latest_day["timezone"] if latest_day is not None else None,
            "ipMasked": latest_day["ip_masked"] if latest_day is not None else None,
            "ipAddress": latest_day["ip_address"] if latest_day is not None else None,
            "resolvedRegion": (latest_day["resolved_region"] or None) if latest_day is not None else None,
            "ipIsp": (latest_day["ip_isp"] or None) if latest_day is not None else None,
            "locationCount": int(loc_stats["location_count"]) if loc_stats is not None else 0,
            "latestLocationDate": latest_loc["location_date"] if latest_loc is not None else None,
            "latestCapturedAt": latest_loc["captured_at"] if latest_loc is not None else None,
            "latestLatitude": latest_loc["latitude_e7"] / 10_000_000 if latest_loc is not None else None,
            "latestLongitude": latest_loc["longitude_e7"] / 10_000_000 if latest_loc is not None else None,
            "latestAccuracyMeters": round(latest_loc["accuracy_meters"], 1) if latest_loc is not None else None,
        }

    def search_devices(self, query: str, limit: int = 10) -> dict[str, Any]:
        prefix = query.strip().lower()
        clamped_limit = max(1, min(20, limit))
        with self.connection() as db:
            if len(prefix) == 64:
                rows = db.execute(
                    """
                    SELECT install_hash
                    FROM installations
                    WHERE install_hash = ?
                    LIMIT 1
                    """,
                    (prefix,),
                ).fetchall()
            else:
                low, high = self._hash_prefix_bounds(prefix)
                rows = db.execute(
                    """
                    SELECT install_hash
                    FROM installations
                    WHERE install_hash >= ? AND install_hash < ?
                    ORDER BY last_seen_at DESC, install_hash ASC
                    LIMIT ?
                    """,
                    (low, high, clamped_limit + 1),
                ).fetchall()
            truncated = len(rows) > clamped_limit
            matches: list[dict[str, Any]] = []
            for row in rows[:clamped_limit]:
                profile = self._device_profile(db, row["install_hash"])
                if profile is not None:
                    matches.append(profile)
        return {
            "query": prefix,
            "truncated": truncated,
            "matches": matches,
        }

    def device_track(
        self,
        installation: str,
        start_date: str,
        end_date: str,
    ) -> dict[str, Any]:
        prefix = installation.strip().lower()
        with self.connection() as db:
            if len(prefix) == 64:
                resolved_row = db.execute(
                    "SELECT install_hash FROM installations WHERE install_hash = ? LIMIT 1",
                    (prefix,),
                ).fetchone()
            else:
                low, high = self._hash_prefix_bounds(prefix)
                resolved_row = db.execute(
                    """
                    SELECT install_hash
                    FROM installations
                    WHERE install_hash >= ? AND install_hash < ?
                    ORDER BY last_seen_at DESC, install_hash ASC
                    LIMIT 1
                    """,
                    (low, high),
                ).fetchone()
            resolved_hash = resolved_row["install_hash"] if resolved_row is not None else None
            profile = self._device_profile(db, resolved_hash) if resolved_hash is not None else None
            if resolved_hash is not None:
                rows = db.execute(
                    """
                    SELECT
                        loc.install_hash,
                        loc.location_date,
                        loc.latitude_e7,
                        loc.longitude_e7,
                        loc.accuracy_meters,
                        loc.captured_at,
                        COALESCE(c.calls, 0) AS calls,
                        COALESCE(c.connected, 0) AS connected,
                        COALESCE(c.not_connected, 0) AS not_connected,
                        COALESCE(c.unknown, 0) AS unknown,
                        COALESCE(c.duration, 0) AS duration
                    FROM installation_locations loc
                    LEFT JOIN (
                        SELECT install_hash, metric_date,
                               SUM(call_count) AS calls,
                               SUM(connected_count) AS connected,
                               SUM(not_connected_count) AS not_connected,
                               SUM(unknown_count) AS unknown,
                               SUM(total_duration_seconds) AS duration
                        FROM daily_call_metrics
                        WHERE install_hash = ?
                        GROUP BY install_hash, metric_date
                    ) c ON c.install_hash = loc.install_hash AND c.metric_date = loc.location_date
                    WHERE loc.install_hash = ?
                      AND loc.location_date BETWEEN ? AND ?
                    ORDER BY loc.location_date ASC, loc.captured_at ASC
                    """,
                    (resolved_hash, resolved_hash, start_date, end_date),
                ).fetchall()
            else:
                rows = []
        points = []
        total_calls = 0
        total_connected = 0
        total_not_connected = 0
        total_unknown = 0
        total_duration = 0
        install_prefix = resolved_hash[:10] if resolved_hash else prefix[:10]
        for row in rows:
            calls = int(row["calls"] or 0)
            connected = int(row["connected"] or 0)
            not_connected = int(row["not_connected"] or 0)
            unknown = int(row["unknown"] or 0)
            duration = int(row["duration"] or 0)
            total_calls += calls
            total_connected += connected
            total_not_connected += not_connected
            total_unknown += unknown
            total_duration += duration
            denom = connected + not_connected
            points.append({
                "date": row["location_date"],
                "latitude": row["latitude_e7"] / 10_000_000,
                "longitude": row["longitude_e7"] / 10_000_000,
                "accuracyMeters": round(row["accuracy_meters"], 1),
                "capturedAt": row["captured_at"],
                "calls": calls,
                "connected": connected,
                "notConnected": not_connected,
                "unknown": unknown,
                "totalDurationSeconds": duration,
                "connectionRate": round(connected / denom, 4) if denom > 0 else 0.0,
                "averageDurationSeconds": round(duration / connected, 1) if connected > 0 else 0.0,
            })
        overall_denom = total_connected + total_not_connected
        return {
            "installation": install_prefix,
            "deviceKey": resolved_hash,
            "device": profile or {
                "exists": False,
                "installation": install_prefix,
                "deviceKey": None,
                "locationCount": 0,
                "latestLocationDate": None,
            },
            "startDate": start_date,
            "endDate": end_date,
            "totalPoints": len(points),
            "metrics": {
                "calls": total_calls,
                "connected": total_connected,
                "notConnected": total_not_connected,
                "unknown": total_unknown,
                "totalDurationSeconds": total_duration,
                "connectionRate": round(total_connected / overall_denom, 4) if overall_denom > 0 else 0.0,
                "averageDurationSeconds": round(total_duration / total_connected, 1) if total_connected > 0 else 0.0,
            },
            "points": points,
        }

    def dashboard(self, days: int) -> dict[str, Any]:
        today = self.today()
        start_date_obj = today - dt.timedelta(days=days - 1)
        start = start_date_obj.isoformat()
        today_text = today.isoformat()
        yesterday_text = (today - dt.timedelta(days=1)).isoformat()
        prev_start = (start_date_obj - dt.timedelta(days=days)).isoformat()
        prev_end = (start_date_obj - dt.timedelta(days=1)).isoformat()
        with self.connection() as db:
            summary = db.execute(
                """
                SELECT
                  COUNT(DISTINCT CASE WHEN active_date = ? THEN install_hash END) AS active_today,
                  COUNT(DISTINCT CASE WHEN active_date = ? THEN install_hash END) AS active_yesterday,
                  COUNT(DISTINCT CASE WHEN active_date >= ? THEN install_hash END) AS active_range,
                  COUNT(DISTINCT CASE WHEN active_date >= ? THEN ip_hash END) AS ip_count,
                  COUNT(DISTINCT CASE WHEN active_date BETWEEN ? AND ? THEN install_hash END) AS previous_active_range
                FROM installation_days WHERE active_date >= ?
                """,
                (today_text, yesterday_text, start, start, prev_start, prev_end, min(prev_start, yesterday_text)),
            ).fetchone()
            all_time = db.execute("SELECT COUNT(*) AS value FROM installations").fetchone()
            located_row = db.execute(
                """
                SELECT COUNT(DISTINCT install_hash) AS value
                FROM installation_locations
                WHERE location_date >= ?
                """,
                (start,),
            ).fetchone()
            calls = db.execute(
                """
                SELECT COALESCE(SUM(call_count), 0) AS calls,
                       COALESCE(SUM(connected_count), 0) AS connected,
                       COALESCE(SUM(not_connected_count), 0) AS not_connected,
                       COALESCE(SUM(unknown_count), 0) AS unknown,
                       COALESCE(SUM(total_duration_seconds), 0) AS duration
                FROM daily_call_metrics WHERE metric_date >= ?
                """,
                (start,),
            ).fetchone()
            day_calls = db.execute(
                """
                SELECT
                  COALESCE(SUM(CASE WHEN metric_date = ? THEN call_count ELSE 0 END), 0) AS calls_today,
                  COALESCE(SUM(CASE WHEN metric_date = ? THEN connected_count ELSE 0 END), 0) AS connected_today,
                  COALESCE(SUM(CASE WHEN metric_date = ? THEN call_count ELSE 0 END), 0) AS calls_yesterday,
                  COALESCE(SUM(CASE WHEN metric_date = ? THEN connected_count ELSE 0 END), 0) AS connected_yesterday
                FROM daily_call_metrics WHERE metric_date IN (?, ?)
                """,
                (today_text, today_text, yesterday_text, yesterday_text, today_text, yesterday_text),
            ).fetchone()
            prev_calls = db.execute(
                """
                SELECT COALESCE(SUM(call_count), 0) AS calls,
                       COALESCE(SUM(connected_count), 0) AS connected,
                       COALESCE(SUM(not_connected_count), 0) AS not_connected
                FROM daily_call_metrics WHERE metric_date BETWEEN ? AND ?
                """,
                (prev_start, prev_end),
            ).fetchone()
            trend_rows = db.execute(
                """
                WITH RECURSIVE dates(value) AS (
                    SELECT date(?) UNION ALL SELECT date(value, '+1 day') FROM dates WHERE value < date(?)
                ), active AS (
                    SELECT active_date, COUNT(DISTINCT install_hash) AS installations
                    FROM installation_days WHERE active_date >= ? GROUP BY active_date
                ), calls AS (
                    SELECT metric_date,
                           SUM(call_count) AS call_count,
                           SUM(connected_count) AS connected_count,
                           SUM(not_connected_count) AS not_connected_count,
                           SUM(unknown_count) AS unknown_count,
                           SUM(total_duration_seconds) AS duration_seconds
                    FROM daily_call_metrics WHERE metric_date >= ? GROUP BY metric_date
                )
                SELECT dates.value AS date,
                       COALESCE(active.installations, 0) AS installations,
                       COALESCE(calls.call_count, 0) AS calls,
                       COALESCE(calls.connected_count, 0) AS connected,
                       COALESCE(calls.not_connected_count, 0) AS not_connected,
                       COALESCE(calls.unknown_count, 0) AS unknown,
                       COALESCE(calls.duration_seconds, 0) AS duration
                FROM dates LEFT JOIN active ON active.active_date=dates.value
                           LEFT JOIN calls ON calls.metric_date=dates.value ORDER BY dates.value
                """,
                (start, today_text, start, start),
            ).fetchall()
            dimensions: dict[str, list[dict[str, Any]]] = {}
            for name, expression in {
                "versions": "app_version",
                "modes": "mode",
                "countries": "country_code",
                "timezones": "timezone",
                "androidVersions": "android_api",
                "ipRegions": (
                    "CASE WHEN resolved_region != '' THEN resolved_region "
                    "WHEN ip_region != '' THEN ip_region ELSE '未知' END"
                ),
                "ipIsps": "CASE WHEN ip_isp != '' THEN ip_isp ELSE '未知' END",
            }.items():
                rows = db.execute(
                    f"""
                    SELECT {expression} AS label, COUNT(DISTINCT install_hash) AS value
                    FROM installation_days WHERE active_date >= ?
                    GROUP BY {expression} ORDER BY value DESC, label LIMIT 12
                    """,
                    (start,),
                ).fetchall()
                dimensions[name] = [dict(row) for row in rows]
            recent_rows = db.execute(
                """
                WITH ranked AS (
                    SELECT install_hash, active_date, last_seen_at, app_version,
                           android_api, mode, locale, timezone, country_code,
                           ip_address, ip_masked, ip_region, location_region,
                           resolved_region, region_source, ip_isp,
                           ROW_NUMBER() OVER (
                               PARTITION BY install_hash
                               ORDER BY active_date DESC, last_seen_at DESC
                           ) AS rn,
                           COUNT(*) OVER (PARTITION BY install_hash) AS active_days
                    FROM installation_days
                    WHERE active_date >= ?
                ),
                dev_calls AS (
                    SELECT install_hash,
                           SUM(call_count) AS call_count,
                           SUM(connected_count) AS connected_count,
                           SUM(not_connected_count) AS not_connected_count,
                           SUM(unknown_count) AS unknown_count,
                           SUM(total_duration_seconds) AS total_duration_seconds
                    FROM daily_call_metrics
                    WHERE metric_date >= ?
                    GROUP BY install_hash
                ),
                dev_locs AS (
                    SELECT install_hash,
                           COUNT(*) AS location_count,
                           MAX(location_date) AS latest_location_date
                    FROM installation_locations
                    GROUP BY install_hash
                )
                SELECT substr(r.install_hash, 1, 10) AS installation,
                       r.install_hash AS device_key,
                       r.last_seen_at, r.app_version, r.android_api, r.mode,
                       r.locale, r.timezone, r.country_code,
                       CASE WHEN r.ip_address != '' THEN r.ip_address ELSE r.ip_masked END AS ip_address,
                       r.ip_masked,
                       CASE WHEN r.ip_region != '' THEN r.ip_region ELSE '未知' END AS ip_region,
                       r.location_region,
                       CASE WHEN r.resolved_region != '' THEN r.resolved_region
                            WHEN r.ip_region != '' THEN r.ip_region
                            ELSE '未知' END AS resolved_region,
                       CASE WHEN r.region_source != '' THEN r.region_source ELSE 'ip' END AS region_source,
                       CASE WHEN r.ip_isp != '' THEN r.ip_isp ELSE '未知' END AS ip_isp,
                       r.active_days,
                       COALESCE(c.call_count, 0) AS call_count,
                       COALESCE(c.connected_count, 0) AS connected_count,
                       COALESCE(c.not_connected_count, 0) AS not_connected_count,
                       COALESCE(c.unknown_count, 0) AS unknown_count,
                       COALESCE(c.total_duration_seconds, 0) AS total_duration_seconds,
                       COALESCE(l.location_count, 0) AS location_count,
                       l.latest_location_date
                FROM ranked r
                LEFT JOIN dev_calls c ON c.install_hash = r.install_hash
                LEFT JOIN dev_locs l ON l.install_hash = r.install_hash
                WHERE r.rn = 1
                ORDER BY r.last_seen_at DESC
                LIMIT 1000
                """,
                (start, start),
            ).fetchall()
        recent: list[dict[str, Any]] = []
        mismatch_count = 0
        for row in recent_rows:
            item = dict(row)
            effective_loc = (
                item["location_region"]
                or (item["resolved_region"] if item["region_source"] == "gps_recent" else "")
            )
            if effective_loc:
                if is_ipv6_text(item["ip_address"]):
                    mismatch = (
                        item["country_code"] not in {"CN", "ZZ"}
                        and not regions_match(item["ip_region"], effective_loc)
                    )
                else:
                    mismatch = not regions_match(item["ip_region"], effective_loc)
            else:
                mismatch = False
            item["location_mismatch"] = mismatch
            if mismatch:
                mismatch_count += 1
            c_conn = int(item["connected_count"] or 0)
            c_not = int(item["not_connected_count"] or 0)
            c_denom = c_conn + c_not
            item["connection_rate"] = round(c_conn / c_denom, 4) if c_denom > 0 else 0.0
            item["has_location"] = int(item["location_count"] or 0) > 0
            recent.append(item)

        latest_version = ""
        latest_version_devices = 0
        if dimensions["versions"]:
            best = max(dimensions["versions"], key=lambda v: _version_sort_key(str(v["label"])))
            latest_version = str(best["label"])
            latest_version_devices = int(best["value"] or 0)

        denominator = calls["connected"] + calls["not_connected"]
        call_count = calls["calls"]
        prev_denom = prev_calls["connected"] + prev_calls["not_connected"]
        active_range = int(summary["active_range"] or 0)
        metrics = {
            "activeToday": int(summary["active_today"] or 0),
            "activeYesterday": int(summary["active_yesterday"] or 0),
            "activeRange": active_range,
            "previousActiveRange": int(summary["previous_active_range"] or 0),
            "observedInstallations": int(all_time["value"] or 0),
            "locatedDevices": int(located_row["value"] or 0),
            "ipCount": int(summary["ip_count"] or 0),
            "callCount": int(call_count or 0),
            "callsToday": int(day_calls["calls_today"] or 0),
            "connectedToday": int(day_calls["connected_today"] or 0),
            "callsYesterday": int(day_calls["calls_yesterday"] or 0),
            "connectedYesterday": int(day_calls["connected_yesterday"] or 0),
            "previousCallCount": int(prev_calls["calls"] or 0),
            "connectedCount": int(calls["connected"] or 0),
            "notConnectedCount": int(calls["not_connected"] or 0),
            "unknownCount": int(calls["unknown"] or 0),
            "connectionRate": calls["connected"] / denominator if denominator else 0,
            "previousConnectionRate": prev_calls["connected"] / prev_denom if prev_denom else 0,
            "totalDurationSeconds": int(calls["duration"] or 0),
            "averageDurationSeconds": calls["duration"] / calls["connected"] if calls["connected"] else 0,
            "latestVersion": latest_version,
            "latestVersionDevices": latest_version_devices,
            "latestVersionRate": (latest_version_devices / active_range) if active_range > 0 else 0,
            "mismatchCount": mismatch_count,
        }
        with self.connection() as db:
            insights = self._build_dashboard_insights(
                db,
                today=today,
                start=start,
                days=days,
                trend_rows=trend_rows,
                recent=recent,
                latest_version=latest_version,
                total_calls=int(call_count or 0),
                total_unknown=int(calls["unknown"] or 0),
                mismatch_count=mismatch_count,
            )
        return {
            "generatedAt": iso_timestamp(),
            "serverDate": today_text,
            "rangeDays": days,
            "retentionDays": self.retention_days,
            "metrics": metrics,
            "trend": [dict(row) for row in trend_rows],
            "dimensions": dimensions,
            "recent": recent,
            "insights": insights,
            "notice": "仅统计当前已启用匿名使用统计的安装；IPv6 归属地支持结合设备定位与同网段自学习修正。",
        }

    def _iso_to_business_dt(self, value: str) -> dt.datetime | None:
        if not value:
            return None
        try:
            parsed = dt.datetime.fromisoformat(value.replace("Z", "+00:00"))
        except ValueError:
            return None
        tz = self.business_timezone or (dt.datetime.now().astimezone().tzinfo or dt.timezone.utc)
        if parsed.tzinfo is None:
            parsed = parsed.replace(tzinfo=dt.timezone.utc)
        return parsed.astimezone(tz)

    def _build_dashboard_insights(
        self,
        db: sqlite3.Connection,
        *,
        today: dt.date,
        start: str,
        days: int,
        trend_rows: list[sqlite3.Row],
        recent: list[dict[str, Any]],
        latest_version: str,
        total_calls: int,
        total_unknown: int,
        mismatch_count: int,
    ) -> dict[str, Any]:
        today_text = today.isoformat()
        cross_city_start = (today - dt.timedelta(days=6)).isoformat()

        # 1. Quality & Risk Diagnostics
        cross_city_rows = db.execute(
            """
            SELECT install_hash, active_date, location_region
            FROM installation_days
            WHERE active_date >= ? AND location_region != ''
            ORDER BY active_date ASC
            """,
            (cross_city_start,),
        ).fetchall()
        cities_by_install: dict[str, list[str]] = {}
        for crow in cross_city_rows:
            city = crow["location_region"].strip()
            if not city:
                continue
            trail = cities_by_install.setdefault(crow["install_hash"], [])
            if not trail or trail[-1] != city:
                trail.append(city)
        cross_city_map = {
            h: trail for h, trail in cities_by_install.items() if len(set(trail)) >= 2
        }

        api_buckets: dict[int, list[int]] = {}
        ver_buckets: dict[str, list[int]] = {}
        outdated_count = 0
        outdated_versions: Counter[str] = Counter()
        anomalies: list[dict[str, Any]] = []

        for item in recent:
            dev_calls = int(item.get("call_count") or 0)
            dev_conn = int(item.get("connected_count") or 0)
            dev_unk = int(item.get("unknown_count") or 0)
            dev_dur = int(item.get("total_duration_seconds") or 0)
            api_ver = int(item.get("android_api") or 0)
            app_ver = str(item.get("app_version") or "")

            if dev_calls > 0:
                ab = api_buckets.setdefault(api_ver, [0, 0, 0])
                ab[0] += dev_calls
                ab[1] += dev_unk
                ab[2] += 1
                vb = ver_buckets.setdefault(app_ver, [0, 0, 0])
                vb[0] += dev_calls
                vb[1] += dev_unk
                vb[2] += 1

            if latest_version and app_ver and app_ver != latest_version:
                outdated_count += 1
                outdated_versions[app_ver] += 1

            tags: list[str] = []
            details: list[str] = []
            if item.get("location_mismatch"):
                tags.append("疑似代理IP")
                details.append(f"IP({item.get('ip_region') or '未知'})与定位({item.get('resolved_region') or '未知'})冲突")
            if dev_calls >= 10 and (dev_unk / dev_calls) >= 0.15:
                tags.append("未知率偏高")
                details.append(f"未知 {dev_unk}/{dev_calls} ({dev_unk * 100 / dev_calls:.1f}%)")
            if dev_conn >= 5 and (dev_dur / dev_conn) < 10:
                tags.append("均通极短")
                details.append(f"接通均长 {dev_dur / dev_conn:.1f}s")
            city_trail = cross_city_map.get(item["device_key"])
            if city_trail:
                tags.append("近7天跨城")
                details.append(" → ".join(city_trail[-3:]))
            if tags:
                anomalies.append(
                    {
                        "installation": item["installation"],
                        "deviceKey": item["device_key"],
                        "appVersion": app_ver,
                        "androidApi": api_ver,
                        "resolvedRegion": item.get("resolved_region") or "未知",
                        "callCount": dev_calls,
                        "tags": tags,
                        "detail": "；".join(details),
                    }
                )

        anomalies.sort(key=lambda a: (-len(a["tags"]), -a["callCount"], a["installation"]))

        def format_unknown_breakdown(buckets: dict[Any, list[int]], prefix: str = "") -> list[dict[str, Any]]:
            items = []
            for key, (c_total, c_unk, c_devs) in buckets.items():
                rate = round(c_unk / c_total, 4) if c_total > 0 else 0.0
                items.append(
                    {
                        "label": f"{prefix}{key}",
                        "calls": c_total,
                        "unknown": c_unk,
                        "devices": c_devs,
                        "unknownRate": rate,
                    }
                )
            items.sort(key=lambda x: (-x["unknownRate"], -x["unknown"], -x["calls"]))
            return items[:6]

        quality = {
            "overallUnknownRate": round(total_unknown / total_calls, 4) if total_calls > 0 else 0.0,
            "unknownCount": total_unknown,
            "callCount": total_calls,
            "proxyCount": mismatch_count,
            "crossCityCount": len(cross_city_map),
            "outdatedCount": outdated_count,
            "outdatedVersions": [
                {"version": v, "count": c} for v, c in outdated_versions.most_common(5)
            ],
            "unknownByApi": format_unknown_breakdown(api_buckets, "Android API "),
            "unknownByVersion": format_unknown_breakdown(ver_buckets, "v"),
            "anomalies": anomalies[:10],
        }

        # 2. Agent Work Rhythm & Weekday Patterns
        loc_ts_rows = db.execute(
            """
            SELECT captured_at
            FROM installation_locations
            WHERE location_date >= ?
            """,
            (start,),
        ).fetchall()
        bucket_defs = [
            ("08:00 前", lambda h: h < 8),
            ("08–09 点", lambda h: h == 8),
            ("09–10 点", lambda h: h == 9),
            ("10–11 点", lambda h: h == 10),
            ("11–12 点", lambda h: h == 11),
            ("12–14 点", lambda h: 12 <= h <= 13),
            ("14:00 后", lambda h: h >= 14),
        ]
        bucket_counts = [0] * len(bucket_defs)
        first_call_minutes: list[int] = []
        for lrow in loc_ts_rows:
            local_dt = self._iso_to_business_dt(lrow["captured_at"])
            if local_dt is None:
                continue
            first_call_minutes.append(local_dt.hour * 60 + local_dt.minute)
            for idx, (_, pred) in enumerate(bucket_defs):
                if pred(local_dt.hour):
                    bucket_counts[idx] += 1
                    break
        median_first_call = ""
        if first_call_minutes:
            first_call_minutes.sort()
            med = first_call_minutes[len(first_call_minutes) // 2]
            median_first_call = f"{med // 60:02d}:{med % 60:02d}"

        weekday_names = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"]
        weekday_stats = [
            {"weekday": i, "label": weekday_names[i], "days": 0, "calls": 0, "connected": 0, "notConnected": 0, "duration": 0}
            for i in range(7)
        ]
        for trow in trend_rows:
            try:
                wd = dt.date.fromisoformat(trow["date"]).weekday()
            except ValueError:
                continue
            ws = weekday_stats[wd]
            ws["days"] += 1
            ws["calls"] += int(trow["calls"] or 0)
            ws["connected"] += int(trow["connected"] or 0)
            ws["notConnected"] += int(trow["not_connected"] or 0)
            ws["duration"] += int(trow["duration"] or 0)

        weekdays_out: list[dict[str, Any]] = []
        for ws in weekday_stats:
            denom = ws["connected"] + ws["notConnected"]
            day_cnt = ws["days"]
            weekdays_out.append(
                {
                    "weekday": ws["weekday"],
                    "label": ws["label"],
                    "dayCount": day_cnt,
                    "totalCalls": ws["calls"],
                    "avgCalls": round(ws["calls"] / day_cnt, 1) if day_cnt > 0 else 0.0,
                    "connected": ws["connected"],
                    "notConnected": ws["notConnected"],
                    "connectionRate": round(ws["connected"] / denom, 4) if denom > 0 else 0.0,
                    "avgDurationSeconds": round(ws["duration"] / ws["connected"], 1) if ws["connected"] > 0 else 0.0,
                }
            )
        peak_calls_wd = max(weekdays_out, key=lambda w: w["avgCalls"], default=None)
        if peak_calls_wd and peak_calls_wd["avgCalls"] <= 0:
            peak_calls_wd = None
        rate_candidates = [w for w in weekdays_out if (w["connected"] + w["notConnected"]) >= 5]
        if not rate_candidates:
            rate_candidates = [w for w in weekdays_out if (w["connected"] + w["notConnected"]) > 0]
        best_rate_wd = max(rate_candidates, key=lambda w: w["connectionRate"], default=None)

        rhythm = {
            "firstCallSamples": len(first_call_minutes),
            "medianFirstCallTime": median_first_call,
            "firstCallBuckets": [
                {"label": label, "count": bucket_counts[idx]}
                for idx, (label, _) in enumerate(bucket_defs)
            ],
            "weekdays": weekdays_out,
            "peakCallsWeekday": peak_calls_wd["label"] if peak_calls_wd else "",
            "bestRateWeekday": best_rate_wd["label"] if best_rate_wd else "",
            "bestRateValue": best_rate_wd["connectionRate"] if best_rate_wd else 0.0,
        }

        # 3. Acquisition, Retention & Dormancy
        install_rows = db.execute(
            "SELECT install_hash, first_seen_at, last_seen_at FROM installations"
        ).fetchall()
        day_activity_rows = db.execute(
            """
            SELECT install_hash, active_date
            FROM installation_days
            """
        ).fetchall()
        active_dates_by_install: dict[str, set[str]] = {}
        for arow in day_activity_rows:
            active_dates_by_install.setdefault(arow["install_hash"], set()).add(arow["active_date"])

        call_totals_rows = db.execute(
            """
            SELECT install_hash,
                   SUM(CASE WHEN metric_date = ? THEN call_count ELSE 0 END) AS calls_today,
                   SUM(call_count) AS calls_total
            FROM daily_call_metrics
            GROUP BY install_hash
            """,
            (today_text,),
        ).fetchall()
        calls_today_by_install: dict[str, int] = {}
        calls_total_by_install: dict[str, int] = {}
        for mrow in call_totals_rows:
            calls_today_by_install[mrow["install_hash"]] = int(mrow["calls_today"] or 0)
            calls_total_by_install[mrow["install_hash"]] = int(mrow["calls_total"] or 0)

        cohort_date_by_install: dict[str, dt.date] = {}
        for irow in install_rows:
            ih = irow["install_hash"]
            first_dt = self._iso_to_business_dt(irow["first_seen_at"])
            first_d = first_dt.date() if first_dt is not None else None
            seen_dates = active_dates_by_install.get(ih)
            if seen_dates:
                try:
                    earliest_seen = dt.date.fromisoformat(min(seen_dates))
                    first_d = earliest_seen if first_d is None else min(first_d, earliest_seen)
                except ValueError:
                    pass
            if first_d is not None:
                cohort_date_by_install[ih] = first_d

        start_date_obj = dt.date.fromisoformat(start)
        day1_cutoff = today - dt.timedelta(days=1)
        day7_cutoff = today - dt.timedelta(days=7)

        new_today = 0
        new_range = 0
        new_with_calls = 0
        day1_eligible = 0
        day1_retained = 0
        day7_eligible = 0
        day7_retained = 0

        for ih, cohort_d in cohort_date_by_install.items():
            if cohort_d == today:
                new_today += 1
            if start_date_obj <= cohort_d <= today:
                new_range += 1
                if calls_total_by_install.get(ih, 0) > 0:
                    new_with_calls += 1
            seen_dates = active_dates_by_install.get(ih, set())
            if start_date_obj <= cohort_d <= day1_cutoff:
                day1_eligible += 1
                next_day_str = (cohort_d + dt.timedelta(days=1)).isoformat()
                if next_day_str in seen_dates:
                    day1_retained += 1
            if start_date_obj <= cohort_d <= day7_cutoff:
                day7_eligible += 1
                window_strs = {
                    (cohort_d + dt.timedelta(days=offset)).isoformat() for offset in range(1, 8)
                }
                if seen_dates & window_strs:
                    day7_retained += 1

        cohort_days = min(days, 14)
        cohort_start = today - dt.timedelta(days=cohort_days - 1)
        daily_cohort: list[dict[str, Any]] = []
        for offset in range(cohort_days):
            d_obj = cohort_start + dt.timedelta(days=offset)
            d_str = d_obj.isoformat()
            d_new = 0
            d_ret = 0
            for ih, seen_set in active_dates_by_install.items():
                if d_str not in seen_set:
                    continue
                c_d = cohort_date_by_install.get(ih)
                if c_d == d_obj:
                    d_new += 1
                else:
                    d_ret += 1
            daily_cohort.append(
                {"date": d_str, "newDevices": d_new, "returningDevices": d_ret}
            )

        recent_by_key = {item["device_key"]: item for item in recent}
        today_zero_calls: list[dict[str, Any]] = []
        dormant_devices: list[dict[str, Any]] = []
        dormant_cutoff_str = (today - dt.timedelta(days=3)).isoformat()

        for ih, seen_set in active_dates_by_install.items():
            if not seen_set:
                continue
            latest_active = max(seen_set)
            rec = recent_by_key.get(ih)
            short_id = ih[:10]
            app_ver = rec["app_version"] if rec else ""
            region = (rec["resolved_region"] if rec else "") or "未知"
            last_seen_ts = rec["last_seen_at"] if rec else ""

            if today_text in seen_set and calls_today_by_install.get(ih, 0) == 0:
                today_zero_calls.append(
                    {
                        "installation": short_id,
                        "deviceKey": ih,
                        "appVersion": app_ver,
                        "resolvedRegion": region,
                        "lastSeenAt": last_seen_ts,
                    }
                )
            elif len(seen_set) >= 2 and latest_active <= dormant_cutoff_str:
                try:
                    dormant_days = (today - dt.date.fromisoformat(latest_active)).days
                except ValueError:
                    dormant_days = 0
                dormant_devices.append(
                    {
                        "installation": short_id,
                        "deviceKey": ih,
                        "appVersion": app_ver,
                        "resolvedRegion": region,
                        "lastActiveDate": latest_active,
                        "dormantDays": dormant_days,
                        "activeDays": len(seen_set),
                        "totalCalls": calls_total_by_install.get(ih, 0),
                    }
                )

        today_zero_calls.sort(key=lambda x: x["lastSeenAt"], reverse=True)
        dormant_devices.sort(key=lambda x: (x["dormantDays"], -x["totalCalls"]))

        retention = {
            "newToday": new_today,
            "newRange": new_range,
            "newWithCalls": new_with_calls,
            "newConversionRate": round(new_with_calls / new_range, 4) if new_range > 0 else 0.0,
            "day1Eligible": day1_eligible,
            "day1Retained": day1_retained,
            "day1Rate": round(day1_retained / day1_eligible, 4) if day1_eligible > 0 else 0.0,
            "day7Eligible": day7_eligible,
            "day7Retained": day7_retained,
            "day7Rate": round(day7_retained / day7_eligible, 4) if day7_eligible > 0 else 0.0,
            "dailyCohort": daily_cohort,
            "todayZeroCallCount": len(today_zero_calls),
            "todayZeroCalls": today_zero_calls[:10],
            "dormantCount": len(dormant_devices),
            "dormantDevices": dormant_devices[:10],
        }

        return {
            "quality": quality,
            "rhythm": rhythm,
            "retention": retention,
        }


class LoginLimiter:
    def __init__(self) -> None:
        self.lock = threading.Lock()
        self.attempts: dict[str, list[float]] = {}

    def allowed(self, client_ip: str) -> bool:
        cutoff = time.time() - 15 * 60
        with self.lock:
            values = [value for value in self.attempts.get(client_ip, []) if value >= cutoff]
            self.attempts[client_ip] = values
            return len(values) < 8

    def failed(self, client_ip: str) -> None:
        with self.lock:
            self.attempts.setdefault(client_ip, []).append(time.time())


class TelemetryHandler(BaseHTTPRequestHandler):
    server_version = "CallTelemetry/1"
    sys_version = ""
    protocol_version = "HTTP/1.1"

    def version_string(self) -> str:
        return self.server_version

    @property
    def app(self) -> "TelemetryServer":
        return self.server  # type: ignore[return-value]

    def log_message(self, fmt: str, *args: Any) -> None:
        print(f"{self.log_date_time_string()} {masked_ip(self.client_ip())} {fmt % args}", flush=True)

    def client_ip(self) -> str:
        raw_header = self.headers.get("X-Client-IP", "")
        candidates = [raw_header] if raw_header else []
        return select_preferred_ip(candidates, fallback=self.client_address[0])

    def send_common_headers(self, content_type: str, length: int, cache_control: str = "no-store") -> None:
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(length))
        if self.close_connection:
            self.send_header("Connection", "close")
        self.send_header("Cache-Control", cache_control)
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("X-Frame-Options", "DENY")
        self.send_header("Referrer-Policy", "no-referrer")
        self.send_header(
            "Content-Security-Policy",
            "default-src 'self'; script-src 'self'; style-src 'self'; connect-src 'self'; "
            "img-src 'self' data: https:; object-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'",
        )

    def respond(self, status: int, body: bytes, content_type: str, cache_control: str = "no-store") -> None:
        self.send_response(status)
        self.send_common_headers(content_type, len(body), cache_control=cache_control)
        self.end_headers()
        if self.command != "HEAD":
            self.wfile.write(body)

    def json_response(self, status: int, value: Any) -> None:
        self.respond(status, json.dumps(value, ensure_ascii=False, separators=(",", ":")).encode(), "application/json; charset=utf-8")

    def session_values(self, session_version: int) -> tuple[str, str]:
        issued = int(time.time())
        nonce = secrets.token_hex(16)
        signed = f"{issued}.{session_version}.{nonce}"
        signature = hmac.new(self.app.config.session_secret, signed.encode(), hashlib.sha256).hexdigest()
        csrf = hmac.new(
            self.app.config.session_secret,
            f"csrf.{session_version}.{nonce}".encode(),
            hashlib.sha256,
        ).hexdigest()
        return f"{signed}.{signature}", csrf

    def session_cookie(self, value: str) -> str:
        secure = "; Secure" if self.app.config.secure_cookie else ""
        return f"call_admin_session={value}; Path=/; Max-Age={SESSION_SECONDS}; HttpOnly{secure}; SameSite=Strict"

    def json_session_response(self, status: int, value: Any, session_version: int) -> None:
        body = json.dumps(value, ensure_ascii=False, separators=(",", ":")).encode()
        session_value, _ = self.session_values(session_version)
        self.send_response(status)
        self.send_common_headers("application/json; charset=utf-8", len(body))
        self.send_header("Set-Cookie", self.session_cookie(session_value))
        self.end_headers()
        if self.command != "HEAD":
            self.wfile.write(body)

    def redirect(self, location: str) -> None:
        self.send_response(HTTPStatus.SEE_OTHER)
        self.send_header("Location", location)
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", "0")
        self.end_headers()

    def session_payload(self) -> tuple[int, str] | None:
        cookie = SimpleCookie(self.headers.get("Cookie"))
        value = cookie.get("call_admin_session")
        if value is None:
            return None
        try:
            issued_text, version_text, nonce, signature = value.value.split(".")
            signed = f"{issued_text}.{version_text}.{nonce}".encode()
            expected = hmac.new(self.app.config.session_secret, signed, hashlib.sha256).hexdigest()
            issued = int(issued_text)
            session_version = int(version_text)
            current_version = self.app.database.admin_auth_state()[1]
            if (
                session_version != current_version
                or not hmac.compare_digest(signature, expected)
                or not 0 <= time.time() - issued <= SESSION_SECONDS
            ):
                return None
            csrf = hmac.new(
                self.app.config.session_secret,
                f"csrf.{session_version}.{nonce}".encode(),
                hashlib.sha256,
            ).hexdigest()
            return issued, csrf
        except (ValueError, AttributeError):
            return None

    def require_session(self) -> tuple[int, str] | None:
        session = self.session_payload()
        if session is None:
            # A rejected write may still have an unread body; close the HTTP/1.1
            # connection so those bytes cannot be parsed as the next request.
            try:
                self.close_connection = int(self.headers.get("Content-Length", "0")) > 0
            except ValueError:
                self.close_connection = True
            self.json_response(HTTPStatus.UNAUTHORIZED, {"message": "请先登录"})
        return session

    def read_body(self) -> bytes:
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError as error:
            raise ValueError("invalid content length") from error
        if not 0 < length <= MAX_BODY_BYTES:
            raise ValueError("request body size is invalid")
        return self.rfile.read(length)

    def do_GET(self) -> None:
        path = urllib.parse.urlsplit(self.path)
        if path.path == "/healthz":
            self.respond(HTTPStatus.OK, b"ok\n", "text/plain; charset=utf-8")
            return
        if path.path == "/api/app/v1/announcement/latest":
            announcement = self.app.database.latest_announcement()
            if announcement is None:
                self.respond(HTTPStatus.NO_CONTENT, b"", "application/json; charset=utf-8")
            else:
                self.json_response(HTTPStatus.OK, announcement)
            return
        if path.path == "/":
            self.redirect("/admin" if self.session_payload() else "/login")
            return
        if path.path == "/login":
            if self.session_payload():
                self.redirect("/admin")
                return
            template = (self.app.config.static_dir / "login.html").read_text(encoding="utf-8")
            error_visible = "" if "error" in urllib.parse.parse_qs(path.query) else " hidden"
            body = self.app.version_asset_urls(template).replace("__ERROR_HIDDEN__", error_visible).encode()
            self.respond(HTTPStatus.OK, body, "text/html; charset=utf-8")
            return
        if path.path == "/admin":
            session = self.session_payload()
            if session is None:
                self.redirect("/login")
                return
            template = (self.app.config.static_dir / "dashboard.html").read_text(encoding="utf-8")
            body = (
                self.app.version_asset_urls(template)
                .replace("__CSRF_TOKEN__", html.escape(session[1], quote=True))
                .replace("__MAP_TILE_URL__", html.escape(self.app.config.map_tile_url, quote=True))
                .replace("__MAP_ATTRIBUTION__", html.escape(self.app.config.map_attribution, quote=True))
                .encode()
            )
            self.respond(HTTPStatus.OK, body, "text/html; charset=utf-8")
            return
        if path.path == "/admin/api/dashboard":
            if self.require_session() is None:
                return
            query = urllib.parse.parse_qs(path.query)
            try:
                days = int(query.get("days", ["30"])[0])
            except ValueError:
                days = 30
            if days not in ALLOWED_RANGE_DAYS:
                self.json_response(HTTPStatus.BAD_REQUEST, {"message": "时间范围无效"})
                return
            self.json_response(HTTPStatus.OK, self.app.database.dashboard(days))
            return
        if path.path == "/admin/api/map":
            if self.require_session() is None:
                return
            query = urllib.parse.parse_qs(path.query)
            try:
                start_date = query.get("start_date", [None])[0]
                end_date = query.get("end_date", [None])[0]
                days_param = query.get("days", [None])[0]
                today = self.app.database.today()
                if start_date is not None or end_date is not None:
                    if not start_date or not end_date:
                        raise ValueError
                    start_val = parse_date(start_date, "start_date")
                    end_val = parse_date(end_date, "end_date")
                    if start_val > end_val:
                        raise ValueError
                    if dt.date.fromisoformat(start_val) < today - dt.timedelta(days=400):
                        raise ValueError
                    if dt.date.fromisoformat(end_val) > today + dt.timedelta(days=2):
                        raise ValueError
                    map_arg: int | str = start_val
                    map_end_arg: str | None = end_val
                elif days_param is not None:
                    days = int(days_param)
                    if days not in ALLOWED_MAP_RANGE_DAYS:
                        raise ValueError
                    map_arg = days
                    map_end_arg = None
                else:
                    map_arg = 30
                    map_end_arg = None

                zoom = int(query.get("zoom", [""])[0])
                bounds_values = [float(value) for value in query.get("bbox", [""])[0].split(",")]
                if len(bounds_values) != 4 or not all(math.isfinite(value) for value in bounds_values):
                    raise ValueError
                west, south, east, north = bounds_values
                if (
                    not 0 <= zoom <= 20
                    or not -180 <= west <= 180
                    or not -180 <= east <= 180
                    or not -85.051129 <= south < north <= 85.051129
                    or west == east
                ):
                    raise ValueError
            except (ValueError, TypeError):
                self.json_response(HTTPStatus.BAD_REQUEST, {"message": "地图范围无效"})
                return
            self.json_response(
                HTTPStatus.OK,
                self.app.database.map_data(map_arg, zoom, (west, south, east, north), map_end_arg),
            )
            return
        if path.path == "/admin/api/device/search":
            if self.require_session() is None:
                return
            query = urllib.parse.parse_qs(path.query)
            raw_q = query.get("q", [""])[0].strip().lower()
            if not DEVICE_SEARCH_PATTERN.fullmatch(raw_q):
                self.json_response(
                    HTTPStatus.BAD_REQUEST,
                    {"message": "请输入 4 至 64 位十六进制安装标识编码"},
                )
                return
            try:
                limit = int(query.get("limit", ["10"])[0])
                if not 1 <= limit <= 20:
                    raise ValueError
            except ValueError:
                self.json_response(HTTPStatus.BAD_REQUEST, {"message": "查询条数参数无效"})
                return
            self.json_response(HTTPStatus.OK, self.app.database.search_devices(raw_q, limit))
            return
        if path.path == "/admin/api/device/track":
            if self.require_session() is None:
                return
            query = urllib.parse.parse_qs(path.query)
            try:
                installation = query.get("installation", [""])[0].strip().lower()
                if not TRACK_INSTALLATION_PATTERN.fullmatch(installation):
                    raise ValueError
                start_date = query.get("start_date", [None])[0]
                end_date = query.get("end_date", [None])[0]
                days_param = query.get("days", [None])[0]
                today = self.app.database.today()
                if start_date is not None or end_date is not None:
                    if not start_date or not end_date:
                        raise ValueError
                    start_val = parse_date(start_date, "start_date")
                    end_val = parse_date(end_date, "end_date")
                    if start_val > end_val:
                        raise ValueError
                    if dt.date.fromisoformat(start_val) < today - dt.timedelta(days=400):
                        raise ValueError
                    if dt.date.fromisoformat(end_val) > today + dt.timedelta(days=2):
                        raise ValueError
                elif days_param is not None:
                    days = int(days_param)
                    if days not in ALLOWED_MAP_RANGE_DAYS:
                        raise ValueError
                    start_val = (today - dt.timedelta(days=days - 1)).isoformat()
                    end_val = today.isoformat()
                else:
                    start_val = (today - dt.timedelta(days=29)).isoformat()
                    end_val = today.isoformat()
            except (ValueError, TypeError):
                self.json_response(HTTPStatus.BAD_REQUEST, {"message": "轨迹查询参数无效"})
                return
            self.json_response(
                HTTPStatus.OK,
                self.app.database.device_track(installation, start_val, end_val),
            )
            return
        if path.path == "/admin/api/announcements":
            if self.require_session() is None:
                return
            self.json_response(HTTPStatus.OK, {"items": self.app.database.announcements()})
            return
        if path.path.startswith("/assets/"):
            name = path.path.removeprefix("/assets/")
            if name not in {"app.css", "dashboard.js", "qrcode.js", "leaflet.css", "leaflet.js"}:
                self.respond(HTTPStatus.NOT_FOUND, b"not found\n", "text/plain; charset=utf-8")
                return
            query = urllib.parse.parse_qs(path.query)
            version_param = query.get("v", [""])[0]
            self.serve_static(name, version_param)
            return
        self.respond(HTTPStatus.NOT_FOUND, b"not found\n", "text/plain; charset=utf-8")

    def do_HEAD(self) -> None:
        self.do_GET()

    def serve_static(self, name: str, version_param: str = "") -> None:
        path = self.app.config.static_dir / name
        try:
            body = path.read_bytes()
        except FileNotFoundError:
            self.respond(HTTPStatus.NOT_FOUND, b"not found\n", "text/plain; charset=utf-8")
            return
        content_type = {
            ".html": "text/html; charset=utf-8",
            ".css": "text/css; charset=utf-8",
            ".js": "text/javascript; charset=utf-8",
        }.get(path.suffix, "application/octet-stream")
        expected_version = self.app.asset_version(name)
        cache_control = (
            "public, max-age=31536000, immutable"
            if version_param and expected_version and version_param == expected_version
            else "no-store"
        )
        self.respond(HTTPStatus.OK, body, content_type, cache_control=cache_control)

    def do_POST(self) -> None:
        path = urllib.parse.urlsplit(self.path).path
        if path == "/api/telemetry/v1/daily":
            self.handle_telemetry()
            return
        if path == "/login":
            self.handle_login()
            return
        if path == "/admin/api/password":
            self.handle_change_password()
            return
        if path == "/admin/api/announcements":
            self.handle_publish_announcement()
            return
        if path == "/logout":
            session = self.session_payload()
            try:
                values = urllib.parse.parse_qs(self.read_body().decode())
            except (ValueError, UnicodeDecodeError):
                self.respond(HTTPStatus.BAD_REQUEST, b"bad request\n", "text/plain; charset=utf-8")
                return
            if session is None or not hmac.compare_digest(values.get("csrf", [""])[0], session[1]):
                self.respond(HTTPStatus.FORBIDDEN, b"forbidden\n", "text/plain; charset=utf-8")
                return
            self.send_response(HTTPStatus.SEE_OTHER)
            self.send_header("Location", "/login")
            secure = "; Secure" if self.app.config.secure_cookie else ""
            self.send_header("Set-Cookie", f"call_admin_session=; Path=/; Max-Age=0; HttpOnly{secure}; SameSite=Strict")
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        self.respond(HTTPStatus.NOT_FOUND, b"not found\n", "text/plain; charset=utf-8")

    def do_PUT(self) -> None:
        match = ANNOUNCEMENT_ADMIN_PATH_PATTERN.fullmatch(urllib.parse.urlsplit(self.path).path)
        if match is None:
            self.respond(HTTPStatus.NOT_FOUND, b"not found\n", "text/plain; charset=utf-8")
            return
        self.handle_update_announcement(int(match.group(1)))

    def do_DELETE(self) -> None:
        match = ANNOUNCEMENT_ADMIN_PATH_PATTERN.fullmatch(urllib.parse.urlsplit(self.path).path)
        if match is None:
            self.respond(HTTPStatus.NOT_FOUND, b"not found\n", "text/plain; charset=utf-8")
            return
        self.handle_delete_announcement(int(match.group(1)))

    def handle_telemetry(self) -> None:
        if self.headers.get_content_type() != "application/json":
            self.json_response(HTTPStatus.UNSUPPORTED_MEDIA_TYPE, {"message": "Content-Type must be application/json"})
            return
        try:
            payload = validate_payload(json.loads(self.read_body()), today=self.app.database.today())
            country = self.headers.get("X-Country-Code", "ZZ").upper().strip()
            self.app.database.ingest(payload, self.client_ip(), country)
        except (ValueError, json.JSONDecodeError) as error:
            self.log_message("Rejected telemetry payload: %s", error)
            self.json_response(HTTPStatus.BAD_REQUEST, {"message": str(error)})
            return
        self.json_response(HTTPStatus.ACCEPTED, {"accepted": True})

    def handle_login(self) -> None:
        client_ip = self.client_ip()
        if not self.app.login_limiter.allowed(client_ip):
            self.respond(HTTPStatus.TOO_MANY_REQUESTS, "请稍后重试".encode(), "text/plain; charset=utf-8")
            return
        try:
            values = urllib.parse.parse_qs(self.read_body().decode())
        except (ValueError, UnicodeDecodeError):
            self.redirect("/login?error=1")
            return
        username = values.get("username", [""])[0]
        password = values.get("password", [""])[0]
        password_hash, session_version = self.app.database.admin_auth_state()
        valid = hmac.compare_digest(username, self.app.config.admin_username) and verify_password(
            password, password_hash
        )
        if not valid:
            self.app.login_limiter.failed(client_ip)
            time.sleep(0.4)
            self.redirect("/login?error=1")
            return
        session_value, _ = self.session_values(session_version)
        self.send_response(HTTPStatus.SEE_OTHER)
        self.send_header("Location", "/admin")
        self.send_header("Set-Cookie", self.session_cookie(session_value))
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", "0")
        self.end_headers()

    def handle_change_password(self) -> None:
        session = self.session_payload()
        if session is None:
            self.json_response(HTTPStatus.UNAUTHORIZED, {"message": "请先登录"})
            return
        client_ip = self.client_ip()
        if not self.app.login_limiter.allowed(client_ip):
            self.json_response(HTTPStatus.TOO_MANY_REQUESTS, {"message": "请稍后重试"})
            return
        try:
            values = urllib.parse.parse_qs(self.read_body().decode())
        except (ValueError, UnicodeDecodeError):
            self.json_response(HTTPStatus.BAD_REQUEST, {"message": "请求格式无效"})
            return
        if not hmac.compare_digest(values.get("csrf", [""])[0], session[1]):
            self.json_response(HTTPStatus.FORBIDDEN, {"message": "页面已过期，请刷新后重试"})
            return
        current_password = values.get("currentPassword", [""])[0]
        new_password = values.get("newPassword", [""])[0]
        if len(current_password) > 1024:
            self.json_response(HTTPStatus.BAD_REQUEST, {"message": "当前密码无效"})
            return
        if current_password == new_password:
            self.json_response(HTTPStatus.BAD_REQUEST, {"message": "新密码不能与当前密码相同"})
            return
        try:
            session_version = self.app.database.change_admin_password(current_password, new_password)
        except ValueError:
            self.json_response(HTTPStatus.BAD_REQUEST, {"message": "新密码必须为 12 至 128 个字符"})
            return
        if session_version is None:
            self.app.login_limiter.failed(client_ip)
            time.sleep(0.4)
            self.json_response(HTTPStatus.FORBIDDEN, {"message": "当前密码不正确"})
            return
        self.json_session_response(HTTPStatus.OK, {"changed": True}, session_version)

    def read_authorized_admin_form(self) -> dict[str, list[str]] | None:
        session = self.require_session()
        if session is None:
            return None
        if self.headers.get_content_type() != "application/x-www-form-urlencoded":
            self.json_response(HTTPStatus.UNSUPPORTED_MEDIA_TYPE, {"message": "请求格式无效"})
            return None
        try:
            values = urllib.parse.parse_qs(self.read_body().decode(), keep_blank_values=True)
        except (ValueError, UnicodeDecodeError):
            self.json_response(HTTPStatus.BAD_REQUEST, {"message": "请求格式无效"})
            return None
        if not hmac.compare_digest(values.get("csrf", [""])[0], session[1]):
            self.json_response(HTTPStatus.FORBIDDEN, {"message": "页面已过期，请刷新后重试"})
            return None
        return values

    def handle_publish_announcement(self) -> None:
        values = self.read_authorized_admin_form()
        if values is None:
            return
        try:
            announcement = self.app.database.publish_announcement(
                values.get("title", [""])[0],
                values.get("content", [""])[0],
            )
        except ValueError as error:
            self.json_response(HTTPStatus.BAD_REQUEST, {"message": str(error)})
            return
        self.json_response(HTTPStatus.CREATED, announcement)

    def handle_update_announcement(self, announcement_id: int) -> None:
        values = self.read_authorized_admin_form()
        if values is None:
            return
        try:
            announcement = self.app.database.update_announcement(
                announcement_id,
                values.get("title", [""])[0],
                values.get("content", [""])[0],
            )
        except ValueError as error:
            self.json_response(HTTPStatus.BAD_REQUEST, {"message": str(error)})
            return
        if announcement is None:
            self.json_response(HTTPStatus.NOT_FOUND, {"message": "公告不存在"})
            return
        self.json_response(HTTPStatus.OK, announcement)

    def handle_delete_announcement(self, announcement_id: int) -> None:
        values = self.read_authorized_admin_form()
        if values is None:
            return
        if not self.app.database.delete_announcement(announcement_id):
            self.json_response(HTTPStatus.NOT_FOUND, {"message": "公告不存在"})
            return
        self.json_response(HTTPStatus.OK, {"deleted": True, "id": announcement_id})


class TelemetryServer(ThreadingHTTPServer):
    daemon_threads = True

    def __init__(self, config: Config) -> None:
        self.config = config
        self.ip_geo = IpGeoResolver(config.ip2region_v4_path, config.ip2region_v6_path)
        self.city_geo = CityGeoResolver(config.china_cities_path)
        try:
            self.database = TelemetryDatabase(
                config.database_path,
                config.identifier_secret,
                config.retention_days,
                config.admin_password_hash,
                ip_geo=self.ip_geo,
                city_geo=self.city_geo,
                business_timezone=config.business_timezone,
            )
            self.login_limiter = LoginLimiter()
            self._asset_versions = self._compute_asset_versions()
            super().__init__((config.bind_host, config.bind_port), TelemetryHandler)
        except Exception:
            self.ip_geo.close()
            raise

    def _compute_asset_versions(self) -> dict[str, str]:
        versions: dict[str, str] = {}
        for name in ("app.css", "dashboard.js", "qrcode.js", "leaflet.css", "leaflet.js"):
            asset_path = self.config.static_dir / name
            if asset_path.is_file():
                versions[name] = hashlib.sha256(asset_path.read_bytes()).hexdigest()[:8]
        return versions

    def asset_version(self, name: str) -> str:
        return self._asset_versions.get(name, "")

    def version_asset_urls(self, html_text: str) -> str:
        updated = html_text
        for name, digest in self._asset_versions.items():
            updated = updated.replace(f'"/assets/{name}"', f'"/assets/{name}?v={digest}"')
        return updated

    def server_close(self) -> None:
        try:
            super().server_close()
        finally:
            self.ip_geo.close()


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--hash-password", metavar="PASSWORD")
    args = parser.parse_args()
    if args.hash_password is not None:
        print(encode_password(args.hash_password))
        return
    config = Config.from_environment()
    server = TelemetryServer(config)
    print(f"Telemetry service listening on {config.bind_host}:{config.bind_port}", flush=True)
    try:
        server.serve_forever(poll_interval=0.5)
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
