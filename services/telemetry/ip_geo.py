"""Offline IPv4/IPv6 geolocation and ISP lookup using ip2region .xdb files."""

from __future__ import annotations

import ipaddress
import os
import struct
import sys
import threading
from functools import lru_cache
from pathlib import Path
from typing import Union

XDB_HEADER_LENGTH = 256
XDB_VECTOR_INDEX_LENGTH = 256 * 256 * 8  # 524_288 bytes
IPV4_INDEX_SIZE = 14
IPV6_INDEX_SIZE = 38

_MUNICIPALITIES = frozenset({"北京", "北京市", "上海", "上海市", "天津", "天津市", "重庆", "重庆市"})

_PRIVATE_V4_NETWORKS = (
    ipaddress.IPv4Network("10.0.0.0/8"),
    ipaddress.IPv4Network("127.0.0.0/8"),
    ipaddress.IPv4Network("169.254.0.0/16"),
    ipaddress.IPv4Network("172.16.0.0/12"),
    ipaddress.IPv4Network("192.168.0.0/16"),
)

_PRIVATE_V6_NETWORKS = (
    ipaddress.IPv6Network("::1/128"),
    ipaddress.IPv6Network("fc00::/7"),
    ipaddress.IPv6Network("fe80::/10"),
)

IpAddress = Union[ipaddress.IPv4Address, ipaddress.IPv6Address]


def _is_private_or_loopback(ip_obj: IpAddress) -> bool:
    if isinstance(ip_obj, ipaddress.IPv4Address):
        return any(ip_obj in network for network in _PRIVATE_V4_NETWORKS)
    return any(ip_obj in network for network in _PRIVATE_V6_NETWORKS)


def expand_ip_for_lookup(value: str) -> IpAddress | None:
    """Parse a full IP or historical masked IP prefix into an IP address for lookup."""
    text = value.strip()
    if not text or text.lower() == "unknown":
        return None
    if text.endswith(".*"):
        text = text[:-2] + ".1"
    elif "/" in text:
        try:
            network = ipaddress.ip_network(text, strict=False)
        except ValueError:
            return None
        addr = network.network_address
        if network.num_addresses > 1:
            addr = addr + 1
        if isinstance(addr, ipaddress.IPv6Address) and addr.ipv4_mapped is not None:
            return addr.ipv4_mapped
        return addr

    try:
        addr = ipaddress.ip_address(text)
    except ValueError:
        return None
    if isinstance(addr, ipaddress.IPv6Address) and addr.ipv4_mapped is not None:
        return addr.ipv4_mapped
    return addr


def parse_ip2region_text(raw: str) -> tuple[str, str]:
    """Parse an ip2region result string into (ip_region, ip_isp)."""
    text = raw.strip()
    if not text:
        return ("未知", "未知")

    parts = [part.strip() for part in text.split("|")]
    is_v2_legacy = (
        len(parts) >= 5
        and parts[1] == "0"
        and parts[4] not in ("", "0")
        and not (len(parts[4]) == 2 and parts[4].isalpha() and parts[4].isupper())
    )
    if is_v2_legacy:
        country, province, city, isp = parts[0], parts[2], parts[3], parts[4]
    else:
        country = parts[0] if len(parts) > 0 else ""
        province = parts[1] if len(parts) > 1 else ""
        city = parts[2] if len(parts) > 2 else ""
        isp = parts[3] if len(parts) > 3 else ""

    country = "" if country in ("", "0") else country
    province = "" if province in ("", "0") else province
    city = "" if city in ("", "0") else city
    isp = "" if isp in ("", "0") else isp

    if "Reserved" in (country, province, city) or isp == "内网IP":
        return ("内网/保留", "内网" if isp == "内网IP" else "未知")

    if country == "中国":
        region_parts: list[str] = []
        if province and city:
            if province == city:
                region_parts.append(province)
            elif province in _MUNICIPALITIES and province.rstrip("省市") == city.rstrip("市"):
                region_parts.append(city if city.endswith("市") else province)
            else:
                region_parts.extend([province, city])
        elif province:
            region_parts.append(province)
        elif city:
            region_parts.append(city)
        region = " ".join(region_parts) if region_parts else "中国"
    else:
        deduped: list[str] = []
        for item in (country, province, city):
            if item and item not in deduped:
                deduped.append(item)
        region = " ".join(deduped) if deduped else "未知"

    if not isp or isp == "Reserved":
        isp_text = "未知"
    elif isp == "内网IP":
        isp_text = "内网"
    else:
        isp_text = isp[:64]

    return (region[:128], isp_text)


class XdbSearcher:
    """Thread-safe read-only ip2region .xdb searcher backed by vector-index cache."""

    def __init__(self, path: Path, expected_ip_version: int) -> None:
        if expected_ip_version not in (4, 6):
            raise ValueError("expected_ip_version must be 4 or 6")
        self.path = path
        self.expected_ip_version = expected_ip_version
        self._lock = threading.Lock()
        self._fd: int | None = os.open(path, os.O_RDONLY)
        try:
            header = self._read_exact(0, XDB_HEADER_LENGTH)
            if len(header) != XDB_HEADER_LENGTH:
                raise ValueError(f"invalid xdb header length in {path}")
            version, _index_policy, _created_at, _s_ptr, _e_ptr, ip_version_field, _ptr_bytes = (
                struct.unpack_from("<HHIIIHH", header, 0)
            )
            if version not in (2, 3):
                raise ValueError(f"unsupported xdb structure version {version} in {path}")
            actual_ip_version = 4 if version == 2 else ip_version_field
            if actual_ip_version != expected_ip_version:
                raise ValueError(
                    f"xdb IP version mismatch in {path}: expected {expected_ip_version}, got {actual_ip_version}"
                )
            vector_index = self._read_exact(XDB_HEADER_LENGTH, XDB_VECTOR_INDEX_LENGTH)
            if len(vector_index) != XDB_VECTOR_INDEX_LENGTH:
                raise ValueError(f"truncated vector index in {path}")
            self._vector_index = vector_index
        except Exception:
            self.close()
            raise

    def _read_exact(self, offset: int, length: int) -> bytes:
        if self._fd is None:
            raise ValueError("xdb searcher is closed")
        if length <= 0:
            return b""
        if hasattr(os, "pread"):
            chunks: list[bytes] = []
            remaining = length
            cursor = offset
            while remaining > 0:
                chunk = os.pread(self._fd, remaining, cursor)
                if not chunk:
                    break
                chunks.append(chunk)
                remaining -= len(chunk)
                cursor += len(chunk)
            return b"".join(chunks)

        with self._lock:
            os.lseek(self._fd, offset, os.SEEK_SET)
            chunks = []
            remaining = length
            while remaining > 0:
                chunk = os.read(self._fd, remaining)
                if not chunk:
                    break
                chunks.append(chunk)
                remaining -= len(chunk)
            return b"".join(chunks)

    def search(self, ip_obj: IpAddress) -> str:
        ip_bytes = ip_obj.packed
        expected_bytes = 4 if self.expected_ip_version == 4 else 16
        if len(ip_bytes) != expected_bytes:
            raise ValueError(f"IP address {ip_obj} does not match IPv{self.expected_ip_version}")

        idx = (ip_bytes[0] * 256 + ip_bytes[1]) * 8
        s_ptr, e_ptr = struct.unpack_from("<II", self._vector_index, idx)
        if s_ptr == 0 or e_ptr == 0 or e_ptr < s_ptr:
            return ""

        if self.expected_ip_version == 4:
            index_size = IPV4_INDEX_SIZE
            ip_int = int.from_bytes(ip_bytes, "big")
            low = 0
            high = (e_ptr - s_ptr) // index_size
            data_len = 0
            data_ptr = 0
            while low <= high:
                mid = (low + high) >> 1
                ptr = s_ptr + mid * index_size
                buff = self._read_exact(ptr, index_size)
                if len(buff) != index_size:
                    return ""
                start_ip, end_ip, entry_len, entry_ptr = struct.unpack_from("<IIHI", buff, 0)
                if ip_int < start_ip:
                    high = mid - 1
                elif ip_int > end_ip:
                    low = mid + 1
                else:
                    data_len = entry_len
                    data_ptr = entry_ptr
                    break
        else:
            index_size = IPV6_INDEX_SIZE
            low = 0
            high = (e_ptr - s_ptr) // index_size
            data_len = 0
            data_ptr = 0
            while low <= high:
                mid = (low + high) >> 1
                ptr = s_ptr + mid * index_size
                buff = self._read_exact(ptr, index_size)
                if len(buff) != index_size:
                    return ""
                start_bytes = buff[0:16]
                end_bytes = buff[16:32]
                if ip_bytes < start_bytes:
                    high = mid - 1
                elif ip_bytes > end_bytes:
                    low = mid + 1
                else:
                    data_len, data_ptr = struct.unpack_from("<HI", buff, 32)
                    break

        if data_len <= 0:
            return ""
        raw_region = self._read_exact(data_ptr, data_len)
        return raw_region.decode("utf-8", errors="replace")

    def close(self) -> None:
        fd = self._fd
        self._fd = None
        if fd is not None:
            try:
                os.close(fd)
            except OSError:
                pass

    def __enter__(self) -> "XdbSearcher":
        return self

    def __exit__(self, exc_type: object, exc: object, tb: object) -> None:
        self.close()


class IpGeoResolver:
    """Unified IPv4/IPv6 offline region and ISP resolver with graceful fallback."""

    def __init__(self, v4_path: Path | None = None, v6_path: Path | None = None) -> None:
        self._v4 = self._open_searcher(v4_path, 4)
        self._v6 = self._open_searcher(v6_path, 6)

        @lru_cache(maxsize=4096)
        def _cached_lookup(ip_text: str) -> tuple[str, str]:
            return self._lookup_uncached(ip_text)

        self._cached_lookup = _cached_lookup

    @staticmethod
    def _open_searcher(path: Path | None, expected_version: int) -> XdbSearcher | None:
        if path is None:
            return None
        if not path.is_file():
            print(f"Warning: ip2region v{expected_version} database not found at {path}", file=sys.stderr, flush=True)
            return None
        try:
            return XdbSearcher(path, expected_version)
        except Exception as error:
            print(
                f"Warning: failed to load ip2region v{expected_version} database at {path}: {error}",
                file=sys.stderr,
                flush=True,
            )
            return None

    @property
    def available(self) -> bool:
        return self._v4 is not None or self._v6 is not None

    def _lookup_uncached(self, ip_text: str) -> tuple[str, str]:
        ip_obj = expand_ip_for_lookup(ip_text)
        if ip_obj is None:
            return ("未知", "未知")
        if _is_private_or_loopback(ip_obj):
            return ("内网/保留", "内网")
        searcher = self._v4 if isinstance(ip_obj, ipaddress.IPv4Address) else self._v6
        if searcher is None:
            return ("未知", "未知")
        try:
            raw = searcher.search(ip_obj)
        except Exception:
            return ("未知", "未知")
        return parse_ip2region_text(raw)

    def lookup(self, ip_text: str) -> tuple[str, str]:
        return self._cached_lookup(ip_text.strip())

    def close(self) -> None:
        if self._v4 is not None:
            self._v4.close()
            self._v4 = None
        if self._v6 is not None:
            self._v6.close()
            self._v6 = None
