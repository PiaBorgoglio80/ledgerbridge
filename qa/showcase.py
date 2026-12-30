"""Record a short, silent product demonstration backed by live API calls."""
import subprocess
from pathlib import Path
from playwright.sync_api import sync_playwright, expect

OUT=Path("qa/showcase");OUT.mkdir(parents=True,exist_ok=True)
BASE="http://127.0.0.1:8080"
with sync_playwright() as p:
    browser=p.chromium.launch()
    context=browser.new_context(viewport={"width":1440,"height":900},record_video_dir=str(OUT),record_video_size={"width":1440,"height":900})
    page=context.new_page()
    page.goto(BASE)
    page.wait_for_timeout(2000)
    for i,title in enumerate(["Start demo","Submit","Approve","Open account","Deposit","Transfer","Replay","Verify ledger"]):
        page.get_by_role("button",name=title,exact=True).click()
        expect(page.locator("#progress")).to_have_text(f"{i+1} / 8",timeout=20000)
        if i in [4,5,6]:
            page.locator(".overview").scroll_into_view_if_needed()
            page.wait_for_timeout(2400)
        else:page.wait_for_timeout(1000)
    page.locator("#sandbox").scroll_into_view_if_needed()
    page.get_by_role("button",name="Submit transaction").click()
    expect(page.locator("#sandbox-result")).to_contain_text("Transaction posted.",timeout=20000)
    page.wait_for_timeout(1800)
    page.get_by_role("button",name="Replay last request").click()
    expect(page.locator("#sandbox-result")).to_contain_text("Replay confirmed",timeout=20000)
    page.wait_for_timeout(1800)
    page.locator("#report-panel").scroll_into_view_if_needed()
    expect(page.locator("#report-matches")).to_have_text("3 of 3 postings")
    page.wait_for_timeout(2200)
    page.locator("#report-kind").select_option("TRANSFER")
    page.get_by_role("button",name="Apply filters").click()
    expect(page.locator("#report-matches")).to_have_text("2 of 3 postings")
    page.wait_for_timeout(2200)
    # Capture only fictional product data; no tokens or login credentials are revealed.
    raw=page.video.path()
    context.close();browser.close()
subprocess.run(["ffmpeg","-hide_banner","-loglevel","error","-y","-i",str(raw),"-vf","scale=1440:900","-c:v","libx264","-crf","22","-pix_fmt","yuv420p","-movflags","+faststart","-an",str(OUT/"ledgerbridge-demo.mp4")],check=True)
print("Live LedgerBridge demo video recorded (silent MP4).")
