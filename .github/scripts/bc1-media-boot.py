"""Let the disposable emulator finish startup before media and video checks."""
import re
import sys
import time

# Android reports these warnings when system services are falling behind.
# Read the existing stream only. Never clear, filter or restart the logger.
STALL = re.compile(
    rb" W (?:Looper\s*: Slow (?:dispatch|delivery)\b|ActivityManager\s*: Slow operation:)"
    rb"| I ActivityManager\s*: Finished processing BOOT_COMPLETED for u0\b"
    rb"| E Codec2-types\s*: Failed to receive buffer from bufferpool"
)
QUIET_SECONDS = 25
MAX_SECONDS = 180


def wait_for_boot(log, clock=time.monotonic, sleep=time.sleep):
    start = last_busy = clock()
    count = 0
    partial = b""
    while True:
        # Match complete records, including a warning split across file reads.
        lines = (partial + log.read()).split(b"\n")
        partial = lines.pop()
        stalls = sum(1 for line in lines if STALL.search(line))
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
    with open(sys.argv[1], "rb") as stream:
        wait_for_boot(stream)
