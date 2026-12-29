"""Submit one synthetic EMAIL campaign and measure observed local throughput.

Standard library only. Use the local simulated provider and a test database.
The script does not delete data or change the provider's rate limit.
"""
import argparse
import csv
import datetime as dt
import json
from pathlib import Path
import time
import urllib.error
import urllib.request
from uuid import UUID, uuid4

BASE = "http://localhost:8081"
COUNTERS = ("total", "pending", "processing", "sent", "failed", "skipped")


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


# Restrict requests to the explicitly selected local server; don't use proxies.
OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())


def api(path, tenant, data=None, content_type=None, timeout=60):
    headers = {"X-Tenant-Id": tenant, "Accept": "application/json"}
    if content_type:
        headers["Content-Type"] = content_type
    req = urllib.request.Request(BASE + path, data=data, headers=headers,
                                 method="POST" if data is not None else "GET")
    with OPENER.open(req, timeout=timeout) as response:
        return response.status, json.load(response)


def multipart(csv_path, name):
    boundary = "----NotificationBench" + uuid4().hex
    chunks = []
    for field, value in {"name": name, "channel": "EMAIL",
                         "message": "Synthetic benchmark; no real delivery",
                         "transactional": "true"}.items():
        chunks.append(
            f'--{boundary}\r\nContent-Disposition: form-data; name="{field}"\r\n'
            f'\r\n{value}\r\n'.encode()
        )
    chunks += [
        (f'--{boundary}\r\nContent-Disposition: form-data; name="file"; '
         'filename="recipients.csv"\r\nContent-Type: text/csv\r\n\r\n').encode(),
        csv_path.read_bytes(), f"\r\n--{boundary}--\r\n".encode()
    ]
    return b"".join(chunks), f"multipart/form-data; boundary={boundary}"


def verify_csv(path):
    if path.stat().st_size > 5 * 1024 * 1024:
        raise ValueError("CSV exceeds the local benchmark safety limit (5 MiB)")
    ids = set()
    with path.open(encoding="utf-8-sig", newline="") as stream:
        reader = csv.DictReader(stream)
        if not {"recipientId", "email", "phone", "timezone"}.issubset(reader.fieldnames or []):
            raise ValueError("Invalid CSV header; use generate_recipients.py")
        for row in reader:
            rid = row["recipientId"] or ""
            if not rid.startswith("BENCH-") or rid in ids:
                raise ValueError("Use unique BENCH- recipient IDs from the generator")
            if not (row["email"] or "").endswith("@example.invalid") or row["phone"]:
                raise ValueError("Only synthetic email addresses and empty phone fields are allowed")
            ids.add(rid)
            if len(ids) > 10000:
                raise ValueError("Local benchmark supports at most 10000 recipients")
    if not ids:
        raise ValueError("CSV is empty")
    return len(ids)


def counters(campaign):
    return {key: int(campaign["statistics"][key]) for key in COUNTERS}


def run(args):
    expected = verify_csv(args.csv)
    tenant = str(UUID(args.tenant))
    # Do not begin if the result destination already exists.
    if args.output.exists():
        raise FileExistsError(f"Choose a new output path: {args.output}")
    args.output.parent.mkdir(parents=True, exist_ok=True)
    name = "Load Test " + uuid4().hex[:12]
    body, content_type = multipart(args.csv, name)
    start_time = dt.datetime.now(dt.timezone.utc).isoformat()
    started = time.monotonic()
    status, campaign = api("/campaigns", tenant, body, content_type, args.request_timeout)
    if status != 202:
        raise ValueError(f"Expected HTTP 202, received {status}")
    accepted = time.monotonic()
    campaign_id = str(UUID(str(campaign["id"])))
    print(f"Campaign: {campaign_id}", flush=True)
    print(f"Accepted {expected} CSV rows in {accepted-started:.3f}s", flush=True)
    samples = []
    outcome = "timeout"
    error = None
    final_stats = None
    final_status = None
    deadline = accepted + args.timeout
    try:
        while time.monotonic() < deadline:
            request_budget = min(args.request_timeout, max(0.1, deadline-time.monotonic()))
            _, campaign = api(f"/campaigns/{campaign_id}", tenant, timeout=request_budget)
            stats = counters(campaign)
            elapsed = time.monotonic() - accepted
            final_stats, final_status = stats, campaign["status"]
            sample = {"seconds_after_acceptance": round(elapsed, 3),
                      "status": final_status, **stats}
            samples.append(sample)
            print(f"{elapsed:6.1f}s {final_status:10s} "
                  + " ".join(f"{k}={v}" for k, v in stats.items()), flush=True)
            terminal = stats["sent"] + stats["failed"] + stats["skipped"]
            # Separate counter queries may race with worker updates; require
            # a coherent terminal observation rather than trusting status alone.
            if (stats["total"] == expected and terminal == expected
                    and stats["pending"] == stats["processing"] == 0
                    and final_status in ("COMPLETED", "FAILED")):
                outcome = "finished"
                break
            time.sleep(min(args.poll, max(0, deadline-time.monotonic())))
    except KeyboardInterrupt:
        outcome = "interrupted"
    except (OSError, ValueError, KeyError) as exc:
        outcome = "poll_error"
        error = str(exc)
    observed = time.monotonic() - accepted
    total_elapsed = time.monotonic() - started
    result = {
        "started_utc": start_time, "campaign_id": campaign_id,
        "tenant_id": tenant, "channel": "EMAIL", "expected_recipients": expected,
        "outcome": outcome, "error": error,
        "submission_seconds": round(accepted-started, 3),
        "observation_seconds_after_acceptance": round(observed, 3),
        "observed_end_to_end_seconds": round(total_elapsed, 3),
        "final_campaign_status": final_status, "final_statistics": final_stats,
        "peak_observed_pending": max((s["pending"] for s in samples), default=None),
        "observed_sent_per_minute_end_to_end": (
            round(final_stats["sent"] * 60 / total_elapsed, 2)
            if final_stats and total_elapsed > 0 else None),
        "samples": samples,
        "notes": "Observed client-side timing; rate is successful jobs per elapsed minute, "
                 "not provider attempts or rolling-window verification. "
                 "Timeout/interruption does not cancel the campaign."
    }
    with args.output.open("x", encoding="utf-8") as stream:
        json.dump(result, stream, indent=2)
        stream.write("\n")
    print(f"Outcome: {outcome}; results: {args.output}", flush=True)
    if outcome == "finished":
        print(f"Successful jobs: {final_stats['sent']}/{expected}; "
              f"failed={final_stats['failed']}; skipped={final_stats['skipped']}")
    else:
        print("The campaign may still be running. Check its ID before starting another run.")
    return 0 if outcome == "finished" else 2


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--csv", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--tenant", default="11111111-1111-1111-1111-111111111111")
    parser.add_argument("--timeout", type=float, default=300, help="Polling budget in seconds")
    parser.add_argument("--poll", type=float, default=5, help="Seconds between status requests")
    parser.add_argument("--request-timeout", type=float, default=120, help="HTTP request timeout in seconds")
    args = parser.parse_args()
    if not (1 <= args.timeout <= 86400 and 1 <= args.poll <= 60
            and 1 <= args.request_timeout <= 600):
        parser.error("Invalid timeout/poll settings")
    try:
        return run(args)
    except (OSError, ValueError, KeyError) as exc:
        print(f"Benchmark error: {exc}")
        print("If POST was attempted, check existing campaigns before retrying; "
              "a timed-out request may still have committed.")
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
