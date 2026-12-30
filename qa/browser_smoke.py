"""Verify real UI operations against the running service; never mock API data."""
import os
import csv
from pathlib import Path
from playwright.sync_api import sync_playwright, expect

BASE = os.environ.get("LEDGERBRIDGE_URL", "http://127.0.0.1:8080")
ENGINE = os.environ.get("LEDGERBRIDGE_BROWSER", "chromium")
assert ENGINE in {"chromium", "webkit"}, "Unsupported browser engine"
OUT = Path("qa/screenshots") if ENGINE == "chromium" else Path("qa/screenshots/webkit")
OUT.mkdir(parents=True, exist_ok=True)
STEPS = ["Start demo", "Submit", "Approve", "Open account", "Deposit", "Transfer", "Replay", "Verify ledger"]

with sync_playwright() as p:
    browser = getattr(p, ENGINE).launch()
    page = browser.new_page(viewport={"width": 1440, "height": 1050})
    errors = []
    page.on("pageerror", lambda error: errors.append(str(error)))
    page.goto(BASE)
    expect(page.get_by_role("heading", name="Follow the money.")).to_be_visible()
    page.screenshot(path=str(OUT / "01-start.png"), full_page=True)
    page.keyboard.press("Tab")
    expect(page.get_by_role("link",name="Skip to main content")).to_be_focused()
    page.keyboard.press("Enter")
    expect(page.locator("#main-content")).to_be_focused()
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
    expect(page.get_by_role("button",name="Walkthrough complete")).to_be_disabled()
    expect(page.locator("#section-links")).to_be_visible()
    page.get_by_role("link",name="Transaction report",exact=False).click()
    expect(page).to_have_url(BASE+"/#report-heading")
    expect(page.locator("#report-heading")).to_be_in_viewport()
    page.get_by_role("link",name="Transaction sandbox",exact=False).click()
    expect(page.locator("#sandbox-heading")).to_be_in_viewport()
    expect(page.locator("#audit")).to_contain_text("TRANSFER_POSTED")
    expect(page.locator("#activity")).to_contain_text('"replayed": true')
    expect(page.locator("#activity")).not_to_contain_text('"accessToken"')
    expect(page.locator("#activity")).not_to_contain_text('"password"')
    page.get_by_role("tab", name="Postings").click()
    expect(page.locator("#postings")).to_contain_text("Transfer")
    page.screenshot(path=str(OUT / "02-guided-demo.png"), full_page=True)
    # Invalid input is explained without making a financial request.
    page.locator("#amount").fill("0")
    page.get_by_role("button",name="Submit transaction").click()
    expect(page.locator("#amount")).to_have_attribute("aria-invalid","true")
    expect(page.locator("#sandbox-result")).to_contain_text("Enter an amount")
    # A response lost before reaching the service is resolved by a definitive
    # insufficient-funds rejection of the identical key; new operations unlock.
    page.route("**/api/accounts/*/transfers",lambda route:route.abort("failed"),times=1)
    page.locator("#amount").fill("9999.99")
    page.get_by_role("button",name="Submit transaction").click()
    expect(page.locator("#operation-state")).to_have_text("Outcome unknown")
    expect(page.locator("#amount")).to_be_disabled()
    original_key=page.locator("#operation-key").inner_text()
    page.get_by_role("button",name="Replay last request").click()
    expect(page.locator("#operation-state")).to_have_text("Rejected")
    expect(page.locator("#operation-key")).to_have_text(original_key)
    expect(page.locator("#amount")).to_be_enabled()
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
    page.evaluate("window.scrollTo(0,0)")
    page.screenshot(path=str(OUT / "03-sandbox.png"), full_page=True)
    # The API commits a real transfer; the browser deliberately loses only its response.
    received=[]
    def lose_response(route):
        upstream=route.fetch(timeout=20000)
        assert upstream.status==200
        received.append(upstream.json())
        route.abort("failed")
    page.route("**/api/accounts/*/transfers",lose_response,times=1)
    page.locator("#amount").fill("25.00")
    page.get_by_role("button",name="Submit transaction").click()
    expect(page.locator("#sandbox-result")).to_contain_text("Outcome unknown",timeout=20000)
    expect(page.get_by_role("button",name="Submit transaction")).to_be_disabled()
    expect(page.locator("#amount")).to_be_disabled()
    expect(page.locator("#operation-state")).to_have_text("Outcome unknown")
    expect(page.locator("#operation-help")).to_contain_text("Replay this exact request")
    original_key=page.locator("#operation-key").inner_text()
    expect(page.get_by_role("button",name="Replay last request")).to_be_enabled()
    assert len(received)==1 and not received[0]["replayed"]
    page.get_by_role("button",name="Replay last request").click()
    expect(page.locator("#sandbox-result")).to_contain_text("Replay confirmed",timeout=20000)
    expect(page.locator("#operation-state")).to_have_text("Confirmed")
    expect(page.locator("#operation-key")).to_have_text(original_key)
    expect(page.locator("#amount")).to_be_enabled()
    page.get_by_role("button",name="Refresh balances").click()
    expect(page.locator("#balance-freshness")).to_contain_text("Balances read")
    expect(page.locator("#customer-balance")).to_have_text("$125.00")
    expect(page.locator("#recipient-balance")).to_have_text("$125.00")
    expect(page.locator("#reconcile-detail")).to_have_text("4 postings · 0 mismatched accounts")
    assert received[0]["posting"]["id"][:8].upper() in page.locator("#posting-label").inner_text()
    # Report data and filtered, reviewer-authenticated CSV originate from the backend.
    expect(page.locator("#report-deposits")).to_have_text("$250.00")
    expect(page.locator("#report-transfers")).to_have_text("$125.00")
    expect(page.locator("#report-matches")).to_have_text("4 of 4 postings")
    expect(page.locator("#health-state")).to_have_text("Operational")
    page.locator("#report-kind").select_option("DEPOSIT")
    expect(page.get_by_role("button",name="Download CSV")).to_be_disabled()
    page.get_by_role("button",name="Apply filters").click()
    expect(page.locator("#report-matches")).to_have_text("1 of 4 postings")
    expect(page.locator("#report-rows tr")).to_have_count(1)
    with page.expect_download() as dl:
        page.get_by_role("button",name="Download CSV").click()
    download=dl.value
    assert download.suggested_filename=="ledgerbridge-transactions.csv"
    with open(download.path(),newline="",encoding="utf-8") as f:
        entries=list(csv.DictReader(f))
    assert len(entries)==1 and entries[0]["kind"]=="DEPOSIT" and entries[0]["amount_minor"]=="25000"
    page.locator("#report-kind").select_option("ALL")
    page.locator("#report-query").fill(received[0]["posting"]["id"][:8])
    page.get_by_role("button",name="Apply filters").click()
    expect(page.locator("#report-matches")).to_have_text("1 of 4 postings")
    expect(page.locator("#report-rows")).to_contain_text(received[0]["posting"]["id"][:8].upper())
    page.locator("#report-query").fill("-"*36)
    page.get_by_role("button",name="Apply filters").click()
    expect(page.locator("#report-matches")).to_have_text("0 of 4 postings")
    page.locator("#report-query").fill("")
    page.get_by_role("button",name="Apply filters").click()
    expect(page.locator("#report-matches")).to_have_text("4 of 4 postings")
    page.locator("#report-panel").screenshot(path=str(OUT / "05-report.png"))
    page.get_by_role("tab", name="API activity").click()
    expect(page.locator("#pane-requests")).to_be_visible()
    page.locator("#tab-requests").press("ArrowLeft")
    expect(page.locator("#pane-audit")).to_be_visible()
    page.get_by_role("button", name="Restart walkthrough").click()
    expect(page.locator("#progress")).to_have_text("0 / 8", timeout=20000)
    expect(page.locator("#message")).to_contain_text("credentials revoked")
    assert not errors, errors

    mobile = browser.new_page(**(p.devices["iPhone 13"] if ENGINE == "webkit" else {"viewport":{"width":390,"height":844},"is_mobile":True,"has_touch":True}))
    mobile.goto(BASE)
    expect(mobile.get_by_role("button", name="Start demo")).to_be_enabled()
    assert mobile.evaluate("document.documentElement.scrollWidth <= innerWidth"), "Mobile page overflows"
    mobile.get_by_role("button",name="Run guided demo").click()
    expect(mobile.locator("#progress")).to_have_text("8 / 8", timeout=35000)
    expect(mobile.locator("#report-matches")).to_have_text("2 of 2 postings")
    assert mobile.evaluate("document.documentElement.scrollWidth <= innerWidth"), "Mobile results overflow"
    expect(mobile.locator("#reconcile-state")).to_have_text("Balanced")
    expect(mobile.locator("#section-links")).to_be_visible()
    mobile.get_by_role("link",name="Service diagnostics",exact=False).click()
    expect(mobile.locator("#operations-heading")).to_be_in_viewport()
    mobile.evaluate("window.scrollTo(0,0)")
    mobile.screenshot(path=str(OUT / "04-mobile.png"), full_page=True)
    mobile.get_by_role("button", name="Restart walkthrough").click()
    expect(mobile.locator("#progress")).to_have_text("0 / 8", timeout=20000)
    # Swagger must still load under the CSP.
    swagger=browser.new_page()
    swagger.goto(BASE+"/swagger-ui.html")
    expect(swagger.get_by_role("heading",name="LedgerBridge Digital Banking API",exact=False)).to_be_visible(timeout=20000)
    expect(swagger.get_by_role("button",name="Authorize",exact=True)).to_be_visible()
    browser.close()

print(f"{ENGINE} browser passed: manual and one-click guides, sandbox errors/replay, lost response and real idempotent recovery, report search/filter/CSV, health, redaction, tabs, revocation, mobile, Swagger.")
