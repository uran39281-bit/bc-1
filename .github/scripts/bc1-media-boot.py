"""Let the disposable emulator finish startup before media and video checks."""
import argparse
import re
import time

# Android reports these warnings when system services are falling behind.
# Read the existing stream only. Never clear, filter or restart the logger.
STALL = re.compile(
    rb" W (?:Looper\s*: Slow (?:dispatch|delivery)\b|ActivityManager\s*: Slow operation:)"
    rb"| I ActivityManager\s*: Finished processing BOOT_COMPLETED for u0\b"
    rb"| E Codec2-types\s*: Failed to receive buffer from bufferpool"
)
# On the hosted video shard, Play Services can still dispatch deferred configuration
# commits after Android reports its boot broadcasts finished.
GMS_CONFIG_COMMIT = re.compile(
    rb" I MlBenchmarkInstaller:\s+COMMITTED Extra package name: com\.google\.android\.gms\."
)
QUIET_SECONDS = 25
MAX_SECONDS = 180


def wait_for_boot(log, clock=time.monotonic, sleep=time.sleep, *, include_gms_config=False):
    start = last_busy = clock()
    count = 0
    partial = b""
    while True:
        # Match complete records, including a warning split across file reads.
        lines = (partial + log.read()).split(b"\n")
        partial = lines.pop()
        stalls = sum(
            1 for line in lines
            if STALL.search(line) or (include_gms_config and GMS_CONFIG_COMMIT.search(line))
        )
        now = clock()
        if stalls:
            last_busy = now
            count += stalls
        quiet = now - last_busy >= QUIET_SECONDS
        if quiet or now - start >= MAX_SECONDS:
            print(f"Media startup: {now - start:.1f}s, {count} system delays, "
                  f"quiet={quiet}. Running all cases.", flush=True)
            return quiet
        sleep(min(1, start + MAX_SECONDS - now))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log")
    parser.add_argument("--include-gms-config", action="store_true")
    args = parser.parse_args()
    with open(args.log, "rb") as stream:
        wait_for_boot(stream, include_gms_config=args.include_gms_config)
