"""Validate Kelvin CSVs and backfill Songshan readings into the frozen V010 table."""

import argparse
import csv
import hashlib
import json
import math
import re
import subprocess
from datetime import datetime, timedelta, timezone
from decimal import Decimal, InvalidOperation, ROUND_HALF_UP
from pathlib import Path

UTC = timezone.utc
HOUR = timedelta(hours=1)
FIRST = datetime(2022, 1, 1, tzinfo=UTC)
STOP = datetime(2025, 1, 1, tzinfo=UTC)
SNOWFLAKE_EPOCH_MS = 1288834974657
KELVIN_OFFSET = Decimal("273.15")
HUNDREDTH = Decimal("0.01")
TEMP_SENSOR, RH_SENSOR = 404, 405
SOURCE_TYPES = ("SIMULATED", "REANALYSIS")
ALIASES = {
    "time": ("time", "valid_time"),
    "t2m": ("t2m", "2m_temperature"),
    "d2m": ("d2m", "2m_dewpoint_temperature"),
    "latitude": ("latitude", "lat"),
    "longitude": ("longitude", "lon"),
}


def utc_hour(value):
    if not isinstance(value, str):
        raise ValueError(f"Missing UTC time: {value!r}")
    try:
        stamp = datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError as exc:
        raise ValueError(f"Invalid UTC time: {value!r}") from exc
    if stamp.tzinfo is None:
        stamp = stamp.replace(tzinfo=UTC)  # The CDS export is UTC.
    if stamp.utcoffset() or stamp.minute or stamp.second or stamp.microsecond:
        raise ValueError(f"Expected a UTC hour: {value!r}")
    return stamp


def relative_humidity(temp_c, dew_c):
    """Alduchov & Eskridge (1996), saturation over liquid water."""
    a, b = 17.625, 243.04
    temperature, dewpoint = float(temp_c), float(dew_c)
    raw = 100 * math.exp(a * dewpoint / (b + dewpoint) - a * temperature / (b + temperature))
    return min(100.0, max(0.0, raw)), raw < 0.0 or raw > 100.0


def input_columns(header):
    header = header or []
    mapping = {}
    for key, aliases in ALIASES.items():
        matches = [name for name in header if name.strip() in aliases]
        if len(matches) != 1:
            raise ValueError(f"Expected one CDS column for {key}; allowed names: {', '.join(aliases)}")
        mapping[key] = matches[0]
    return mapping


def kelvin_readings(paths, start, stop):
    rows = {}
    fingerprints = []
    clipped = 0
    for path in paths:
        digest = hashlib.sha256(path.read_bytes()).hexdigest()
        fingerprints.append({"file": str(path), "sha256": digest})
        with path.open(encoding="utf-8-sig", newline="") as stream:
            reader = csv.DictReader(stream)
            columns = input_columns(reader.fieldnames)
            for row in reader:
                try:
                    stamp = utc_hour(row[columns["time"]])
                    if not start <= stamp < stop:
                        continue
                    coords = (Decimal(row[columns["latitude"]]), Decimal(row[columns["longitude"]]))
                    target = (Decimal("40.5"), Decimal("115.8"))
                    if any(not actual.is_finite() or abs(actual - nominal) > Decimal("0.0001")
                           for actual, nominal in zip(coords, target, strict=True)):
                        raise ValueError(f"Unexpected grid {coords}; expected 40.5N, 115.8E")
                    if stamp in rows:
                        raise ValueError(f"Duplicate hour {stamp.isoformat()}")
                    temperature = Decimal(row[columns["t2m"]]) - KELVIN_OFFSET
                    dewpoint = Decimal(row[columns["d2m"]]) - KELVIN_OFFSET
                    if not temperature.is_finite() or not -40 <= temperature <= 50:
                        raise ValueError("t2m in K is required and converted temperature must be -40 to 50 °C")
                    if not dewpoint.is_finite() or not -100 <= dewpoint <= 100:
                        raise ValueError("d2m is missing or is outside the Kelvin input sanity range")
                    humidity, was_clipped = relative_humidity(temperature, dewpoint)
                    clipped += was_clipped
                    rows[stamp] = (
                        temperature.quantize(HUNDREDTH, rounding=ROUND_HALF_UP),
                        Decimal(str(humidity)).quantize(HUNDREDTH, rounding=ROUND_HALF_UP),
                    )
                except (ValueError, InvalidOperation, TypeError) as exc:
                    raise ValueError(f"{path}:{reader.line_num}: {exc}") from exc
    for offset in range((stop - start) // HOUR):
        stamp = start + offset * HOUR
        if stamp not in rows:
            raise ValueError(f"Missing source hour: {stamp.isoformat()}")
    return sorted(rows.items()), fingerprints, clipped


PREFLIGHT_SQL = """
SET time_zone = '+00:00';
CREATE TEMPORARY TABLE songshan_checks (
  import_lock TINYINT NOT NULL DEFAULT 1,
  merged_v010_schema TINYINT NOT NULL DEFAULT 1,
  region_organization TINYINT NOT NULL DEFAULT 1,
  formal_devices_and_sensors TINYINT NOT NULL DEFAULT 1,
  one_open_deployment_per_device TINYINT NOT NULL DEFAULT 1,
  existing_values_match TINYINT NOT NULL DEFAULT 1,
  snowflake_ids_available TINYINT NOT NULL DEFAULT 1,
  final_rows_match TINYINT NOT NULL DEFAULT 1,
  CONSTRAINT ck_songshan_import_lock CHECK (import_lock = 1),
  CONSTRAINT ck_songshan_merged_v010_schema CHECK (merged_v010_schema = 1),
  CONSTRAINT ck_songshan_region_organization CHECK (region_organization = 1),
  CONSTRAINT ck_songshan_formal_devices_and_sensors CHECK (formal_devices_and_sensors = 1),
  CONSTRAINT ck_songshan_open_deployment_per_device CHECK (one_open_deployment_per_device = 1),
  CONSTRAINT ck_songshan_existing_values_match CHECK (existing_values_match = 1),
  CONSTRAINT ck_songshan_snowflake_ids_available CHECK (snowflake_ids_available = 1),
  CONSTRAINT ck_songshan_final_rows_match CHECK (final_rows_match = 1)
);
INSERT INTO songshan_checks (import_lock)
VALUES (COALESCE(GET_LOCK(CONCAT('songshan:', MD5(DATABASE())), 10), 0));
INSERT INTO songshan_checks (merged_v010_schema) SELECT
  (SELECT COUNT(*) = 8 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'env_monitor_data'
      AND column_name IN ('data_id','sensor_id','region_id','collect_at','metric_value',
                         'data_status','source_type','created_at'))
  AND (SELECT COUNT(*) = 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'env_monitor_data'
      AND column_name = 'metric_value' AND column_type = 'decimal(10,2)')
  AND EXISTS (
    SELECT index_name FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'env_monitor_data' AND non_unique = 0
    GROUP BY index_name
    HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index) = 'sensor_id,collect_at'
  );

CREATE TEMPORARY TABLE songshan_rows (
  data_id BIGINT PRIMARY KEY,
  sensor_id BIGINT NOT NULL,
  collect_at DATETIME NOT NULL,
  metric_value DECIMAL(10,2) NOT NULL,
  UNIQUE (sensor_id, collect_at)
) ENGINE=InnoDB;
START TRANSACTION;

SELECT r.org_id, o.org_path INTO @region_org_id, @region_org_path
FROM core_region r JOIN core_org o ON o.org_id = r.org_id
WHERE r.region_id = 201 AND r.region_type = 'FOREST'
  AND r.is_active = 1 AND o.is_active = 1
FOR SHARE;
INSERT INTO songshan_checks (region_organization)
VALUES (@region_org_id IS NOT NULL AND @region_org_path IS NOT NULL);

INSERT INTO songshan_checks (formal_devices_and_sensors) SELECT COUNT(*) = 2
FROM core_device d JOIN core_sensor s ON s.device_id = d.device_id
WHERE d.org_id = @region_org_id AND d.install_region_id = 201 AND d.device_type = 'SENSOR'
  AND s.device_type = 'SENSOR'
  AND ((d.device_id = 305 AND s.sensor_id = 404 AND s.metric_type = 'TEMP')
    OR (d.device_id = 306 AND s.sensor_id = 405 AND s.metric_type = 'HUMIDITY'));
"""


def sql_datetime(stamp):
    return stamp.strftime("%Y-%m-%d %H:%M:%S")


def import_sql(rows, start, stop, node, source_type):
    if source_type not in SOURCE_TYPES:
        raise ValueError(f"Unsupported source type: {source_type}")
    sql = [PREFLIGHT_SQL, f"""
INSERT INTO songshan_checks (one_open_deployment_per_device) SELECT
  COUNT(*) = 2 AND COUNT(DISTINCT device_id) = 2
  AND SUM(region_id = 201 AND start_at = '2022-01-01 00:00:00' AND end_at IS NULL) = 2
FROM core_device_deployment
WHERE device_id IN (305,306) AND start_at < '{sql_datetime(stop)}'
  AND (end_at IS NULL OR end_at > '{sql_datetime(start)}');
"""]
    tuples = []
    for stamp, (temperature, humidity) in rows:
        milliseconds = int(stamp.timestamp()) * 1000 - SNOWFLAKE_EPOCH_MS
        base = (milliseconds << 22) | (node << 12)
        for sequence, (sensor, value) in enumerate(((TEMP_SENSOR, temperature), (RH_SENSOR, humidity))):
            tuples.append(f"({base + sequence},{sensor},'{sql_datetime(stamp)}',{value:f})")
    for offset in range(0, len(tuples), 1000):
        batch = ",\n".join(tuples[offset:offset + 1000])
        sql.append("INSERT INTO songshan_rows VALUES\n" + batch + ";")
    sql.append(f"""
INSERT INTO songshan_checks (existing_values_match) SELECT NOT EXISTS (
  SELECT 1 FROM songshan_rows s JOIN env_monitor_data e
    ON e.sensor_id = s.sensor_id AND e.collect_at = s.collect_at
  WHERE e.region_id <> 201 OR e.metric_value <> s.metric_value
    OR BINARY e.source_type <> '{source_type}' OR BINARY e.data_status <> 'VALID'
);
INSERT INTO songshan_checks (snowflake_ids_available) SELECT NOT EXISTS (
  SELECT 1 FROM songshan_rows s JOIN env_monitor_data e ON e.data_id = s.data_id
  WHERE e.sensor_id <> s.sensor_id OR e.collect_at <> s.collect_at
);

INSERT INTO env_monitor_data (data_id, sensor_id, region_id, collect_at, metric_value, data_status, source_type)
SELECT s.data_id, s.sensor_id, 201, s.collect_at, s.metric_value, 'VALID', '{source_type}'
FROM songshan_rows s LEFT JOIN env_monitor_data e
  ON e.sensor_id = s.sensor_id AND e.collect_at = s.collect_at
WHERE e.data_id IS NULL
ORDER BY s.sensor_id, s.collect_at;
SET @inserted = ROW_COUNT();
SET @expected = (SELECT COUNT(*) FROM songshan_rows);
SET @matched = (
  SELECT COUNT(*) FROM songshan_rows s JOIN env_monitor_data e
    ON e.sensor_id = s.sensor_id AND e.collect_at = s.collect_at
   AND e.region_id = 201 AND e.metric_value = s.metric_value
   AND BINARY e.data_status = 'VALID' AND BINARY e.source_type = '{source_type}'
  JOIN core_sensor cs ON cs.sensor_id = e.sensor_id
  JOIN core_device_deployment d ON d.device_id = cs.device_id AND d.region_id = e.region_id
    AND d.start_at <= e.collect_at AND (d.end_at IS NULL OR e.collect_at < d.end_at)
);
INSERT INTO songshan_checks (final_rows_match) VALUES (@matched = @expected);
COMMIT;
SELECT 'SONGSHAN', @expected, @matched, @inserted, @matched - @inserted, @region_org_id, @region_org_path;
""")
    return "\n".join(sql)


def database_import(args, rows):
    command = [args.mysql]
    if args.defaults_extra_file:
        command.append(f"--defaults-extra-file={args.defaults_extra_file.expanduser()}")
    if args.host:
        command.append(f"--host={args.host}")
    if args.port:
        command.append(f"--port={args.port}")
    if args.user:
        command.append(f"--user={args.user}")
    command.extend(["--batch", "--raw", "--skip-column-names", "--skip-reconnect",
                    "--default-character-set=utf8mb4", f"--database={args.database}"])
    sql = import_sql(rows, args.start, args.end, args.snowflake_node, args.source_type)
    result = subprocess.run(command, input=sql.encode(),
                            capture_output=True, check=False)
    if result.returncode:
        raise ValueError("MySQL rejected the import transaction.\n" + result.stderr.decode("utf-8", "replace").strip())
    for line in result.stdout.decode("utf-8").splitlines():
        if line.startswith("SONGSHAN\t"):
            _, expected, actual, inserted, present, org_id, org_path = line.split("\t")
            return {
                "expected": int(expected), "actual": int(actual), "inserted": int(inserted),
                "already_present": int(present), "org_id": int(org_id), "org_path": org_path,
            }
    raise ValueError("MySQL did not return a completion record")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv", metavar="KELVIN_CSV", type=Path, nargs="+")
    parser.add_argument("--start", type=utc_hour, default=FIRST, help="UTC start hour, inclusive")
    parser.add_argument("--end", type=utc_hour, default=STOP, help="UTC end hour, exclusive")
    parser.add_argument("--apply", action="store_true", help="Write to the merged V010 table")
    parser.add_argument("--source-type", choices=SOURCE_TYPES, default="SIMULATED",
                        help="Use REANALYSIS only for the original CDS Kelvin CSV export")
    parser.add_argument("--mysql", default="mysql", help="Path to the MySQL client")
    parser.add_argument("--defaults-extra-file", type=Path, help="Local MySQL client options file")
    parser.add_argument("--database")
    parser.add_argument("--host")
    parser.add_argument("--port", type=int)
    parser.add_argument("--user")
    parser.add_argument("--snowflake-node", type=int, help="Node ID reserved for this importer (0–1023)")
    args = parser.parse_args()
    if not FIRST <= args.start < args.end <= STOP:
        parser.error("Import window must be within [2022-01-01, 2025-01-01) UTC")
    if args.apply and (not args.database or not re.fullmatch(r"[A-Za-z0-9_]+", args.database)
                       or args.snowflake_node is None or not 0 <= args.snowflake_node <= 1023):
        parser.error("--apply requires --database and --snowflake-node (0–1023)")
    try:
        rows, inputs, clipped = kelvin_readings(args.csv, args.start, args.end)
        result = {
            "mode": "apply" if args.apply else "dry-run",
            "source_type": args.source_type,
            "interval_utc": [args.start.isoformat(), args.end.isoformat()],
            "grid": {"latitude": 40.5, "longitude": 115.8},
            "input_sha256": inputs,
            "hours": len(rows), "expected": 2 * len(rows), "humidity_clipped": clipped,
        }
        if args.apply:
            result.update(database_import(args, rows))
    except (OSError, ValueError, csv.Error) as exc:
        parser.exit(1, f"{exc}\n")
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
