"""Run the actual interactive guide against a running LedgerBridge API."""
import os
from pathlib import Path
from playwright.sync_api import sync_playwright, expect

BASE = os.environ.get("LEDGERBRIDGE_URL", "http://127.0.0.1:8080")
OUT = Path("qa/screenshots")
OUT.mkdir(parents=True, exist_ok=True)
STEPS = ["Start demo", "Submit", "Approve", "Open account", "Deposit", "Transfer", "Replay", "Verify ledger"]

with sync_playwright() as p:
    browser = p.chromium.launch()
    page = browser.new_page(viewport={"width": 1440, "height": 1050})
    page.goto(BASE)
    expect(page.get_by_role("heading", name="Follow the money.")).to_be_visible()
    for i, step in enumerate(STEPS):
        button = page.get_by_role("button", name=step, exact=True)
        expect(button).to_be_enabled(timeout=15000)
        button.click()
        expect(page.locator("#progress")).to_have_text(f"{i+1} / 8", timeout=15000)
        if i == 5:
            expect(page.locator("#customer-balance")).to_have_text("$175.00")
            expect(page.locator("#recipient-balance")).to_have_text("$75.00")
    expect(page.locator("#customer-balance")).to_have_text("$175.00")
    expect(page.locator("#recipient-balance")).to_have_text("$75.00")
    expect(page.locator("#reconcile-state")).to_have_text("Balanced")
    expect(page.locator("#reconcile-detail")).to_have_text("2 postings · 0 mismatched accounts")
    expect(page.locator("#audit")).to_contain_text("TRANSFER_POSTED")
    expect(page.locator("#activity")).to_contain_text('"replayed": true')
    page.screenshot(path=str(OUT / "guided-demo.png"), full_page=True)
    page.get_by_role("button", name="Restart walkthrough").click()
    expect(page.locator("#progress")).to_have_text("0 / 8")
    mobile = browser.new_page(viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True)
    mobile.goto(BASE)
    expect(mobile.get_by_role("button", name="Start demo")).to_be_enabled()
    assert mobile.evaluate("document.documentElement.scrollWidth <= innerWidth"), "Mobile page overflows"
    mobile.get_by_role("button", name="Start demo").click()
    expect(mobile.locator("#progress")).to_have_text("1 / 8", timeout=15000)
    assert mobile.evaluate("document.documentElement.scrollWidth <= innerWidth"), "Mobile activity overflows"
    mobile.screenshot(path=str(OUT / "mobile.png"), full_page=True)
    browser.close()

print("Guided flow: 8/8 steps; double-entry replay, balances, reconciliation, audit, restart and mobile checks passed.")
