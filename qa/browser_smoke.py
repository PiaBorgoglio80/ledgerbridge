"""Verify real UI operations against the running service; never mock API data."""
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
    errors = []
    page.on("pageerror", lambda error: errors.append(str(error)))
    page.goto(BASE)
    expect(page.get_by_role("heading", name="Follow the money.")).to_be_visible()
    page.screenshot(path=str(OUT / "01-start.png"), full_page=True)
    for i, step in enumerate(STEPS):
        button = page.get_by_role("button", name=step, exact=True)
        expect(button).to_be_enabled(timeout=20000)
        button.click()
        expect(page.locator("#progress")).to_have_text(f"{i+1} / 8", timeout=20000)
        if i == 5:
            expect(page.locator("#customer-balance")).to_have_text("$175.00")
            expect(page.locator("#recipient-balance")).to_have_text("$75.00")
            expect(page.locator("#debit-value")).to_have_text("−$75.00")
            expect(page.locator("#credit-value")).to_have_text("+$75.00")
        if i == 6:
            expect(page.locator("#idempotency-label")).to_have_text("Replayed · no additional entry")
    expect(page.locator("#customer-balance")).to_have_text("$175.00")
    expect(page.locator("#recipient-balance")).to_have_text("$75.00")
    expect(page.locator("#reconcile-state")).to_have_text("Balanced")
    expect(page.locator("#reconcile-detail")).to_have_text("2 postings · 0 mismatched accounts")
    expect(page.locator("#audit")).to_contain_text("TRANSFER_POSTED")
    expect(page.locator("#activity")).to_contain_text('"replayed": true')
    expect(page.locator("#activity")).not_to_contain_text('"accessToken"')
    expect(page.locator("#activity")).not_to_contain_text('"password"')
    page.get_by_role("tab", name="Postings").click()
    expect(page.locator("#postings")).to_contain_text("Transfer")
    page.screenshot(path=str(OUT / "02-guided-demo.png"), full_page=True)
    # Exercise a real insufficient-funds response and then a successful custom transfer.
    page.locator("#amount").fill("9999.99")
    page.get_by_role("button", name="Submit transaction").click()
    expect(page.locator("#sandbox-result")).to_contain_text("Insufficient simulated balance", timeout=20000)
    expect(page.locator("#customer-balance")).to_have_text("$175.00")
    page.locator("#amount").fill("25.00")
    page.get_by_role("button", name="Submit transaction").click()
    expect(page.locator("#sandbox-result")).to_contain_text("Transaction posted.", timeout=20000)
    expect(page.locator("#customer-balance")).to_have_text("$150.00")
    expect(page.locator("#recipient-balance")).to_have_text("$100.00")
    page.get_by_role("button", name="Replay last request").click()
    expect(page.locator("#sandbox-result")).to_contain_text("Replay confirmed", timeout=20000)
    expect(page.locator("#customer-balance")).to_have_text("$150.00")
    expect(page.locator("#reconcile-detail")).to_have_text("3 postings · 0 mismatched accounts")
    page.screenshot(path=str(OUT / "03-sandbox.png"), full_page=True)
    page.get_by_role("tab", name="API activity").click()
    expect(page.locator("#pane-requests")).to_be_visible()
    page.locator("#tab-requests").press("ArrowLeft")
    expect(page.locator("#pane-audit")).to_be_visible()
    page.get_by_role("button", name="Restart walkthrough").click()
    expect(page.locator("#progress")).to_have_text("0 / 8", timeout=20000)
    expect(page.locator("#message")).to_contain_text("credentials revoked")
    assert not errors, errors

    mobile = browser.new_page(viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True)
    mobile.goto(BASE)
    expect(mobile.get_by_role("button", name="Start demo")).to_be_enabled()
    assert mobile.evaluate("document.documentElement.scrollWidth <= innerWidth"), "Mobile page overflows"
    for i,step in enumerate(STEPS):
        mobile.get_by_role("button", name=step, exact=True).click()
        expect(mobile.locator("#progress")).to_have_text(f"{i+1} / 8", timeout=20000)
    assert mobile.evaluate("document.documentElement.scrollWidth <= innerWidth"), "Mobile results overflow"
    expect(mobile.locator("#reconcile-state")).to_have_text("Balanced")
    mobile.screenshot(path=str(OUT / "04-mobile.png"), full_page=True)
    mobile.get_by_role("button", name="Restart walkthrough").click()
    expect(mobile.locator("#progress")).to_have_text("0 / 8", timeout=20000)
    # Swagger must still load under the CSP.
    swagger=browser.new_page()
    swagger.goto(BASE+"/swagger-ui.html")
    expect(swagger.get_by_role("heading",name="LedgerBridge Digital Banking API",exact=False)).to_be_visible(timeout=20000)
    expect(swagger.get_by_role("button",name="Authorize",exact=True)).to_be_visible()
    browser.close()

print("Browser passed: 8 guided steps, posting visualization, sandbox rejection/success/replay, credential redaction, tabs, revocation, mobile, Swagger.")
