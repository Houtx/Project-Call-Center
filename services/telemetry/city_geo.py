"""Offline China prefecture-level reverse geocoding from simplified GeoJSON boundaries."""

from __future__ import annotations

import array
import json
import math
import sys
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path

PROVINCE_BY_CODE: dict[str, str] = {
    "11": "北京市",
    "12": "天津市",
    "13": "河北省",
    "14": "山西省",
    "15": "内蒙古",
    "21": "辽宁省",
    "22": "吉林省",
    "23": "黑龙江省",
    "31": "上海市",
    "32": "江苏省",
    "33": "浙江省",
    "34": "安徽省",
    "35": "福建省",
    "36": "江西省",
    "37": "山东省",
    "41": "河南省",
    "42": "湖北省",
    "43": "湖南省",
    "44": "广东省",
    "45": "广西",
    "46": "海南省",
    "50": "重庆市",
    "51": "四川省",
    "52": "贵州省",
    "53": "云南省",
    "54": "西藏",
    "61": "陕西省",
    "62": "甘肃省",
    "63": "青海省",
    "64": "宁夏",
    "65": "新疆",
    "71": "台湾",
    "81": "香港",
    "82": "澳门",
}

_DIRECT_ADMIN_CODES = frozenset({"11", "12", "31", "50", "81", "82"})
_COASTAL_TOLERANCE_DEG = 0.05


def format_china_city_region(code: str, city_name: str) -> str:
    """Format administrative code + city name to align with ip2region naming."""
    prefix2 = code.strip()[:2]
    province = PROVINCE_BY_CODE.get(prefix2, "")
    city = city_name.strip()
    if prefix2 in _DIRECT_ADMIN_CODES and province:
        return province
    if prefix2 == "71":
        if city and city not in ("台湾", "台湾省"):
            return f"台湾 {city}"
        return "台湾"
    if province:
        if city and city != province:
            return f"{province} {city}"
        return province
    return city


@dataclass(frozen=True)
class CityPolygon:
    min_lon: float
    min_lat: float
    max_lon: float
    max_lat: float
    exterior: array.array
    holes: tuple[array.array, ...]


@dataclass(frozen=True)
class CityFeature:
    region_label: str
    min_lon: float
    min_lat: float
    max_lon: float
    max_lat: float
    polygons: tuple[CityPolygon, ...]


def _ring_to_array(ring: list[list[float]]) -> tuple[array.array, float, float, float, float] | None:
    if len(ring) < 3:
        return None
    flat = array.array("f")
    min_lon = math.inf
    min_lat = math.inf
    max_lon = -math.inf
    max_lat = -math.inf
    for point in ring:
        if not isinstance(point, (list, tuple)) or len(point) < 2:
            continue
        lon = float(point[0])
        lat = float(point[1])
        if not (math.isfinite(lon) and math.isfinite(lat)):
            continue
        flat.append(lon)
        flat.append(lat)
        if lon < min_lon:
            min_lon = lon
        if lon > max_lon:
            max_lon = lon
        if lat < min_lat:
            min_lat = lat
        if lat > max_lat:
            max_lat = lat
    if len(flat) < 6:
        return None
    return flat, min_lon, min_lat, max_lon, max_lat


def _point_in_ring(lon: float, lat: float, ring: array.array) -> bool:
    count = len(ring)
    if count < 6:
        return False
    inside = False
    jx = ring[count - 2]
    jy = ring[count - 1]
    for i in range(0, count, 2):
        ix = ring[i]
        iy = ring[i + 1]
        if (iy > lat) != (jy > lat):
            intersect_x = (jx - ix) * (lat - iy) / (jy - iy) + ix
            if lon < intersect_x:
                inside = not inside
        jx = ix
        jy = iy
    return inside


def _polygon_contains(polygon: CityPolygon, lon: float, lat: float) -> bool:
    if not (polygon.min_lon <= lon <= polygon.max_lon and polygon.min_lat <= lat <= polygon.max_lat):
        return False
    if not _point_in_ring(lon, lat, polygon.exterior):
        return False
    for hole in polygon.holes:
        if _point_in_ring(lon, lat, hole):
            return False
    return True


def _min_segment_distance_sq(polygon: CityPolygon, lon: float, lat: float) -> float:
    ring = polygon.exterior
    count = len(ring)
    if count < 2:
        return math.inf
    best = math.inf
    ax = ring[count - 2]
    ay = ring[count - 1]
    for i in range(0, count, 2):
        bx = ring[i]
        by = ring[i + 1]
        dx = bx - ax
        dy = by - ay
        len_sq = dx * dx + dy * dy
        if len_sq == 0.0:
            px, py = ax, ay
        else:
            t = ((lon - ax) * dx + (lat - ay) * dy) / len_sq
            if t < 0.0:
                t = 0.0
            elif t > 1.0:
                t = 1.0
            px = ax + t * dx
            py = ay + t * dy
        ex = lon - px
        ey = lat - py
        d2 = ex * ex + ey * ey
        if d2 < best:
            best = d2
        ax, ay = bx, by
    return best


class CityGeoResolver:
    """Offline prefecture-level city lookup for WGS-84 coordinates."""

    def __init__(self, geojson_path: Path | None = None) -> None:
        self._features: tuple[CityFeature, ...] = self._load(geojson_path)

        @lru_cache(maxsize=4096)
        def _cached_lookup(rounded_lat: float, rounded_lon: float) -> str:
            return self._lookup_uncached(rounded_lat, rounded_lon)

        self._cached_lookup = _cached_lookup

    @staticmethod
    def _load(geojson_path: Path | None) -> tuple[CityFeature, ...]:
        if geojson_path is None:
            return ()
        if not geojson_path.is_file():
            print(
                f"Warning: China prefecture GeoJSON not found at {geojson_path}",
                file=sys.stderr,
                flush=True,
            )
            return ()
        try:
            raw = json.loads(geojson_path.read_text(encoding="utf-8"))
        except Exception as error:
            print(
                f"Warning: failed to load China prefecture GeoJSON at {geojson_path}: {error}",
                file=sys.stderr,
                flush=True,
            )
            return ()
        raw_features = raw.get("features") if isinstance(raw, dict) else None
        if not isinstance(raw_features, list):
            print(
                f"Warning: invalid GeoJSON FeatureCollection in {geojson_path}",
                file=sys.stderr,
                flush=True,
            )
            return ()

        features: list[CityFeature] = []
        for item in raw_features:
            if not isinstance(item, dict):
                continue
            props = item.get("properties")
            geom = item.get("geometry")
            if not isinstance(props, dict) or not isinstance(geom, dict):
                continue
            code = str(props.get("区划码") or props.get("id") or "").strip()
            city_name = str(props.get("地名") or props.get("name") or "").strip()
            region_label = format_china_city_region(code, city_name)
            if not region_label:
                continue
            gtype = geom.get("type")
            coords = geom.get("coordinates")
            if gtype == "Polygon" and isinstance(coords, list):
                raw_polys = [coords]
            elif gtype == "MultiPolygon" and isinstance(coords, list):
                raw_polys = coords
            else:
                continue

            city_polys: list[CityPolygon] = []
            feat_min_lon = math.inf
            feat_min_lat = math.inf
            feat_max_lon = -math.inf
            feat_max_lat = -math.inf
            for raw_poly in raw_polys:
                if not isinstance(raw_poly, list) or not raw_poly:
                    continue
                ext_info = _ring_to_array(raw_poly[0])
                if ext_info is None:
                    continue
                ext_arr, min_lon, min_lat, max_lon, max_lat = ext_info
                holes: list[array.array] = []
                for hole_ring in raw_poly[1:]:
                    hole_info = _ring_to_array(hole_ring)
                    if hole_info is not None:
                        holes.append(hole_info[0])
                city_polys.append(
                    CityPolygon(
                        min_lon=min_lon,
                        min_lat=min_lat,
                        max_lon=max_lon,
                        max_lat=max_lat,
                        exterior=ext_arr,
                        holes=tuple(holes),
                    )
                )
                if min_lon < feat_min_lon:
                    feat_min_lon = min_lon
                if min_lat < feat_min_lat:
                    feat_min_lat = min_lat
                if max_lon > feat_max_lon:
                    feat_max_lon = max_lon
                if max_lat > feat_max_lat:
                    feat_max_lat = max_lat

            if city_polys:
                features.append(
                    CityFeature(
                        region_label=region_label,
                        min_lon=feat_min_lon,
                        min_lat=feat_min_lat,
                        max_lon=feat_max_lon,
                        max_lat=feat_max_lat,
                        polygons=tuple(city_polys),
                    )
                )
        return tuple(features)

    @property
    def available(self) -> bool:
        return bool(self._features)

    def _lookup_uncached(self, latitude: float, longitude: float) -> str:
        if not self._features:
            return ""
        if not (math.isfinite(latitude) and math.isfinite(longitude)):
            return ""

        for feature in self._features:
            if not (
                feature.min_lon <= longitude <= feature.max_lon
                and feature.min_lat <= latitude <= feature.max_lat
            ):
                continue
            for polygon in feature.polygons:
                if _polygon_contains(polygon, longitude, latitude):
                    return feature.region_label

        if not (72.0 <= longitude <= 136.0 and 18.0 <= latitude <= 54.0):
            return ""

        tol = _COASTAL_TOLERANCE_DEG
        max_d2 = tol * tol
        best_label = ""
        best_d2 = max_d2
        for feature in self._features:
            if not (
                feature.min_lon - tol <= longitude <= feature.max_lon + tol
                and feature.min_lat - tol <= latitude <= feature.max_lat + tol
            ):
                continue
            for polygon in feature.polygons:
                if not (
                    polygon.min_lon - tol <= longitude <= polygon.max_lon + tol
                    and polygon.min_lat - tol <= latitude <= polygon.max_lat + tol
                ):
                    continue
                d2 = _min_segment_distance_sq(polygon, longitude, latitude)
                if d2 <= best_d2:
                    best_d2 = d2
                    best_label = feature.region_label
        return best_label

    def lookup(self, latitude: float, longitude: float) -> str:
        if not self._features:
            return ""
        if not (math.isfinite(latitude) and math.isfinite(longitude)):
            return ""
        return self._cached_lookup(round(float(latitude), 4), round(float(longitude), 4))
