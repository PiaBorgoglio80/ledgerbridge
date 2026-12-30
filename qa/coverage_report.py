"""Write readable JaCoCo totals and package breakdown without parsing HTML."""
from pathlib import Path
from xml.etree import ElementTree as ET

root = ET.parse(Path("target/site/jacoco/jacoco.xml")).getroot()
def coverage(element, counter):
    node = element.find(f"./counter[@type='{counter}']")
    if node is None:
        return "n/a"
    covered, missed = int(node.attrib["covered"]), int(node.attrib["missed"])
    return f"{covered/(covered+missed)*100:.1f}% ({covered}/{covered+missed})" if covered+missed else "n/a"
print("## Java coverage")
print("| Scope | Lines | Branches |")
print("|---|---:|---:|")
print(f"| **Application** | {coverage(root,'LINE')} | {coverage(root,'BRANCH')} |")
for package in root.findall("package"):
    print(f"| {package.attrib['name'].replace('/','.')} | {coverage(package,'LINE')} | {coverage(package,'BRANCH')} |")
