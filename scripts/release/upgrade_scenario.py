"""One preservation scenario, encoded for each supported physical source schema."""
from datetime import date, datetime, time, timedelta, timezone
import json
from pathlib import Path
import sys

SOURCE_SCHEMAS = range(36, 40)


def render(scenario: dict, version: int, day: date) -> dict:
    if scenario["databaseVersion"] != SOURCE_SCHEMAS[-1] or version not in SOURCE_SCHEMAS:
        raise ValueError(f"Unsupported upgrade scenario for source schema {version}")
    morning = datetime.combine(day, time(8), timezone.utc)
    markers = {
        "${TODAY}": day.isoformat(), "${TOMORROW}": (day + timedelta(days=1)).isoformat(),
        "${TODAY_0800_UTC_MILLIS}": int(morning.timestamp() * 1000),
        "${TOMORROW_0800_UTC_MILLIS}": int((morning + timedelta(days=1)).timestamp() * 1000),
    }

    def bind(value):
        if isinstance(value, dict):
            return {key: bind(item) for key, item in value.items()}
        if isinstance(value, list):
            return [bind(item) for item in value]
        return markers.get(value, value) if isinstance(value, str) else value

    # Only the input layout varies. Never infer the oracle from the seed or migrations.
    seed = bind(scenario["seed"])
    tables = {entry["table"]: entry["rows"] for entry in seed}
    if version < 39:
        for timer in tables["timer_sessions"]:
            del timer["bootCount"]
    if version < 38:
        # Gaps and opposite template/snapshot orders exercise the position migration.
        positions = {"upgrade-position-template-a": 6, "upgrade-position-template-b": 8,
                     "upgrade-position-snapshot-a": 8, "upgrade-position-snapshot-b": 6}
        for row in tables["task_steps"] + tables["occurrence_steps"]:
            if row["id"] in positions:
                row["position"] = positions.pop(row["id"])
        if positions:
            raise ValueError(f"Missing step position sentinels: {sorted(positions)}")
    if version == 36:
        for booking in tables["reward_bookings"]:
            del booking["effectiveOccurrenceId"]
        # The reversal and renewed booking deliberately have no explicit assignment.
        index = next(i for i, entry in enumerate(seed) if entry["table"] == "reward_bookings")
        seed.insert(index + 1, {
            "table": "reward_assignments", "conflict": "ABORT",
            "rows": [
                {"bookingId": "diagnostic-booking", "occurrenceId": "current-smoke-history"},
                {"bookingId": "upgrade-transferred-original", "occurrenceId": "current-smoke-history"},
            ],
        })
    return {"databaseVersion": version, "seed": seed, "expectedTarget": bind(scenario["expectedTarget"])}


if __name__ == "__main__":
    # Deterministic host inputs use the same physical rows and UTC binding as the signed probe.
    scenario = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
    output = Path(sys.argv[2])
    output.parent.mkdir(parents=True, exist_ok=True)
    fixtures = {day: {v: render(scenario, v, date.fromisoformat(day))
                      for v in SOURCE_SCHEMAS}
                for day in ("2026-09-12", "2031-06-18")}
    output.write_text(json.dumps(fixtures), encoding="utf-8")
