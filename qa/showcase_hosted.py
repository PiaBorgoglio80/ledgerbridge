"""Record the real, already-validated hosted demo with steady framing and captions."""
import json
import os
import subprocess
import time
import urllib.parse
from pathlib import Path
from playwright.sync_api import expect, sync_playwright

BASE = os.environ["LEDGERBRIDGE_URL"].rstrip("/")
u = urllib.parse.urlsplit(BASE)
if u.scheme != "https" or not u.hostname or not u.hostname.endswith(".onrender.com") or u.path or u.query or u.fragment or u.username or u.password:
    raise SystemExit("Record only the validated public Render demo origin.")
OUT = Path("qa/showcase-hosted")
OUT.mkdir(parents=True, exist_ok=True)
WIDTH, HEIGHT = 1600, 1120
captions = []

def stamp(sec):
    whole = int(sec)
    cs = int((sec - whole) * 100)
    return f"{whole//3600}:{whole//60%60:02}:{whole%60:02}.{cs:02}"

with sync_playwright() as p:
    browser = p.chromium.launch()
    # Warm the service once for this recording; never run keep-alives.
    preflight = browser.new_page()
    preflight.goto(BASE + "/actuator/health", timeout=120000)
    assert json.loads(preflight.locator("body").inner_text())["status"] == "UP"
    preflight.close()
    ctx = browser.new_context(
        viewport={"width": WIDTH, "height": HEIGHT},
        device_scale_factor=1,
        record_video_dir=str(OUT),
        record_video_size={"width": WIDTH, "height": HEIGHT},
        reduced_motion="reduce",
    )
    page = ctx.new_page()
    started = time.monotonic()
    page.goto(BASE, wait_until="networkidle", timeout=120000)
    expect(page.get_by_role("heading", name="Follow the money.")).to_be_visible()

    def hold(text, seconds=3.0):
        start = time.monotonic() - started
        page.wait_for_timeout(int(seconds * 1000))
        captions.append((start, time.monotonic() - started, text))

    def reveal(selector):
        # The scroll is animated; click auto-scroll is avoided by revealing first.
        locator = page.locator(selector)
        locator.wait_for(state="visible")
        page.evaluate("(s) => document.querySelector(s).scrollIntoView({behavior:'smooth', block:'center'})", selector)
        page.wait_for_timeout(950)

    def step(index, label, seconds=2):
        reveal(f'[data-step="{index}"]')
        btn = page.locator(f'[data-step="{index}"]')
        btn.click()
        expect(page.locator("#progress")).to_have_text(f"{index+1} / 8", timeout=30000)
        hold(label, seconds)

    hold("LedgerBridge | A simulated banking API, backed by PostgreSQL.", 3.5)
    step(0, "Create a private temporary workspace with three separate roles.", 2.5)
    step(1, "Submit a fictional KYC reference. No personal documents.", 2.1)
    step(2, "A separate reviewer approves the identity.", 2.1)
    step(3, "Open the customer's account only after approval.", 2.1)
    step(4, "Deposit $250 of simulated money.", 2.4)
    step(5, "Transfer $75: an atomic debit and credit.", 2.4)
    reveal(".overview")
    expect(page.locator("#customer-balance")).to_have_text("$175.00")
    expect(page.locator("#recipient-balance")).to_have_text("$75.00")
    hold("Live balances: $175 customer + $75 recipient = $250.", 3.5)
    step(6, "Replay the identical operation key. No second debit.", 3)
    expect(page.locator("#customer-balance")).to_have_text("$175.00")
    step(7, "Reconcile the ledger: zero mismatched balances.", 3.5)
    reveal("#sandbox")
    page.locator("#amount").fill("9999.99")
    page.locator("#submit-transaction").click()
    expect(page.locator("#sandbox-result")).to_contain_text("Insufficient simulated balance", timeout=30000)
    hold("Insufficient funds: the API rejects the movement without changing balances.", 3.5)
    page.locator("#amount").fill("25.00")
    page.locator("#submit-transaction").click()
    expect(page.locator("#sandbox-result")).to_contain_text("Transaction posted.", timeout=30000)
    hold("Post a new $25 transfer using the same real API.", 2.5)
    page.locator("#retry-transaction").click()
    expect(page.locator("#sandbox-result")).to_contain_text("Replay confirmed", timeout=30000)
    hold("Safe retry confirmed: the existing posting is returned.", 3)
    reveal("#report-panel")
    expect(page.locator("#report-matches")).to_have_text("3 of 3 postings")
    hold("Review the ledger: deposits, transfers and reconciliation.", 3.5)
    page.locator("#report-kind").select_option("TRANSFER")
    page.locator("#apply-report").click()
    expect(page.locator("#report-matches")).to_have_text("2 of 3 postings")
    with page.expect_download() as d:
        page.locator("#export-report").click()
    assert d.value.suggested_filename.endswith(".csv")
    hold("Filter real postings and export a CSV report.", 3.5)
    reveal(".overview")
    expect(page.locator("#reconcile-state")).to_have_text("Balanced")
    hold("Java 21 • Spring Boot • PostgreSQL • Docker | Fictional funds only.", 4)
    page.screenshot(path=str(OUT / "ledgerbridge-poster.png"), full_page=False)
    raw_video = page.video
    page.close()
    ctx.close()
    raw = raw_video.path()
    browser.close()

ass = OUT / "captions.ass"
header = f"""[Script Info]
ScriptType: v4.00+
PlayResX: {WIDTH}
PlayResY: {HEIGHT}
WrapStyle: 2
ScaledBorderAndShadow: yes

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: Caption,DejaVu Sans,34,&H00FFFFFF,&H00FFFFFF,&H20131B29,&H60131B29,-1,0,0,0,100,100,0,0,3,10,0,2,52,52,30,1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
"""
ass.write_text(header + "\n".join(f"Dialogue: 0,{stamp(s)},{stamp(e)},Caption,,0,0,0,,{text}" for s, e, text in captions) + "\n")
subprocess.run([
    "ffmpeg", "-hide_banner", "-loglevel", "error", "-y", "-i", str(raw),
    "-vf", f"fps=30,ass={ass}", "-c:v", "libx264", "-crf", "20",
    "-preset", "medium", "-pix_fmt", "yuv420p", "-movflags", "+faststart",
    "-an", str(OUT / "LedgerBridge_Demo.mp4")
], check=True)
print("New hosted recording finished; inspect every scene before publication.")
