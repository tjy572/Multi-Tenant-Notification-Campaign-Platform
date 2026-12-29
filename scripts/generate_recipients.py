"""Generate synthetic EMAIL recipients for the local notification simulator."""
import argparse
import csv
from pathlib import Path
from uuid import uuid4


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--count", type=int, default=100)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if not 1 <= args.count <= 10000:
        parser.error("--count must be between 1 and 10000 for this local benchmark")
    prefix = "BENCH-" + uuid4().hex[:12]
    args.output.parent.mkdir(parents=True, exist_ok=True)
    # Exclusive creation prevents overwriting an existing recipient file.
    with args.output.open("x", encoding="utf-8", newline="") as stream:
        writer = csv.writer(stream)
        writer.writerow(["recipientId", "email", "phone", "timezone"])
        for i in range(1, args.count + 1):
            recipient = f"{prefix}-{i:06d}"
            writer.writerow([recipient, f"{recipient.lower()}@example.invalid",
                             "", "Asia/Kuala_Lumpur"])
    print(f"Generated {args.count} synthetic recipients in {args.output}")


if __name__ == "__main__":
    main()
