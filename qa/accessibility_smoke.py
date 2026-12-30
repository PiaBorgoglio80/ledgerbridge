"""Automated WCAG checks on the real guide and report. Not a full accessibility audit."""
import json
import os
from pathlib import Path
from playwright.sync_api import sync_playwright, expect

BASE=os.environ.get("LEDGERBRIDGE_URL","http://127.0.0.1:8080")
AXE=Path(os.environ.get("AXE_CORE_PATH","/tmp/ledgerbridge-axe/node_modules/axe-core/axe.min.js"))
out=Path("qa/accessibility-report.json")
result=[]
with sync_playwright() as p:
    browser=p.chromium.launch()
    for viewport in [{"width":1440,"height":1050},{"width":390,"height":844}]:
        # CSP bypass is only for the injected local audit library. Normal smoke tests keep CSP on.
        page=browser.new_page(viewport=viewport,bypass_csp=True)
        page.goto(BASE)
        expect(page.locator("#health-state")).to_have_text("Operational",timeout=15000)
        page.keyboard.press("Tab")
        expect(page.get_by_text("Skip to main content",exact=True)).to_be_focused()
        page.keyboard.press("Enter")
        expect(page.locator("#main-content")).to_be_focused()
        for state in ["initial","complete"]:
            if state=="complete":
                page.get_by_role("button",name="Run guided demo").click()
                expect(page.locator("#report-matches")).to_have_text("2 of 2 postings",timeout=35000)
            page.add_script_tag(path=str(AXE))
            audit=page.evaluate("""async () => await axe.run(document, {runOnly:{type:"tag",values:["wcag2a","wcag2aa","wcag21a","wcag21aa"]}})""")
            result.append({"viewport":viewport,"state":state,"passes":len(audit["passes"]),
                "violations":[{"id":v["id"],"impact":v["impact"],"nodes":[{"target":n["target"],"summary":n["failureSummary"]} for n in v["nodes"]]} for v in audit["violations"]]})
            out.write_text(json.dumps(result,indent=2))
        page.get_by_role("button",name="Restart walkthrough").click()
        expect(page.locator("#progress")).to_have_text("0 / 8")
        page.close()
    browser.close()
print(json.dumps(result,indent=2))
assert not any(r["violations"] for r in result),"Automated accessibility violations detected"
