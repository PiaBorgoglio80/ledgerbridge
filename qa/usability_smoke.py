"""Check keyboard and touch/reflow behaviors beyond the existing axe automation."""
import json
import os
from pathlib import Path
from playwright.sync_api import sync_playwright, expect

BASE = os.getenv("LEDGERBRIDGE_URL", "http://127.0.0.1:8080")
results=[]
with sync_playwright() as p:
    for engine in ["chromium","webkit"]:
        browser=getattr(p,engine).launch()
        for width in [320,390,768]:
            page=browser.new_page(viewport={"width":width,"height":844},reduced_motion="reduce")
            page.goto(BASE)
            expect(page.locator("#health-state")).to_have_text("Operational")
            # WCAG reflow: document must fit; report table may scroll inside its own region.
            assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
            page.keyboard.press("Tab")
            expect(page.get_by_role("link",name="Skip to main content")).to_be_focused()
            page.keyboard.press("Enter")
            expect(page.locator("#main-content")).to_be_focused()
            expect(page.get_by_role("button",name="Start demo")).to_be_enabled()
            if width < 590:
                assert page.get_by_role("button",name="Start demo").bounding_box()["height"] >= 44
                assert page.get_by_role("button",name="Run guided demo").bounding_box()["height"] >= 44
            assert page.evaluate("matchMedia('(prefers-reduced-motion: reduce)').matches")
            results.append({"engine":engine,"viewport_width":width,"initial_reflow":True,"keyboard_skip":True,"reduced_motion":True,"mobile_touch_checks":width<590})
            page.close()
        browser.close()
Path("qa/usability-report.json").write_text(json.dumps(results,indent=2)+"\n")
print(json.dumps(results,indent=2))
